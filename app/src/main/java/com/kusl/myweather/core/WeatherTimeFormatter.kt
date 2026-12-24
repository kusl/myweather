package com.kusl.myweather.core

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

class WeatherTimeFormatter(
    private val zone: ZoneId,
    private val clock: TimeSource = SystemTimeSource,
    locale: Locale = Locale.US,
) {
    private val time = DateTimeFormatter.ofPattern("h:mm a", locale)
    private val hourOnly = DateTimeFormatter.ofPattern("h a", locale)
    private val weekday = DateTimeFormatter.ofPattern("EEE", locale)
    private val date = DateTimeFormatter.ofPattern("MMM d", locale)
    private val dateYear = DateTimeFormatter.ofPattern("MMM d, uuuu", locale)
    private val full = DateTimeFormatter.ofPattern("EEE, MMM d, h:mm a z", locale)

    fun age(epochMs: Long): String {
        val elapsed = (clock.nowMs() - epochMs).coerceAtLeast(0L)
        val minutes = elapsed / MINUTE_MS
        val hours = elapsed / HOUR_MS
        val days = elapsed / DAY_MS
        return when {
            minutes < 1 -> "just now"
            minutes < 60 -> "$minutes min ago"
            hours < 24 -> "$hours ${plural(hours, "hour")} ago"
            days < RELATIVE_DAYS -> "$days ${plural(days, "day")} ago"
            else -> absoluteDay(epochMs)
        }
    }

    fun compactAge(epochMs: Long): String {
        val elapsed = (clock.nowMs() - epochMs).coerceAtLeast(0L)
        val minutes = elapsed / MINUTE_MS
        val hours = elapsed / HOUR_MS
        val days = elapsed / DAY_MS
        return when {
            minutes < 1 -> "just now"
            minutes < 60 -> "${minutes}m ago"
            hours < 24 -> "${hours}h ago"
            days < RELATIVE_DAYS -> "${days}d ago"
            else -> at(epochMs).format(date)
        }
    }

    fun updated(epochMs: Long): String = "Updated ${age(epochMs)}"

    fun expires(iso: String?): String? {
        val epochMs = UtcTimestamp.parse(iso) ?: return null
        val remaining = epochMs - clock.nowMs()
        return if (remaining > 0) "Expires in ${duration(remaining)}" else "Expired ${age(epochMs)}"
    }

    fun ends(iso: String?): String? {
        val epochMs = UtcTimestamp.parse(iso) ?: return null
        val remaining = epochMs - clock.nowMs()
        return if (remaining > 0) "Ends in ${duration(remaining)}" else "Ended ${age(epochMs)}"
    }

    fun begins(iso: String?): String? {
        val epochMs = UtcTimestamp.parse(iso) ?: return null
        val remaining = epochMs - clock.nowMs()
        return if (remaining > 0) "Starts in ${duration(remaining)}" else "In effect"
    }

    fun window(startIso: String?, endIso: String?): String? {
        val start = UtcTimestamp.parse(startIso)?.let(::at) ?: return null
        val end = UtcTimestamp.parse(endIso)?.let(::at)
        val opening = "${dayLabel(start.toLocalDate())} ${start.format(time)}"
        if (end == null) return opening
        val sameDay = start.toLocalDate() == end.toLocalDate()
        val closing = if (sameDay) end.format(time) else "${dayLabel(end.toLocalDate())} ${end.format(time)}"
        return "$opening \u2013 $closing"
    }

    fun hour(iso: String?): String? = UtcTimestamp.parse(iso)?.let { at(it).format(hourOnly) }

    fun clockTime(iso: String?): String? = UtcTimestamp.parse(iso)?.let { at(it).format(time) }

    fun dayAndTime(iso: String?): String? = UtcTimestamp.parse(iso)?.let {
        val moment = at(it)
        "${dayLabel(moment.toLocalDate())} ${moment.format(time)}"
    }

    fun absolute(epochMs: Long): String = at(epochMs).format(full)

    private fun at(epochMs: Long): ZonedDateTime = Instant.ofEpochMilli(epochMs).atZone(zone)

    private fun today(): LocalDate = at(clock.nowMs()).toLocalDate()

    private fun dayLabel(day: LocalDate): String {
        val today = today()
        return when (ChronoUnit.DAYS.between(today, day)) {
            -1L -> "Yesterday"
            0L -> "Today"
            1L -> "Tomorrow"
            in 2L..6L -> day.format(weekday)
            else -> day.format(if (day.year == today.year) date else dateYear)
        }
    }

    private fun absoluteDay(epochMs: Long): String {
        val moment = at(epochMs)
        val pattern = if (moment.year == today().year) date else dateYear
        return "${moment.format(pattern)}, ${moment.format(time)}"
    }

    private fun duration(ms: Long): String {
        val totalMinutes = (ms / MINUTE_MS).coerceAtLeast(1L)
        val days = totalMinutes / (24 * 60)
        val hours = totalMinutes / 60 % 24
        val minutes = totalMinutes % 60
        return when {
            days > 0 -> if (hours > 0) "${days}d ${hours}h" else "${days}d"
            hours > 0 -> if (minutes > 0) "${hours}h ${minutes}m" else "${hours}h"
            else -> "${minutes}m"
        }
    }

    private fun plural(count: Long, unit: String) = if (count == 1L) unit else "${unit}s"

    companion object {
        private const val MINUTE_MS = 60_000L
        private const val HOUR_MS = 60 * MINUTE_MS
        private const val DAY_MS = 24 * HOUR_MS
        private const val RELATIVE_DAYS = 7

        fun zoneOrDefault(id: String?, fallback: ZoneId = ZoneId.systemDefault()): ZoneId {
            if (id.isNullOrBlank()) return fallback
            return try {
                ZoneId.of(id)
            } catch (_: DateTimeException) {
                fallback
            }
        }
    }
}
