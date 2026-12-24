package com.kusl.myweather.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kusl.myweather.core.Compass
import com.kusl.myweather.core.WeatherTimeFormatter
import com.kusl.myweather.domain.model.ForecastPeriod
import com.kusl.myweather.domain.model.sky
import com.kusl.myweather.domain.model.temperatureF
import com.kusl.myweather.ui.AppIcons
import com.kusl.myweather.ui.theme.LocalGlyphColors
import com.kusl.myweather.ui.theme.LocalUnits

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeriodDetailSheet(period: ForecastPeriod, times: WeatherTimeFormatter, onDismiss: () -> Unit) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            SheetHero(period, times)
            StatChips(period)
            period.detailedForecast.takeIf { it.isNotBlank() }?.let {
                SelectionContainer { Text(it, style = MaterialTheme.typography.bodyLarge) }
            }
            SourceDetails(period)
        }
    }
}

@Composable
private fun SheetHero(period: ForecastPeriod, times: WeatherTimeFormatter) {
    val units = LocalUnits.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        WeatherGlyph(period.sky, 84.dp)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (period.name.isNotBlank()) Text(period.name, style = MaterialTheme.typography.titleLarge)
                Pill(
                    text = if (period.isDaytime) "Day" else "Night",
                    container = MaterialTheme.colorScheme.secondaryContainer,
                    content = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            Text(units.temperature(period.temperatureF), style = MaterialTheme.typography.displayMedium)
            Text(period.shortForecast, style = MaterialTheme.typography.titleMedium)
            times.window(period.startTime, period.endTime)?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StatChips(period: ForecastPeriod) {
    val units = LocalUnits.current
    val wind = units.windText(period.windSpeed)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        period.probabilityOfPrecipitation?.let { chance ->
            StatChip("Precipitation", "$chance%") {
                val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                val color = MaterialTheme.colorScheme.primary
                Canvas(Modifier.size(40.dp)) { drawArcMeter(chance / 100f, track, listOf(color, color)) }
            }
        }
        if (wind.isNotBlank()) {
            StatChip("Wind", "$wind ${period.windDirection}".trim()) {
                val ink = MaterialTheme.colorScheme.onSurface
                val accent = LocalGlyphColors.current.needle
                Canvas(Modifier.size(40.dp)) { drawCompass(Compass.degrees(period.windDirection), ink, accent) }
            }
        }
    }
}

@Composable
private fun RowScope.StatChip(label: String, value: String, visual: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .weight(1f)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .heightIn(min = 72.dp)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        visual()
        Column {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun SourceDetails(period: ForecastPeriod) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.small)
                .clickable(role = Role.Button, onClick = { expanded = !expanded })
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Source details",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = if (expanded) AppIcons.ExpandLess else AppIcons.ExpandMore,
                contentDescription = if (expanded) "Hide source details" else "Show source details",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AnimatedVisibility(visible = expanded) {
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SourceLine("Starts", period.startTime)
                    SourceLine("Ends", period.endTime)
                    SourceLine("NWS icon", period.icon)
                }
            }
        }
    }
}

@Composable
internal fun SourceLine(label: String, value: String) {
    if (value.isBlank()) return
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall)
    }
}
