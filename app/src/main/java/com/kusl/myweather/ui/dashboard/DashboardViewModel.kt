package com.kusl.myweather.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.core.GridPoint
import com.kusl.myweather.core.SystemTimeSource
import com.kusl.myweather.core.Telemetry
import com.kusl.myweather.core.TimeSource
import com.kusl.myweather.core.WeatherTimeFormatter
import com.kusl.myweather.data.SavedLocationRepository
import com.kusl.myweather.data.location.LocationAccess
import com.kusl.myweather.data.location.LocationResult
import com.kusl.myweather.data.location.LocationSource
import com.kusl.myweather.data.settings.SettingsRepository
import com.kusl.myweather.domain.AreaWeatherResult
import com.kusl.myweather.domain.WeatherRepository
import com.kusl.myweather.domain.model.AlertCheck
import com.kusl.myweather.domain.model.AlertSeverity
import com.kusl.myweather.domain.model.AreaWeather
import com.kusl.myweather.domain.model.DataOrigin
import com.kusl.myweather.domain.model.SavedLocation
import com.kusl.myweather.ui.feedback.FeedbackCue
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class DashboardViewModel(
    private val weatherRepository: WeatherRepository,
    private val locationProvider: LocationSource,
    private val settingsRepository: SettingsRepository,
    private val savedLocationRepository: SavedLocationRepository,
    private val clock: TimeSource = SystemTimeSource,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    private val _events = Channel<DashboardEvent>(EVENTS_KEPT, BufferOverflow.DROP_OLDEST)
    val events: Flow<DashboardEvent> = _events.receiveAsFlow()

    private val activePoint = MutableStateFlow<GeoPoint?>(null)
    private val loads = HashMap<String, Job>()
    private var locationJob: Job? = null
    private var isUpgradingAccess = false
    private val hasOfferedPrecise = settingsRepository.appSettings
        .map { it.hasAskedForPreciseLocation }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)
    private val announcedAlerts = HashSet<String>()

    init {
        viewModelScope.launch {
            combine(savedLocationRepository.observeAll(), activePoint, ::pagesFor).collect { pages ->
                _uiState.update { state ->
                    val stillThere = state.selectedKey == null || pages.any { it.key == state.selectedKey }
                    val selectedKey = if (stillThere) state.selectedKey else pages.firstOrNull()?.key
                    state.copy(
                        pages = pages,
                        selectedKey = selectedKey,
                        contents = state.contents.filterKeys { key ->
                            key == selectedKey || pages.any { it.key == key }
                        },
                    )
                }
                ensureLoaded()
            }
        }
        viewModelScope.launch { openFavorite() }
        viewModelScope.launch {
            settingsRepository.neighborhoodRadius.drop(1).collect { reloadSelected(force = false, announce = false) }
        }
    }

    fun shouldAskForLocation(): Boolean = when (locationProvider.access()) {
        LocationAccess.None -> true
        LocationAccess.Approximate -> !hasOfferedPrecise.value
        LocationAccess.Precise -> false
    }

    fun onLocationPermissionRequested(isUpgrade: Boolean = false) {
        isUpgradingAccess = isUpgrade
        Telemetry.i(TAG, "asking for location, has ${locationProvider.access()} access")
        viewModelScope.launch {
            settingsRepository.update { it.copy(hasAskedForLocation = true, hasAskedForPreciseLocation = true) }
        }
    }

    fun onLocationPermissionAnswered() {
        val access = locationProvider.access()
        Telemetry.i(TAG, "location permission answered, has $access access")
        when {
            access == LocationAccess.None -> {
                _uiState.update { it.copy(locationStatus = LocationStatus.PermissionDenied) }
                say("Location is off for MyWeather. You can still search by coordinates.")
            }
            access == LocationAccess.Approximate && isUpgradingAccess ->
                say("Location is still approximate. You can change that in Android's settings for MyWeather.")
            else -> requestDeviceLocation()
        }
        isUpgradingAccess = false
    }

    fun requestDeviceLocation() {
        if (locationJob?.isActive == true) return
        locationJob = viewModelScope.launch {
            _uiState.update { it.copy(locationStatus = LocationStatus.Requesting) }
            when (val result = locationProvider.currentLocation()) {
                is LocationResult.Available -> {
                    _uiState.update { it.copy(locationStatus = LocationStatus.Idle, fix = result) }
                    load(savedSpotFor(result.point) ?: result.point, saveToList = true)
                }
                LocationResult.PermissionDenied ->
                    locationFailed(LocationStatus.PermissionDenied, "Location permission was declined.")
                LocationResult.ServicesDisabled ->
                    locationFailed(LocationStatus.ServicesDisabled, "Location is turned off on this device.")
                LocationResult.Timeout ->
                    locationFailed(LocationStatus.TimedOut, "Finding your location took too long. Try again.")
                LocationResult.Unavailable ->
                    locationFailed(LocationStatus.Unavailable, "Couldn't find your location right now.")
                is LocationResult.Error ->
                    locationFailed(LocationStatus.Unavailable, "Couldn't find your location right now.")
            }
        }
    }

    fun loadManual(text: String): Boolean {
        val point = GeoPoint.parse(text) ?: return false
        load(point)
        return true
    }

    fun load(point: GeoPoint, saveToList: Boolean = false) {
        val key = point.toCacheKey()
        activePoint.value = point
        _uiState.update {
            it.copy(
                selectedKey = key,
                isStarting = false,
                locationStatus = LocationStatus.Idle,
                pages = if (it.pages.any { page -> page.key == key }) it.pages else listOf(unsavedPage(point)) + it.pages,
            )
        }
        startLoad(key, point, force = false, announce = true, saveToList = saveToList)
    }

    fun select(key: String) {
        if (_uiState.value.selectedKey == key) return
        _uiState.update { it.copy(selectedKey = key) }
        ensureFresh()
    }

    fun ensureFresh() {
        val state = _uiState.value
        val content = state.current
        val area = content.area
        val aged = area == null || clock.nowMs() - area.freshness.retrievedAtMs > AUTO_REFRESH_MS ||
            area.alertCheck == AlertCheck.NotChecked
        if (aged && !content.isLoading && !content.isRecentered) reloadSelected(force = false, announce = area == null)
    }

    private fun ensureLoaded() {
        val content = _uiState.value.current
        if (content.area == null && content.message == null && !content.isLoading) {
            reloadSelected(force = false, announce = true)
        }
    }

    fun refresh() = reloadSelected(force = true, announce = true)

    fun recenterOnGrid(grid: GridPoint) {
        val key = _uiState.value.selectedKey ?: return
        val content = _uiState.value.current
        val shown = content.area ?: return
        val home = content.home ?: shown
        if (grid == shown.metadata.grid) return
        cue(FeedbackCue.TileTap)
        if (grid == home.metadata.grid) returnHome() else loadGrid(key, home, grid, force = false)
    }

    fun returnHome() {
        val key = _uiState.value.selectedKey ?: return
        val home = _uiState.value.current.home ?: return
        loads.remove(key)?.cancel()
        update(key) { it.copy(area = home, home = null, isLoading = false, message = null) }
    }

    private suspend fun openFavorite() {
        val saved = savedLocationRepository.observeAll().first()
        val favorite = settingsRepository.appSettings.first().defaultLocationUid
        val start = saved.firstOrNull { it.uid == favorite } ?: saved.firstOrNull()
        val untouched = _uiState.value.selectedKey == null
        _uiState.update { it.copy(isStarting = false) }
        if (untouched && start != null) {
            val key = start.point.toCacheKey()
            _uiState.update { it.copy(selectedKey = key) }
            startLoad(key, start.point, force = false, announce = true, saveToList = false)
        }
    }

    private fun reloadSelected(force: Boolean, announce: Boolean) {
        val state = _uiState.value
        val key = state.selectedKey ?: return
        val home = state.current.home
        val shown = state.current.area
        if (home != null && shown != null) {
            loadGrid(key, home, shown.metadata.grid, force)
            return
        }
        val point = state.selectedPage?.point ?: activePoint.value?.takeIf { it.toCacheKey() == key } ?: return
        startLoad(key, point, force, announce, saveToList = false)
    }

    private fun startLoad(key: String, point: GeoPoint, force: Boolean, announce: Boolean, saveToList: Boolean) {
        loads.remove(key)?.cancel()
        update(key) { it.copy(isLoading = true, message = null, area = it.home ?: it.area, home = null) }
        loads[key] = viewModelScope.launch {
            val radius = settingsRepository.neighborhoodRadius.first()
            if (_uiState.value.contents[key]?.area == null) {
                weatherRepository.cachedArea(point, radius)?.let { cached -> update(key) { it.copy(area = cached) } }
            }
            when (val result = weatherRepository.getAreaWeather(point, radius, force)) {
                is AreaWeatherResult.Success -> {
                    val area = result.area.keepingWhatStillStands(_uiState.value.contents[key]?.area)
                    update(key) { it.copy(isLoading = false, area = area, message = null) }
                    announce(area, force, announce)
                    if (saveToList) saveCurrentLocation(point, area)
                }
                AreaWeatherResult.NoCoverage -> {
                    update(key) { it.copy(isLoading = false, area = null, message = NO_COVERAGE) }
                }
                is AreaWeatherResult.Unavailable -> failed(key, result.message)
            }
        }
    }

    private fun loadGrid(key: String, home: AreaWeather, grid: GridPoint, force: Boolean) {
        loads.remove(key)?.cancel()
        update(key) { it.copy(isLoading = true, message = null) }
        loads[key] = viewModelScope.launch {
            val radius = settingsRepository.neighborhoodRadius.first()
            val label = "${directionOf(home.metadata.grid, grid)} of ${home.metadata.displayName}"
            val base = if (force) refreshed(home, radius) else home
            when (
                val result = weatherRepository.getAreaWeatherForGrid(grid, radius, label, home.metadata.timeZone, force)
            ) {
                is AreaWeatherResult.Success -> {
                    val area = result.area.copy(alerts = base.alerts, alertCheck = base.alertCheck)
                    update(key) { it.copy(isLoading = false, area = area, home = base, message = null) }
                    if (area.freshness.isStale) say(staleMessage(area))
                }
                AreaWeatherResult.NoCoverage -> {
                    update(key) { it.copy(isLoading = false) }
                    say("There's no forecast for that square.")
                }
                is AreaWeatherResult.Unavailable -> failed(key, result.message)
            }
        }
    }

    private suspend fun refreshed(home: AreaWeather, radius: Int): AreaWeather {
        val result = weatherRepository.getAreaWeather(home.query, radius, forceRefresh = true)
        return (result as? AreaWeatherResult.Success)?.area?.keepingWhatStillStands(home) ?: home
    }

    private fun failed(key: String, message: String) {
        val hasSomething = _uiState.value.contents[key]?.area != null
        update(key) { it.copy(isLoading = false, message = message.takeUnless { hasSomething }) }
        if (hasSomething) say(message)
        cue(FeedbackCue.Warning)
    }

    private fun announce(area: AreaWeather, force: Boolean, announce: Boolean) {
        val urgent = area.alerts
            .filter { it.level <= AlertSeverity.Severe && !it.isOver(clock.nowMs()) }
            .map { it.id }
        val hasNewWarning = announcedAlerts.addAll(urgent)
        when {
            hasNewWarning -> cue(FeedbackCue.Warning)
            force && area.freshness.origin == DataOrigin.Network -> cue(FeedbackCue.RefreshSuccess)
        }
        if (!announce) return
        when {
            area.freshness.isStale -> say(staleMessage(area))
            area.alertCheck is AlertCheck.Failed -> say("Couldn't check for weather alerts.")
            force -> say("Updated ${ageOf(area)}.")
        }
    }

    private fun staleMessage(area: AreaWeather) =
        "Couldn't reach the weather service. Showing the forecast from ${ageOf(area)}."

    private fun ageOf(area: AreaWeather): String =
        WeatherTimeFormatter(WeatherTimeFormatter.zoneOrDefault(area.metadata.timeZone), clock)
            .age(area.freshness.retrievedAtMs)

    private fun AreaWeather.keepingWhatStillStands(previous: AreaWeather?): AreaWeather {
        if (previous == null || previous.metadata.grid != metadata.grid) return this
        val lastGoodCheck = (previous.alertCheck as? AlertCheck.Checked)?.takeIf { alertCheck is AlertCheck.Failed }
        return copy(
            alerts = if (lastGoodCheck == null) alerts else previous.alerts,
            alertCheck = lastGoodCheck?.let { AlertCheck.Checked(it.freshness.copy(origin = DataOrigin.Stale)) } ?: alertCheck,
            hourly = hourly.ifEmpty { previous.hourly },
            observation = observation ?: previous.observation,
            sources = sources ?: previous.sources,
        )
    }

    private suspend fun savedSpotFor(point: GeoPoint): GeoPoint? {
        val spot = savedLocationRepository.nearest(point)?.point ?: return null
        val square = weatherRepository.cachedArea(spot, SettingsRepository.MIN_RADIUS)?.primary?.cell
        val isSameSquare = square == null || point in square
        Telemetry.i(TAG, "a saved place is right here, same square: $isSameSquare")
        return spot.takeIf { isSameSquare }
    }

    private suspend fun saveCurrentLocation(point: GeoPoint, area: AreaWeather) {
        val added = savedLocationRepository.addCurrentIfAbsent(point, area.metadata.displayName, area.primary.cell)
        if (added == null) {
            Telemetry.i(TAG, "not saved again, ${area.metadata.grid} already has a saved place")
            return
        }
        say("Saved \u201C${added.label}\u201D to your locations.")
    }

    private fun pagesFor(saved: List<SavedLocation>, active: GeoPoint?): List<DashboardPage> {
        val pages = saved.map { DashboardPage(it.point.toCacheKey(), it.label, it.point, it.uid) }.distinctBy { it.key }
        val isExtra = active != null && pages.none { it.key == active.toCacheKey() }
        return if (active != null && isExtra) listOf(unsavedPage(active)) + pages else pages
    }

    private fun unsavedPage(point: GeoPoint) =
        DashboardPage(point.toCacheKey(), point.toDisplayString(), point, savedUid = null)

    private fun directionOf(home: GridPoint, grid: GridPoint): String {
        val vertical = if (grid.gridY > home.gridY) "north" else if (grid.gridY < home.gridY) "south" else ""
        val horizontal = if (grid.gridX > home.gridX) "east" else if (grid.gridX < home.gridX) "west" else ""
        return (vertical + horizontal).replaceFirstChar(Char::uppercase)
    }

    private fun locationFailed(status: LocationStatus, message: String) {
        _uiState.update { it.copy(locationStatus = status) }
        say(message)
        cue(FeedbackCue.Warning)
    }

    private fun update(key: String, transform: (PageContent) -> PageContent) = _uiState.update { state ->
        state.copy(contents = state.contents + (key to transform(state.contents[key] ?: PageContent())))
    }

    private fun say(text: String) {
        _events.trySend(DashboardEvent.Message(text))
    }

    private fun cue(cue: FeedbackCue) {
        _events.trySend(DashboardEvent.Cue(cue))
    }

    private companion object {
        const val TAG = "Dashboard"
        const val EVENTS_KEPT = 8
        const val AUTO_REFRESH_MS = 10L * 60 * 1000
        const val NO_COVERAGE =
            "The National Weather Service doesn't cover that spot. It only forecasts for the United States."
    }
}
