package com.kusl.myweather.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.util.Locale

class UtcTimestampTest {

    @Test
    fun `always writes milliseconds and a trailing Z`() {
        assertEquals("1970-01-01T00:00:00.000Z", UtcTimestamp.format(0))
        assertEquals("2026-06-19T17:15:00.045Z", UtcTimestamp.format(1_781_889_300_045L))
    }

    @Test
    fun `ignores the default locale`() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG-u-nu-arab"))
            assertEquals("2026-06-19T17:15:00.045Z", UtcTimestamp.format(1_781_889_300_045L))
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun `parses the offsets NWS sends`() {
        val expected = 1_781_889_300_000L
        assertEquals(expected, UtcTimestamp.parse("2026-06-19T17:15:00Z"))
        assertEquals(expected, UtcTimestamp.parse("2026-06-19T17:15:00+00:00"))
        assertEquals(expected, UtcTimestamp.parse("2026-06-19T13:15:00-04:00"))
        assertEquals(expected + 45, UtcTimestamp.parse(UtcTimestamp.format(expected + 45)))
    }

    @Test
    fun `rejects anything else`() {
        listOf(null, "", " ", "yesterday", "2026-06-19", "2026-06-19T17:15:00").forEach {
            assertNull(UtcTimestamp.parse(it))
        }
    }

    @Test
    fun `file stamps use the given zone`() {
        assertEquals("2026-06-19-13-15-00", UtcTimestamp.fileStamp(1_781_889_300_000L, ZoneId.of("America/New_York")))
    }
}
