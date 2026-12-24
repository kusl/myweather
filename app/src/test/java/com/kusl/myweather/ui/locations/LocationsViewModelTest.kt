package com.kusl.myweather.ui.locations

import com.kusl.myweather.core.Sky
import com.kusl.myweather.core.WeatherCondition
import com.kusl.myweather.data.SavedLocationRepository
import com.kusl.myweather.data.location.LocationResult
import com.kusl.myweather.data.location.LocationSource
import com.kusl.myweather.domain.AreaWeatherResult
import com.kusl.myweather.domain.model.CachedSummary
import com.kusl.myweather.testing.FakeLocationSource
import com.kusl.myweather.testing.FakeSavedLocationDao
import com.kusl.myweather.testing.FakeSettingsRepository
import com.kusl.myweather.testing.FakeWeatherRepository
import com.kusl.myweather.testing.MutableTimeSource
import com.kusl.myweather.testing.Samples
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LocationsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val clock = MutableTimeSource(1_781_889_300_000L)
    private val saved = SavedLocationRepository(FakeSavedLocationDao(), clock)
    private val settings = FakeSettingsRepository()
    private val weather = FakeWeatherRepository(AreaWeatherResult.Success(Samples.area()))

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.open(source: LocationSource = FakeLocationSource()): LocationsViewModel {
        val vm = LocationsViewModel(saved, settings, weather, source)
        backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
        return vm
    }

    private fun TestScope.eventsOf(vm: LocationsViewModel): List<LocationsEvent> {
        val seen = mutableListOf<LocationsEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.events.collect { seen += it } }
        return seen
    }

    @Test
    fun `shows the last saved weather without asking the network`() = runTest(dispatcher) {
        val summary = CachedSummary(81.0, Sky(WeatherCondition.Clear, true), "Sunny", clock.now)
        weather.summary = summary
        saved.add("Home", Samples.norfolk)
        val vm = open()
        advanceUntilIdle()
        assertEquals(summary, vm.uiState.value.items.single().summary)
        assertEquals(0, weather.callCount)
    }

    @Test
    fun `a delete can be undone with the same id and star`() = runTest(dispatcher) {
        val home = saved.add("Home", Samples.norfolk)
        val vm = open()
        val events = eventsOf(vm)
        advanceUntilIdle()
        vm.toggleDefault(vm.uiState.value.items.single())
        advanceUntilIdle()

        vm.delete(home)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.items.isEmpty())
        assertEquals(LocationsEvent.Deleted(home), events.single())

        vm.restore(home)
        advanceUntilIdle()
        assertEquals(home, vm.uiState.value.items.single().location)
        assertTrue(vm.uiState.value.items.single().isDefault)
    }

    @Test
    fun `only one place can be the default and it can be cleared`() = runTest(dispatcher) {
        saved.add("Home", Samples.norfolk)
        saved.add("Cabin", Samples.norfolk)
        val vm = open()
        advanceUntilIdle()
        vm.toggleDefault(vm.uiState.value.items[0])
        advanceUntilIdle()
        vm.toggleDefault(vm.uiState.value.items[1])
        advanceUntilIdle()
        assertEquals(listOf(false, true), vm.uiState.value.items.map { it.isDefault })
        vm.toggleDefault(vm.uiState.value.items[1])
        advanceUntilIdle()
        assertNull(settings.appSettings.value.defaultLocationUid)
    }

    @Test
    fun `adding the current location names it and never adds it twice`() = runTest(dispatcher) {
        val vm = open(FakeLocationSource(true, LocationResult.Available(Samples.norfolk)))
        val events = eventsOf(vm)
        repeat(2) {
            vm.addCurrentLocation()
            advanceUntilIdle()
        }
        assertEquals(listOf("Norfolk, VA"), saved.getAllOnce().map { it.label })
        assertEquals(
            listOf("Saved \u201CNorfolk, VA\u201D.", "Your current location is already saved."),
            events.filterIsInstance<LocationsEvent.Message>().map { it.text },
        )
    }

    @Test
    fun `a missing fix is explained`() = runTest(dispatcher) {
        val vm = open(FakeLocationSource(true, LocationResult.Timeout))
        val events = eventsOf(vm)
        vm.addCurrentLocation()
        advanceUntilIdle()
        assertEquals(LocationsEvent.Message("Couldn't find your location right now."), events.single())
        assertTrue(saved.getAllOnce().isEmpty())
    }
}
