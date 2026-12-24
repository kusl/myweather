package com.kusl.myweather.domain

import com.kusl.myweather.core.UtcTimestamp
import com.kusl.myweather.core.WeatherCondition
import com.kusl.myweather.domain.model.DataOrigin
import com.kusl.myweather.domain.model.FeelsLike
import com.kusl.myweather.domain.model.FeelsLikeSource
import com.kusl.myweather.domain.model.ReadingSource
import com.kusl.myweather.testing.Samples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AreaWeatherTest {

    private val now = at("2026-06-19T17:30:00Z")
    private val afternoon = Samples.period(
        "This Afternoon", "2026-06-19T12:00:00-04:00", "2026-06-19T18:00:00-04:00", temperature = 88,
    )
    private val tonight = Samples.period(
        "Tonight", "2026-06-19T18:00:00-04:00", "2026-06-20T06:00:00-04:00",
        isDaytime = false, temperature = 70, shortForecast = "Clear",
    )
    private val saturday = Samples.period(
        "Saturday", "2026-06-20T06:00:00-04:00", "2026-06-20T18:00:00-04:00", temperature = 91,
    )
    private val days = listOf(afternoon, tonight, saturday)
    private val hours = listOf(
        Samples.period("", "2026-06-19T12:00:00-04:00", "2026-06-19T13:00:00-04:00", temperature = 82),
        Samples.period("", "2026-06-19T13:00:00-04:00", "2026-06-19T14:00:00-04:00", temperature = 84, shortForecast = "Mostly Sunny"),
        Samples.period("", "2026-06-19T14:00:00-04:00", "2026-06-19T15:00:00-04:00", temperature = 86),
    )

    private fun at(iso: String) = UtcTimestamp.parse(iso)!!

    @Test
    fun `a recent observation is the current temperature`() {
        val reading = Samples.area(periods = days, hourly = hours, observation = Samples.observation()).reading(now)!!
        assertEquals(78.8, reading.temperatureF, 0.0)
        assertEquals(ReadingSource.Observed, reading.source)
        assertEquals("Mostly Clear", reading.summary)
        assertEquals(WeatherCondition.PartlyCloudy, reading.sky.condition)
    }

    @Test
    fun `an old observation gives way to this hour's forecast`() {
        val old = Samples.observation(timestamp = "2026-06-19T14:00:00Z")
        val reading = Samples.area(periods = days, hourly = hours, observation = old).reading(now)!!
        assertEquals(84.0, reading.temperatureF, 0.0)
        assertEquals(ReadingSource.HourlyForecast, reading.source)
        assertEquals("Mostly Sunny", reading.summary)
        assertNull(reading.feelsLike)
    }

    @Test
    fun `without hourly data the period forecast is labelled as such`() {
        val reading = Samples.area(periods = days).reading(now)!!
        assertEquals(88.0, reading.temperatureF, 0.0)
        assertEquals(ReadingSource.PeriodForecast, reading.source)
    }

    @Test
    fun `finished periods are skipped and the current one is not repeated`() {
        val area = Samples.area(periods = days)
        assertEquals(afternoon, area.primary.currentAt(now))
        assertEquals(listOf(tonight, saturday), area.primary.upcomingAfter(now))

        val evening = at("2026-06-19T19:00:00-04:00")
        assertEquals(tonight, area.primary.currentAt(evening))
        assertEquals(listOf(saturday), area.primary.upcomingAfter(evening))
    }

    @Test
    fun `a forecast that has fully run out still shows its last period`() {
        val muchLater = at("2026-07-01T00:00:00Z")
        val area = Samples.area(periods = days, origin = DataOrigin.Stale)
        assertEquals(saturday, area.primary.currentAt(muchLater))
        assertTrue(area.primary.upcomingAfter(muchLater).isEmpty())
    }

    @Test
    fun `high and low come from the periods still ahead`() {
        val area = Samples.area(periods = days)
        assertEquals(88.0, area.range(now).highF!!, 0.0)
        assertEquals(70.0, area.range(now).lowF!!, 0.0)

        val evening = area.range(at("2026-06-19T19:00:00-04:00"))
        assertNull(evening.highF)
        assertEquals(70.0, evening.lowF!!, 0.0)
    }

    @Test
    fun `past hours drop off the chart`() {
        val area = Samples.area(periods = days, hourly = hours)
        assertEquals(listOf(84, 86), area.hourlyFrom(now).map { it.temperature })
    }

    @Test
    fun `feels like prefers heat index, then wind chill`() {
        assertNull(Samples.observation().feelsLike)
        assertEquals(FeelsLike(91.0, FeelsLikeSource.HeatIndex), Samples.observation(heatIndexF = 91.0).feelsLike)
        assertEquals(FeelsLike(12.0, FeelsLikeSource.WindChill), Samples.observation(windChillF = 12.0).feelsLike)
    }

    @Test
    fun `an alert ends at its end time, or its expiry when none is given`() {
        val timed = Samples.alert(expires = "2026-06-19T17:00:00Z", ends = "2026-06-19T20:00:00Z")
        assertFalse(timed.isOver(now))
        assertTrue(timed.copy(ends = null).isOver(now))
        assertFalse(timed.copy(ends = null, expires = null).isOver(now))
    }

    @Test
    fun `shared alert text contains the official wording untouched`() {
        val alert = Samples.alert()
        val text = alert.verbatimText()
        assertTrue(text.contains(alert.description))
        assertTrue(text.contains(alert.instruction!!))
        assertTrue(text.startsWith(alert.event))
    }
}
