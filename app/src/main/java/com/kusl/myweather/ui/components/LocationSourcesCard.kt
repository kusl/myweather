package com.kusl.myweather.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kusl.myweather.core.UtcTimestamp
import com.kusl.myweather.core.WeatherTimeFormatter
import com.kusl.myweather.domain.model.AreaWeather
import com.kusl.myweather.domain.model.DataOrigin
import com.kusl.myweather.domain.model.LocationSources
import com.kusl.myweather.ui.AppIcons

@Composable
fun LocationSourcesCard(area: AreaWeather, times: WeatherTimeFormatter, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    GlassCard(modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = { expanded = !expanded })
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(AppIcons.Info, contentDescription = null)
            Text("Data sources", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Icon(
                imageVector = if (expanded) AppIcons.ExpandLess else AppIcons.ExpandMore,
                contentDescription = if (expanded) "Hide data sources" else "Show data sources",
            )
        }
        AnimatedVisibility(visible = expanded) {
            SelectionContainer {
                Column(
                    modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    provenance(area, times).forEach { (label, value) -> SourceLine(label, value) }
                    area.sources?.let(::sourceRows).orEmpty().forEach { (label, value) -> SourceLine(label, value) }
                }
            }
        }
    }
}

private fun provenance(area: AreaWeather, times: WeatherTimeFormatter): List<Pair<String, String>> = listOfNotNull(
    "Grid cell" to area.metadata.grid.toString(),
    area.freshness.retrievedAtMs.takeIf { it > 0 }?.let {
        val origin = when (area.freshness.origin) {
            DataOrigin.Network -> "Fetched from NWS"
            DataOrigin.Cache -> "Saved copy, still current"
            DataOrigin.Stale -> "Saved copy, may be out of date"
        }
        origin to "${times.absolute(it)}\n${UtcTimestamp.format(it)}"
    },
    area.primary.updateTime?.let { "Forecast issued" to it },
    area.observation?.timestamp?.let { "Observation time" to it },
)

private fun sourceRows(sources: LocationSources): List<Pair<String, String>> = listOfNotNull(
    sources.forecastOffice?.let { "Forecast office" to it },
    sources.radarStation?.let { "Radar station" to it },
    sources.forecastZone?.let { "Forecast zone" to it },
    sources.county?.let { "County zone" to it },
    sources.fireWeatherZone?.let { "Fire weather zone" to it },
    sources.forecastUrl?.let { "Forecast" to it },
    sources.hourlyForecastUrl?.let { "Hourly forecast" to it },
    sources.gridDataUrl?.let { "Grid data" to it },
    sources.observationStationsUrl?.let { "Observation stations" to it },
)
