package com.kusl.myweather.core

import com.kusl.myweather.testing.MutableTimeSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class WeatherTimeFormatterTest {

    private val clock = MutableTimeSource(at("2026-06-19T18:00:00Z"))
    private val newYork = WeatherTimeFormatter(ZoneId.of("America/New_York"), clock)

    private fun at(iso: String) = Instant.parse(iso).toEpochMilli()
    private fun minutesAgo(minutes: Long) = clock.now - minutes * 60_000

    @Test
    fun `recent moments are relative`() {
        assertEquals("Updated just now", newYork.updated(minutesAgo(0)))
        assertEquals("Updated 4 min ago", newYork.updated(minutesAgo(4)))
        assertEquals("1 hour ago", newYork.age(minutesAgo(60)))
        assertEquals("3 hours ago", newYork.age(minutesAgo(3 * 60 + 40)))
        assertEquals("1 day ago", newYork.age(minutesAgo(26 * 60)))
        assertEquals("6 days ago", newYork.age(minutesAgo(6 * 24 * 60)))
    }

    @Test
    fun `older moments become dates`() {
        assertEquals("Jun 9, 2:00 PM", newYork.age(at("2026-06-09T18:00:00Z")))
        assertEquals("Dec 24, 2025, 1:00 PM", newYork.age(at("2025-12-24T18:00:00Z")))
        assertEquals("Jun 9", newYork.compactAge(at("2026-06-09T18:00:00Z")))
    }

    @Test
    fun `compact ages fit the header`() {
        assertEquals("just now", newYork.compactAge(minutesAgo(0)))
        assertEquals("18m ago", newYork.compactAge(minutesAgo(18)))
        assertEquals("3h ago", newYork.compactAge(minutesAgo(3 * 60)))
        assertEquals("2d ago", newYork.compactAge(minutesAgo(48 * 60)))
    }

    @Test
    fun `a clock behind the server never shows a negative age`() {
        assertEquals("just now", newYork.age(clock.now + 90_000))
    }

    @Test
    fun `expiry counts down and then up`() {
        assertEquals("Expires in 2h 15m", newYork.expires("2026-06-19T16:15:00-04:00"))
        assertEquals("Expires in 2h", newYork.expires("2026-06-19T16:00:00-04:00"))
        assertEquals("Expires in 1m", newYork.expires("2026-06-19T14:00:20-04:00"))
        assertEquals("Expires in 1d 6h", newYork.expires("2026-06-21T00:00:00Z"))
        assertEquals("Expired 10 min ago", newYork.expires("2026-06-19T13:50:00-04:00"))
        assertEquals("Ends in 30m", newYork.ends("2026-06-19T18:30:00Z"))
        assertEquals("Ended 1 hour ago", newYork.ends("2026-06-19T17:00:00Z"))
        assertEquals("Starts in 45m", newYork.begins("2026-06-19T18:45:00Z"))
        assertEquals("In effect", newYork.begins("2026-06-19T17:45:00Z"))
    }

    @Test
    fun `windows name the day in the location's zone`() {
        assertEquals(
            "Today 2:00 PM \u2013 6:00 PM",
            newYork.window("2026-06-19T14:00:00-04:00", "2026-06-19T18:00:00-04:00"),
        )
        assertEquals(
            "Today 6:00 PM \u2013 Tomorrow 6:00 AM",
            newYork.window("2026-06-19T18:00:00-04:00", "2026-06-20T06:00:00-04:00"),
        )
        assertEquals("Mon 6:00 AM", newYork.window("2026-06-22T06:00:00-04:00", null))
        assertEquals("Jul 4 9:00 AM", newYork.dayAndTime("2026-07-04T09:00:00-04:00"))
        assertEquals("Yesterday 11:00 PM", newYork.dayAndTime("2026-06-19T03:00:00Z"))
    }

    @Test
    fun `the same instant reads differently per zone`() {
        val honolulu = WeatherTimeFormatter(ZoneId.of("Pacific/Honolulu"), clock)
        assertEquals("2 PM", newYork.hour("2026-06-19T18:00:00Z"))
        assertEquals("8 AM", honolulu.hour("2026-06-19T18:00:00Z"))
        assertEquals("8:00 AM", honolulu.clockTime("2026-06-19T14:00:00-04:00"))
    }

    @Test
    fun `spring forward skips the missing hour`() {
        clock.now = at("2026-03-08T05:00:00Z")
        assertEquals("1 AM", newYork.hour("2026-03-08T06:00:00Z"))
        assertEquals("3 AM", newYork.hour("2026-03-08T07:00:00Z"))
        assertEquals("Expires in 2h", newYork.expires("2026-03-08T03:00:00-04:00"))
    }

    @Test
    fun `fall back repeats an hour without losing time`() {
        clock.now = at("2026-11-01T05:30:00Z")
        assertEquals("1 AM", newYork.hour("2026-11-01T05:00:00Z"))
        assertEquals("1 AM", newYork.hour("2026-11-01T06:00:00Z"))
        assertEquals("Expires in 1h", newYork.expires("2026-11-01T01:30:00-05:00"))
        assertEquals("Tomorrow 12:30 AM", newYork.dayAndTime("2026-11-02T05:30:00Z"))
    }

    @Test
    fun `unreadable input yields nothing rather than raw text`() {
        assertNull(newYork.expires("soon"))
        assertNull(newYork.window("", ""))
        assertNull(newYork.hour(null))
    }

    @Test
    fun `an unknown zone falls back`() {
        val fallback = ZoneId.of("America/Chicago")
        assertEquals(ZoneId.of("America/Denver"), WeatherTimeFormatter.zoneOrDefault("America/Denver", fallback))
        assertEquals(fallback, WeatherTimeFormatter.zoneOrDefault("Mars/Olympus", fallback))
        assertEquals(fallback, WeatherTimeFormatter.zoneOrDefault(null, fallback))
    }

    @Test
    fun `absolute times carry their zone`() {
        assertEquals("Fri, Jun 19, 2:00 PM EDT", newYork.absolute(clock.now))
    }
}
