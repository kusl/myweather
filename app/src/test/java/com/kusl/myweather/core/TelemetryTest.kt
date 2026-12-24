package com.kusl.myweather.core

import com.kusl.myweather.testing.MutableTimeSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TelemetryTest {

    private val clock = MutableTimeSource(1_781_889_300_045L)
    private val log = TelemetryLog(clock, capacity = 5)

    @Before
    fun setUp() = Telemetry.clear()

    @Test
    fun `an export line carries UTC, a version 7 id, the level and the tag`() {
        val entry = log.record(LogLevel.INFO, "Location", "requesting fix")
        val parts = log.exportText().split(" ", limit = 4)
        assertEquals("2026-06-19T17:15:00.045Z", parts[0])
        assertEquals(entry.id, Uuid7.parse(parts[1]))
        assertEquals("I", parts[2])
        assertEquals("[Location] requesting fix", parts[3])
    }

    @Test
    fun `entries stay in order, oldest first`() {
        listOf("one", "two", "three").forEach { log.record(LogLevel.INFO, "Test", it) }
        assertEquals(listOf("one", "two", "three"), log.entries.value.map { it.message })
        assertEquals(log.entries.value.map { it.id }.sorted(), log.entries.value.map { it.id })
    }

    @Test
    fun `the oldest entries make room for new ones`() {
        repeat(8) { log.record(LogLevel.DEBUG, "Test", "event $it") }
        assertEquals(listOf("event 3", "event 4", "event 5", "event 6", "event 7"), log.entries.value.map { it.message })
    }

    @Test
    fun `filters pick a single level`() {
        LogLevel.entries.forEach { log.record(it, "Test", it.name) }
        assertEquals(4, log.exportText(LogFilter.All).lines().size)
        assertTrue(log.exportText(LogFilter.Warn).endsWith("W [Test] WARN"))
        assertTrue(log.exportText(LogFilter.Error).endsWith("E [Test] ERROR"))
        assertFalse(LogFilter.Info.accepts(LogLevel.DEBUG))
    }

    @Test
    fun `precise coordinates never reach the log`() {
        log.record(LogLevel.INFO, "HttpCache", "MISS https://api.weather.gov/points/36.8512,-76.2834")
        val text = log.exportText()
        assertFalse(text.contains("36.8512"))
        assertFalse(text.contains("76.2834"))
        assertTrue(text.contains("36.8x,-76.2x"))
    }

    @Test
    fun `clear empties the log`() {
        log.record(LogLevel.INFO, "Test", "hello")
        log.clear()
        assertEquals("", log.exportText())
    }

    @Test
    fun `the shared log records every level and the failure`() {
        Telemetry.d("Net", "debug")
        Telemetry.i("Net", "info")
        Telemetry.w("Net", "warn")
        Telemetry.e("Net", "boom", IllegalStateException("bad state"))
        assertEquals(LogLevel.entries, Telemetry.entries.value.map { it.level })
        assertTrue(Telemetry.exportText().endsWith("E [Net] boom \u2014 IllegalStateException: bad state"))
    }
}
