package com.kusl.myweather.core

import java.time.DateTimeException
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

object UtcTimestamp {
    private val ISO_MILLIS =
        DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).withZone(ZoneOffset.UTC)
    private val FILE_STAMP = DateTimeFormatter.ofPattern("uuuu-MM-dd-HH-mm-ss", Locale.US)

    fun format(epochMs: Long): String = ISO_MILLIS.format(Instant.ofEpochMilli(epochMs))

    fun parse(text: String?): Long? {
        if (text.isNullOrBlank()) return null
        return try {
            OffsetDateTime.parse(text.trim()).toInstant().toEpochMilli()
        } catch (_: DateTimeException) {
            null
        } catch (_: ArithmeticException) {
            null
        }
    }

    fun fileStamp(epochMs: Long, zone: ZoneId): String =
        FILE_STAMP.format(Instant.ofEpochMilli(epochMs).atZone(zone))
}
