package com.kusl.myweather.ui.locations

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.data.SavedLocationRepository
import com.kusl.myweather.data.location.LocationResult
import com.kusl.myweather.data.location.LocationSource
import com.kusl.myweather.data.settings.SettingsRepository
import com.kusl.myweather.domain.AreaWeatherResult
import com.kusl.myweather.domain.WeatherRepository
import com.kusl.myweather.domain.model.CachedSummary
import com.kusl.myweather.domain.model.SavedLocation
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SavedLocationItem(val location: SavedLocation, val isDefault: Boolean, val summary: CachedSummary?)

data class LocationsUiState(val isLoaded: Boolean = false, val items: List<SavedLocationItem> = emptyList())

sealed interface LocationsEvent {
    data class Deleted(val location: SavedLocation) : LocationsEvent
    data class Message(val text: String) : LocationsEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
class LocationsViewModel(
    private val repository: SavedLocationRepository,
    private val settings: SettingsRepository,
    private val weather: WeatherRepository,
    private val locationSource: LocationSource,
) : ViewModel() {

    private val _events = MutableSharedFlow<LocationsEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<LocationsEvent> = _events.asSharedFlow()

    private val _isLocating = MutableStateFlow(false)
    val isLocating: StateFlow<Boolean> = _isLocating.asStateFlow()

    val uiState: StateFlow<LocationsUiState> =
        combine(repository.observeAll(), settings.appSettings.map { it.defaultLocationUid }, ::Pair)
            .mapLatest { (saved, defaultUid) ->
                LocationsUiState(
                    isLoaded = true,
                    items = saved.map { location ->
                        SavedLocationItem(location, location.uid == defaultUid, weather.cachedSummary(location.point))
                    },
                )
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LocationsUiState())

    fun canUseCurrentLocation(): Boolean = locationSource.hasPermission()

    fun add(label: String, point: GeoPoint) {
        viewModelScope.launch { repository.add(label, point) }
    }

    fun addCurrentLocation() {
        if (_isLocating.value) return
        viewModelScope.launch {
            _isLocating.value = true
            val result = locationSource.currentLocation()
            val message = if (result is LocationResult.Available) saveNearby(result.point) else NO_FIX
            _isLocating.value = false
            _events.emit(LocationsEvent.Message(message))
        }
    }

    fun delete(location: SavedLocation) {
        viewModelScope.launch {
            repository.delete(location.id)
            _events.emit(LocationsEvent.Deleted(location))
        }
    }

    fun restore(location: SavedLocation) {
        viewModelScope.launch { repository.restore(location) }
    }

    fun toggleDefault(item: SavedLocationItem) {
        viewModelScope.launch {
            settings.update { it.copy(defaultLocationUid = if (item.isDefault) null else item.location.uid) }
        }
    }

    private suspend fun saveNearby(point: GeoPoint): String {
        val radius = settings.neighborhoodRadius.first()
        val area = weather.getAreaWeather(point, radius)
        val name = (area as? AreaWeatherResult.Success)?.area?.metadata?.displayName.orEmpty()
        val added = repository.addCurrentIfAbsent(point, name)
        return if (added != null) "Saved \u201C${added.label}\u201D." else "Your current location is already saved."
    }

    private companion object {
        const val NO_FIX = "Couldn't find your location right now."
    }
}
