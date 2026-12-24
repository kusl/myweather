package com.kusl.myweather.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kusl.myweather.core.LogEntry
import com.kusl.myweather.core.LogFilter
import com.kusl.myweather.core.LogLevel
import com.kusl.myweather.core.Telemetry
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiagnosticsCard() {
    val entries by Telemetry.entries.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(LogFilter.All) }
    val context = LocalContext.current
    val localTime = remember {
        DateTimeFormatter.ofPattern("MMM d HH:mm:ss", Locale.US).withZone(ZoneId.systemDefault())
    }
    val shown = remember(entries, filter) { entries.filter { filter.accepts(it.level) }.asReversed() }

    SettingsCard("Diagnostics") {
        Text(
            text = "The last ${entries.size} events, kept in memory only. Coordinates are shortened before they're " +
                "logged. Times here are local; copied text uses UTC.",
            style = MaterialTheme.typography.bodyMedium,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LogFilter.entries.forEach { option ->
                FilterChip(
                    selected = option == filter,
                    onClick = { filter = option },
                    label = { Text("${option.label} ${entries.count { option.accepts(it.level) }}") },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
                onClick = {
                    context.getSystemService(ClipboardManager::class.java)
                        ?.setPrimaryClip(ClipData.newPlainText("MyWeather diagnostics", Telemetry.exportText()))
                },
                enabled = entries.isNotEmpty(),
            ) { Text("Copy all") }
            TextButton(onClick = Telemetry::clear, enabled = entries.isNotEmpty()) { Text("Clear") }
        }
        if (shown.isEmpty()) {
            Text("Nothing to show.", style = MaterialTheme.typography.bodyMedium)
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).animateContentSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(shown, key = { it.id.toString() }) { entry -> LogRow(entry, localTime) }
            }
        }
    }
}

@Composable
private fun LogRow(entry: LogEntry, localTime: DateTimeFormatter) {
    val color = when (entry.level) {
        LogLevel.ERROR -> MaterialTheme.colorScheme.error
        LogLevel.WARN -> MaterialTheme.colorScheme.tertiary
        LogLevel.DEBUG, LogLevel.INFO -> MaterialTheme.colorScheme.onSurface
    }
    Column {
        Text(
            text = "${localTime.format(Instant.ofEpochMilli(entry.epochMs))}  ${entry.level.name}  ${entry.tag}",
            style = MaterialTheme.typography.labelSmall,
            color = color,
        )
        Text(entry.message, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        Text(
            text = entry.id.toString(),
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
