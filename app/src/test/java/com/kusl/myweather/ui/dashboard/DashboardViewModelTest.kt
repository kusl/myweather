package com.kusl.myweather.ui.dashboard

import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.core.GridPoint
import com.kusl.myweather.data.SavedLocationRepository
import com.kusl.myweather.data.location.LocationAccess
import com.kusl.myweather.data.location.LocationResult
import com.kusl.myweather.data.location.LocationSource
import com.kusl.myweather.data.settings.AppSettings
import com.kusl.myweather.domain.AreaWeatherResult
import com.kusl.myweather.domain.WeatherRepository
import com.kusl.myweather.domain.model.AlertCheck
import com.kusl.myweather.domain.model.DataOrigin
import com.kusl.myweather.testing.FakeLocationSource
import com.kusl.myweather.testing.FakeSavedLocationDao
import com.kusl.myweather.testing.FakeSettingsRepository
import com.kusl.myweather.testing.FakeWeatherRepository
import com.kusl.myweather.testing.MutableTimeSource
import com.kusl.myweather.testing.Samples
import com.kusl.myweather.ui.feedback.FeedbackCue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val clock = MutableTimeSource(1_781_889_300_000L)
    private val saved = SavedLocationRepository(FakeSavedLocationDao(), clock)
    private val settings = FakeSettingsRepository()
    private val neighbor = GridPoint("AKQ", 84, 61)
    private val boston = GeoPoint(42.36, -71.06)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun success(origin: DataOrigin = DataOrigin.Network, ageMs: Long = 0) =
        AreaWeatherResult.Success(Samples.area(origin = origin, retrievedAtMs = clock.now - ageMs))

    private fun viewModel(repo: WeatherRepository, location: LocationSource = FakeLocationSource()) =
        DashboardViewModel(repo, location, settings, saved, clock)

    private fun TestScope.eventsOf(vm: DashboardViewModel): List<DashboardEvent> {
        val seen = mutableListOf<DashboardEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.events.collect { seen += it } }
        return seen
    }

    private fun List<DashboardEvent>.messages() = filterIsInstance<DashboardEvent.Message>().map { it.text }
    private fun List<DashboardEvent>.cues() = filterIsInstance<DashboardEvent.Cue>().map { it.cue }

    @Test
    fun `starts on the welcome screen when nothing is saved`() = runTest(dispatcher) {
        val repo = FakeWeatherRepository(success())
        val vm = viewModel(repo)
        assertTrue(vm.uiState.value.isStarting)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isStarting)
        assertTrue(vm.uiState.value.pages.isEmpty())
        assertEquals(0, repo.callCount)
    }

    @Test
    fun `successful load exposes area and clears message`() = runTest(dispatcher) {
        val vm = viewModel(FakeWeatherRepository(success()))
        vm.load(Samples.norfolk)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertNotNull(state.area)
        assertFalse(state.offline)
        assertNull(state.message)
    }

    @Test
    fun `a stale result is flagged and says how old it is`() = runTest(dispatcher) {
        val vm = viewModel(FakeWeatherRepository(success(DataOrigin.Stale, ageMs = 3 * HOUR)))
        val events = eventsOf(vm)
        vm.load(Samples.norfolk)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.offline)
        assertEquals(
            listOf("Couldn't reach the weather service. Showing the forecast from 3 hours ago."),
            events.messages(),
        )
    }

    @Test
    fun `no coverage produces a message and no area`() = runTest(dispatcher) {
        val vm = viewModel(FakeWeatherRepository(AreaWeatherResult.NoCoverage))
        vm.load(GeoPoint(0.0, 0.0))
        advanceUntilIdle()
        assertNull(vm.uiState.value.area)
        assertNotNull(vm.uiState.value.message)
    }

    @Test
    fun `unavailable surfaces the repository message`() = runTest(dispatcher) {
        val vm = viewModel(FakeWeatherRepository(AreaWeatherResult.Unavailable("boom")))
        vm.load(Samples.norfolk)
        advanceUntilIdle()
        assertEquals("boom", vm.uiState.value.message)
    }

    @Test
    fun `a failed refresh keeps the forecast on screen and only shows a toast`() = runTest(dispatcher) {
        val repo = FakeWeatherRepository(success())
        val vm = viewModel(repo)
        val events = eventsOf(vm)
        vm.load(Samples.norfolk)
        advanceUntilIdle()

        repo.result = AreaWeatherResult.Unavailable("boom")
        vm.refresh()
        advanceUntilIdle()

        assertNotNull(vm.uiState.value.area)
        assertNull(vm.uiState.value.message)
        assertEquals("boom", events.messages().last())
    }

    @Test
    fun `refresh bypasses the cache and confirms`() = runTest(dispatcher) {
        val repo = FakeWeatherRepository(success())
        val vm = viewModel(repo)
        val events = eventsOf(vm)
        vm.load(Samples.norfolk)
        advanceUntilIdle()
        assertFalse(repo.lastForced)

        vm.refresh()
        advanceUntilIdle()
        assertTrue(repo.lastForced)
        assertEquals(listOf("Updated just now."), events.messages())
        assertEquals(listOf(FeedbackCue.RefreshSuccess), events.cues())
    }

    @Test
    fun `events raised before the screen listens are not lost`() = runTest(dispatcher) {
        val vm = viewModel(FakeWeatherRepository(success(DataOrigin.Stale, ageMs = HOUR)))
        vm.load(Samples.norfolk)
        advanceUntilIdle()
        val events = eventsOf(vm)
        advanceUntilIdle()
        assertEquals(1, events.messages().size)
    }

    @Test
    fun `alerts survive a failed alert check and are marked old`() = runTest(dispatcher) {
        val alert = Samples.alert()
        val repo = FakeWeatherRepository(
            AreaWeatherResult.Success(Samples.area(alerts = listOf(alert), retrievedAtMs = clock.now)),
        )
        val vm = viewModel(repo)
        val events = eventsOf(vm)
        vm.load(Samples.norfolk)
        advanceUntilIdle()
        val checkedAt = clock.now

        clock.advanceBy(HOUR)
        repo.result = AreaWeatherResult.Success(Samples.area(retrievedAtMs = clock.now, alertCheck = AlertCheck.Failed))
        vm.refresh()
        advanceUntilIdle()

        val area = vm.uiState.value.area!!
        assertEquals(listOf(alert), area.alerts)
        val check = area.alertCheck as AlertCheck.Checked
        assertTrue(check.freshness.isStale)
        assertEquals(checkedAt, check.freshness.retrievedAtMs)
        assertFalse(events.messages().isEmpty())
    }

    @Test
    fun `alerts that NWS has withdrawn go away`() = runTest(dispatcher) {
        val repo = FakeWeatherRepository(AreaWeatherResult.Success(Samples.area(alerts = listOf(Samples.alert()))))
        val vm = viewModel(repo)
        vm.load(Samples.norfolk)
        advanceUntilIdle()
        repo.result = AreaWeatherResult.Success(Samples.area())
        vm.refresh()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.area!!.alerts.isEmpty())
    }

    @Test
    fun `a severe alert warns once, not on every refresh`() = runTest(dispatcher) {
        val vm = viewModel(
            FakeWeatherRepository(AreaWeatherResult.Success(Samples.area(alerts = listOf(Samples.alert())))),
        )
        val events = eventsOf(vm)
        vm.load(Samples.norfolk)
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()
        assertEquals(1, events.cues().count { it == FeedbackCue.Warning })
    }

    @Test
    fun `text that is not a coordinate is refused without calling the repo`() = runTest(dispatcher) {
        val repo = FakeWeatherRepository(success())
        val vm = viewModel(repo)
        assertFalse(vm.loadManual("not coordinates"))
        advanceUntilIdle()
        assertEquals(0, repo.callCount)
        assertTrue(vm.loadManual("36.85, -76.28"))
        advanceUntilIdle()
        assertEquals(Samples.norfolk, repo.lastPoint)
    }

    @Test
    fun `each location failure has its own status`() = runTest(dispatcher) {
        val expected = mapOf(
            LocationResult.PermissionDenied to LocationStatus.PermissionDenied,
            LocationResult.ServicesDisabled to LocationStatus.ServicesDisabled,
            LocationResult.Timeout to LocationStatus.TimedOut,
            LocationResult.Unavailable to LocationStatus.Unavailable,
            LocationResult.Error("x") to LocationStatus.Unavailable,
        )
        expected.forEach { (result, status) ->
            val vm = viewModel(FakeWeatherRepository(success()), FakeLocationSource(true, result))
            vm.requestDeviceLocation()
            advanceUntilIdle()
            assertEquals(status, vm.uiState.value.locationStatus)
        }
    }

    @Test
    fun `available location triggers a load`() = runTest(dispatcher) {
        val repo = FakeWeatherRepository(success())
        val vm = viewModel(repo, FakeLocationSource(true, LocationResult.Available(Samples.norfolk)))
        vm.requestDeviceLocation()
        advanceUntilIdle()
        assertEquals(1, repo.callCount)
        assertNotNull(vm.uiState.value.area)
    }

    @Test
    fun `device location is auto-saved exactly once`() = runTest(dispatcher) {
        val vm = viewModel(
            FakeWeatherRepository(success()),
            FakeLocationSource(true, LocationResult.Available(Samples.norfolk)),
        )
        repeat(2) {
            vm.requestDeviceLocation()
            advanceUntilIdle()
        }
        assertEquals(listOf("Norfolk, VA"), saved.getAllOnce().map { it.label })
        assertEquals(1, vm.uiState.value.pages.size)
    }

    @Test
    fun `standing at a saved place opens that place and keeps the exact fix`() = runTest(dispatcher) {
        saved.add("Home", Samples.norfolk)
        val steps = LocationResult.Available(GeoPoint(36.85021, -76.28013), accuracyMeters = 9f)
        val repo = FakeWeatherRepository(success())
        val vm = viewModel(repo, FakeLocationSource(true, steps))
        vm.requestDeviceLocation()
        advanceUntilIdle()
        val state = vm.uiState.value
        assertEquals(Samples.norfolk, repo.lastPoint)
        assertEquals(listOf("Home"), state.pages.map { it.title })
        assertEquals(steps, state.fix)
        assertEquals(listOf("Home"), saved.getAllOnce().map { it.label })
    }

    @Test
    fun `a saved place across a square's edge is not where you are`() = runTest(dispatcher) {
        val edge = GeoPoint(36.8611, -76.28)
        val outside = GeoPoint(36.8614, -76.28)
        saved.add("Home", edge)
        val repo = FakeWeatherRepository(success()).apply { cached = Samples.area(point = edge) }
        val vm = viewModel(repo, FakeLocationSource(true, LocationResult.Available(outside)))
        vm.requestDeviceLocation()
        advanceUntilIdle()
        assertEquals(outside, repo.lastPoint)
        assertEquals(listOf("Home"), saved.getAllOnce().map { it.label })
    }

    @Test
    fun `walking around one square does not fill the list`() = runTest(dispatcher) {
        val source = FakeLocationSource(true)
        val vm = viewModel(FakeWeatherRepository(success()), source)
        listOf(36.8450, 36.8475, 36.8500, 36.8525, 36.8550).forEach { latitude ->
            source.result = LocationResult.Available(GeoPoint(latitude, -76.28))
            vm.requestDeviceLocation()
            advanceUntilIdle()
        }
        assertEquals(1, saved.getAllOnce().size)
        assertEquals(2, vm.uiState.value.pages.size)
        assertEquals(vm.uiState.value.pages.map { it.key }.toSet(), vm.uiState.value.contents.keys)
    }

    @Test
    fun `precise location is offered once to people who only gave approximate`() = runTest(dispatcher) {
        val source = FakeLocationSource()
        val vm = viewModel(FakeWeatherRepository(success()), source)
        advanceUntilIdle()
        assertTrue(vm.shouldAskForLocation())
        source.granted = LocationAccess.Approximate
        assertTrue(vm.shouldAskForLocation())
        vm.onLocationPermissionRequested()
        advanceUntilIdle()
        assertTrue(settings.appSettings.value.hasAskedForLocation)
        assertFalse(vm.shouldAskForLocation())
        source.granted = LocationAccess.Precise
        assertFalse(vm.shouldAskForLocation())
    }

    @Test
    fun `the answer to the permission question decides what happens next`() = runTest(dispatcher) {
        val source = FakeLocationSource(result = LocationResult.Available(Samples.norfolk))
        val vm = viewModel(FakeWeatherRepository(success()), source)
        val events = eventsOf(vm)
        vm.onLocationPermissionRequested()
        vm.onLocationPermissionAnswered()
        advanceUntilIdle()
        assertEquals(LocationStatus.PermissionDenied, vm.uiState.value.locationStatus)
        assertEquals(0, source.requests)

        source.granted = LocationAccess.Approximate
        vm.onLocationPermissionRequested(isUpgrade = true)
        vm.onLocationPermissionAnswered()
        advanceUntilIdle()
        assertEquals(0, source.requests)
        assertTrue(events.messages().last().startsWith("Location is still approximate."))

        vm.onLocationPermissionRequested()
        vm.onLocationPermissionAnswered()
        advanceUntilIdle()
        assertEquals(1, source.requests)
        assertNotNull(vm.uiState.value.area)
    }

    @Test
    fun `manual load does not auto-save`() = runTest(dispatcher) {
        val vm = viewModel(FakeWeatherRepository(success()))
        vm.load(Samples.norfolk)
        advanceUntilIdle()
        assertTrue(saved.getAllOnce().isEmpty())
        assertEquals(1, vm.uiState.value.pages.size)
    }

    @Test
    fun `opens on the starred location`() = runTest(dispatcher) {
        saved.add("Norfolk", Samples.norfolk)
        val star = saved.add("Boston", boston)
        settings.update { it.copy(defaultLocationUid = star.uid) }
        val repo = FakeWeatherRepository(success())
        val vm = viewModel(repo)
        advanceUntilIdle()
        assertEquals(boston.toCacheKey(), vm.uiState.value.selectedKey)
        assertEquals(boston, repo.lastPoint)
        assertEquals(1, repo.callCount)
        assertEquals(2, vm.uiState.value.pages.size)
    }

    @Test
    fun `falls back to the first saved location when the star is gone`() = runTest(dispatcher) {
        settings.appSettings.value = AppSettings(defaultLocationUid = "deleted")
        saved.add("Norfolk", Samples.norfolk)
        val vm = viewModel(FakeWeatherRepository(success()))
        advanceUntilIdle()
        assertEquals(Samples.norfolk.toCacheKey(), vm.uiState.value.selectedKey)
    }

    @Test
    fun `swiping to another place loads it once`() = runTest(dispatcher) {
        saved.add("Norfolk", Samples.norfolk)
        saved.add("Boston", boston)
        val repo = FakeWeatherRepository(success())
        val vm = viewModel(repo)
        advanceUntilIdle()
        vm.select(boston.toCacheKey())
        advanceUntilIdle()
        assertEquals(boston, repo.lastPoint)
        assertEquals(2, repo.callCount)
        vm.select(Samples.norfolk.toCacheKey())
        advanceUntilIdle()
        assertEquals(2, repo.callCount)
    }

    @Test
    fun `returning after a while refreshes quietly`() = runTest(dispatcher) {
        saved.add("Norfolk", Samples.norfolk)
        val repo = FakeWeatherRepository(success())
        val vm = viewModel(repo)
        val events = eventsOf(vm)
        advanceUntilIdle()
        vm.ensureFresh()
        advanceUntilIdle()
        assertEquals(1, repo.callCount)

        clock.advanceBy(HOUR)
        repo.result = success()
        vm.ensureFresh()
        advanceUntilIdle()
        assertEquals(2, repo.callCount)
        assertTrue(events.messages().isEmpty())
    }

    @Test
    fun `deleting the place on screen moves to the next one`() = runTest(dispatcher) {
        val norfolk = saved.add("Norfolk", Samples.norfolk)
        saved.add("Boston", boston)
        val repo = FakeWeatherRepository(success())
        val vm = viewModel(repo)
        advanceUntilIdle()
        saved.delete(norfolk.id)
        advanceUntilIdle()
        assertEquals(boston.toCacheKey(), vm.uiState.value.selectedKey)
        assertNotNull(vm.uiState.value.area)
    }

    @Test
    fun `the saved copy shows while the network answers`() = runTest(dispatcher) {
        val repo = FakeWeatherRepository(success())
        repo.cached = Samples.area(origin = DataOrigin.Cache, retrievedAtMs = clock.now - HOUR)
        repo.respond = {
            delay(5_000)
            repo.result
        }
        val vm = viewModel(repo)
        vm.load(Samples.norfolk)
        dispatcher.scheduler.advanceTimeBy(1_000)
        assertTrue(vm.uiState.value.isLoading)
        assertEquals(DataOrigin.Cache, vm.uiState.value.area!!.freshness.origin)
        advanceUntilIdle()
        assertEquals(DataOrigin.Network, vm.uiState.value.area!!.freshness.origin)
    }

    @Test
    fun `a slow early answer cannot overwrite a newer one`() = runTest(dispatcher) {
        val repo = FakeWeatherRepository(success())
        val old = Samples.area(periods = listOf(Samples.period(temperature = 10)))
        val new = Samples.area(periods = listOf(Samples.period(temperature = 90)))
        var call = 0
        repo.respond = {
            if (call++ == 0) {
                delay(10_000)
                AreaWeatherResult.Success(old)
            } else {
                AreaWeatherResult.Success(new)
            }
        }
        val vm = viewModel(repo)
        vm.load(Samples.norfolk)
        dispatcher.scheduler.advanceTimeBy(1_000)
        vm.refresh()
        advanceUntilIdle()
        assertEquals(90, vm.uiState.value.area!!.primary.current!!.temperature)
    }

    @Test
    fun `recenter on a neighbour grid loads that cell and can go back`() = runTest(dispatcher) {
        val repo = FakeWeatherRepository(
            AreaWeatherResult.Success(Samples.area(alerts = listOf(Samples.alert()), retrievedAtMs = clock.now)),
        )
        val vm = viewModel(repo)
        vm.load(Samples.norfolk)
        advanceUntilIdle()
        val home = vm.uiState.value.area

        vm.recenterOnGrid(neighbor)
        advanceUntilIdle()
        assertEquals(1, repo.gridCallCount)
        assertEquals(neighbor, repo.lastGrid)
        assertTrue(vm.uiState.value.current.isRecentered)
        assertEquals(neighbor, vm.uiState.value.area!!.metadata.grid)
        assertEquals(home!!.alerts, vm.uiState.value.area!!.alerts)

        vm.returnHome()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.current.isRecentered)
        assertEquals(home, vm.uiState.value.area)
    }

    @Test
    fun `refresh while recentered stays on that square`() = runTest(dispatcher) {
        val repo = FakeWeatherRepository(success())
        val vm = viewModel(repo)
        vm.load(Samples.norfolk)
        advanceUntilIdle()
        vm.recenterOnGrid(neighbor)
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()
        assertEquals(2, repo.gridCallCount)
        assertTrue(repo.lastForced)
        assertEquals(neighbor, vm.uiState.value.area!!.metadata.grid)
    }

    @Test
    fun `recenter is ignored before any area is loaded`() = runTest(dispatcher) {
        val repo = FakeWeatherRepository(success())
        val vm = viewModel(repo)
        vm.recenterOnGrid(neighbor)
        advanceUntilIdle()
        assertEquals(0, repo.gridCallCount)
    }

    private companion object {
        const val HOUR = 3_600_000L
    }
}
