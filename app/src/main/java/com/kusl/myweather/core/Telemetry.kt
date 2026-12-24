package com.kusl.myweather.core

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class LogLevel { DEBUG, INFO, WARN, ERROR }

enum class LogFilter(val label: String) {
    All("All"),
    Info("Info"),
    Warn("Warn"),
    Error("Error"),
    ;

    fun accepts(level: LogLevel): Boolean = when (this) {
        All -> true
        Info -> level == LogLevel.INFO
        Warn -> level == LogLevel.WARN
        Error -> level == LogLevel.ERROR
    }
}

data class LogEntry(
    val id: Uuid7,
    val epochMs: Long,
    val level: LogLevel,
    val tag: String,
    val message: String,
) {
    fun toExportLine(): String =
        "${UtcTimestamp.format(epochMs)} $id ${level.name.first()} [$tag] $message"
}

object CoordinateRedactor {
    private val PRECISE = Regex("""(-?\d{1,3}\.\d)\d{2,}""")

    fun redact(message: String): String = PRECISE.replace(message) { "${it.groupValues[1]}x" }
}

class TelemetryLog(
    private val clock: TimeSource = SystemTimeSource,
    private val ids: Uuid7Generator = Uuid7Generator(clock),
    private val capacity: Int = 200,
) {
    private val lock = Any()
    private val buffer = ArrayDeque<LogEntry>(capacity)
    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())

    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()

    fun record(level: LogLevel, tag: String, message: String): LogEntry = synchronized(lock) {
        val entry = LogEntry(ids.next(), clock.nowMs(), level, tag, CoordinateRedactor.redact(message))
        while (buffer.size >= capacity) buffer.removeFirst()
        buffer.addLast(entry)
        _entries.value = buffer.toList()
        entry
    }

    fun clear() = synchronized(lock) {
        buffer.clear()
        _entries.value = emptyList()
    }

    fun exportText(filter: LogFilter = LogFilter.All): String =
        entries.value.filter { filter.accepts(it.level) }.joinToString("\n") { it.toExportLine() }
}

object Telemetry {
    private const val LOG_TAG = "MyWeather"
    private val log = TelemetryLog()

    val entries: StateFlow<List<LogEntry>> = log.entries

    fun d(tag: String, message: String) = write(LogLevel.DEBUG, tag, message, null)
    fun i(tag: String, message: String) = write(LogLevel.INFO, tag, message, null)
    fun w(tag: String, message: String) = write(LogLevel.WARN, tag, message, null)
    fun e(tag: String, message: String, throwable: Throwable? = null) = write(LogLevel.ERROR, tag, message, throwable)

    fun clear() = log.clear()

    fun exportText(filter: LogFilter = LogFilter.All): String = log.exportText(filter)

    private fun write(level: LogLevel, tag: String, message: String, throwable: Throwable?) {
        val text = if (throwable != null) "$message \u2014 ${throwable.javaClass.simpleName}: ${throwable.message}" else message
        val line = log.record(level, tag, text).let { "[${it.tag}] ${it.message}" }
        when (level) {
            LogLevel.DEBUG -> Log.d(LOG_TAG, line)
            LogLevel.INFO -> Log.i(LOG_TAG, line)
            LogLevel.WARN -> Log.w(LOG_TAG, line)
            LogLevel.ERROR -> Log.e(LOG_TAG, line)
        }
    }
}
