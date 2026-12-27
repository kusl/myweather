package com.kusl.myweather.ui.components

import com.kusl.myweather.core.DistanceUnit
import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.core.GridMath
import com.kusl.myweather.core.UnitFormatter
import com.kusl.myweather.core.UnitPreferences
import com.kusl.myweather.core.WeatherTimeFormatter
import com.kusl.myweather.data.location.LocationResult
import com.kusl.myweather.domain.model.locate
import com.kusl.myweather.testing.MutableTimeSource
import com.kusl.myweather.testing.Samples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class TileCaptionTest {

    private val now = 1_781_889_300_000L
    private val times = WeatherTimeFormatter(ZoneOffset.UTC, MutableTimeSource(now))
    private val nearEast = GeoPoint(36.8500, -76.2674)
    private val tiles = (listOf(Samples.grid) + GridMath.surrounding(Samples.grid)).map {
        if (it.gridX == 84) Samples.tile(it, temperature = 79, summary = "Showers Likely") else Samples.tile(it)
    }

    private fun fix(accuracy: Float?, isPrecise: Boolean = true, ageMs: Long = 0) = LocationResult.Available(
        point = nearEast,
        accuracyMeters = accuracy,
        fixTimeMs = now - ageMs,
        isPrecise = isPrecise,
    )

    private fun caption(fix: LocationResult.Available?, units: UnitFormatter = UnitFormatter()) =
        describePosition(tiles.locate(nearEast, fix?.accuracyMeters)!!, fix, units, times, now)

    @Test
    fun `a sharp fix says how far the edge is and what is past it`() {
        assertEquals(
            "You're about 400 ft from the east edge of your square. Next square east: 79\u00B0, Showers Likely.",
            caption(fix(8f)),
        )
        assertEquals(
            "You're about 130 m from the east edge of your square. Next square east: 79\u00B0, Showers Likely.",
            caption(fix(8f), UnitFormatter(UnitPreferences(distance = DistanceUnit.Kilometers))),
        )
    }

    @Test
    fun `a fix that straddles an edge admits it`() {
        assertEquals(
            "You're near the east edge. Your position is good to about 500 ft, so you could be in either square. " +
                "Next square east: 79\u00B0, Showers Likely.",
            caption(fix(150f)),
        )
        assertTrue("any of 9 squares" in caption(fix(3_000f)))
    }

    @Test
    fun `an approximate fix never claims a square`() {
        assertEquals(
            "Your location is approximate, good to about 1.2 mi, so this square is a best guess.",
            caption(fix(2_000f, isPrecise = false)),
        )
        assertEquals(
            "Your location is approximate, so this square is a best guess.",
            caption(fix(null, isPrecise = false)),
        )
    }

    @Test
    fun `a pin is not called you`() {
        assertTrue(caption(null).startsWith("The pin is about 400 ft from the east edge of its square."))
    }

    @Test
    fun `an older position says so and then disappears`() {
        assertTrue(caption(fix(8f, ageMs = 5 * 60_000)).endsWith("Position from 5 min ago."))
        assertTrue(fix(8f, ageMs = 9 * 60_000).isCurrent(now))
        assertFalse(fix(8f, ageMs = 10 * 60_000).isCurrent(now))
        assertFalse(fix(8f).copy(fixTimeMs = null).isCurrent(now))
    }
}
