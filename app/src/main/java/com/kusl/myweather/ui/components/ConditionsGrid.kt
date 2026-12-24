package com.kusl.myweather.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kusl.myweather.core.Comfort
import com.kusl.myweather.core.Compass
import com.kusl.myweather.core.UnitFormatter
import com.kusl.myweather.core.WeatherTimeFormatter
import com.kusl.myweather.domain.model.CurrentObservation
import com.kusl.myweather.domain.model.FeelsLike
import com.kusl.myweather.domain.model.FeelsLikeSource
import com.kusl.myweather.ui.theme.LocalGlyphColors
import com.kusl.myweather.ui.theme.LocalMotion
import com.kusl.myweather.ui.theme.LocalUnits
import com.kusl.myweather.ui.theme.Thermal

private const val PRESSURE_LOW = 28.8
private const val PRESSURE_HIGH = 31.0
private const val VISIBILITY_FULL = 10.0

private typealias Tile = @Composable (Modifier) -> Unit

@Composable
fun ConditionsGrid(observation: CurrentObservation, times: WeatherTimeFormatter, modifier: Modifier = Modifier) {
    val units = LocalUnits.current
    val tiles = tilesFor(observation, units)
    if (tiles.isEmpty()) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Right now", Modifier.weight(1f))
            stationBadge(observation, times)?.let { Pill(it, Modifier.padding(bottom = 8.dp)) }
        }
        tiles.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                pair.forEach { tile -> tile(Modifier.weight(1f).fillMaxHeight()) }
            }
        }
    }
}

private fun stationBadge(observation: CurrentObservation, times: WeatherTimeFormatter): String? =
    listOfNotNull(observation.stationId, observation.observedAtMs?.let(times::age))
        .takeIf { it.isNotEmpty() }
        ?.joinToString(" \u00B7 ")

private fun tilesFor(observation: CurrentObservation, units: UnitFormatter): List<Tile> = buildList {
    observation.windSpeedMph?.let { speed ->
        add { WindTile(speed, observation.windGustMph, observation.windDirectionDeg, units, it) }
    }
    observation.feelsLike?.let { feels -> add { FeelsLikeTile(feels, observation.temperatureF, units, it) } }
    observation.relativeHumidityPct?.let { humidity ->
        add { HumidityTile(humidity, observation.dewpointF, units, it) }
    }
    if (observation.relativeHumidityPct == null) {
        observation.dewpointF?.let { dewPoint -> add { DewPointTile(dewPoint, units, it) } }
    }
    observation.pressureInHg?.let { pressure -> add { PressureTile(pressure, units, it) } }
    observation.visibilityMiles?.let { visibility -> add { VisibilityTile(visibility, units, it) } }
}

@Composable
private fun MetricTile(
    title: String,
    value: String,
    note: String?,
    modifier: Modifier = Modifier,
    visual: (@Composable () -> Unit)? = null,
) {
    GlassCard(modifier.heightIn(min = 156.dp).semantics(mergeDescendants = true) {}) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (visual != null) {
            Spacer(Modifier.height(10.dp))
            visual()
        }
        Spacer(Modifier.weight(1f).heightIn(min = 10.dp))
        Text(value, style = MaterialTheme.typography.headlineSmall)
        if (note != null) {
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun WindTile(speed: Double, gust: Double?, bearing: Int?, units: UnitFormatter, modifier: Modifier) {
    val ink = MaterialTheme.colorScheme.onSurface
    val accent = LocalGlyphColors.current.needle
    val needle = rememberBearing(bearing)
    val note = listOfNotNull(
        bearing?.takeIf { speed > 0 }?.let { "From ${Compass.cardinal(it)}" },
        gust?.let { "gusts ${units.wind(it)}" },
    ).joinToString(", ").takeIf { it.isNotEmpty() }
    MetricTile("Wind", if (speed < 0.5) "Calm" else units.wind(speed), note, modifier) {
        Canvas(Modifier.size(72.dp)) {
            drawCompass(if (bearing == null || speed < 0.5) null else needle.value, ink, accent)
        }
    }
}

@Composable
private fun rememberBearing(bearing: Int?): Animatable<Float, AnimationVector1D> {
    val still = LocalMotion.current.reduced
    val needle = remember { Animatable(0f) }
    LaunchedEffect(bearing, still) {
        if (bearing == null) return@LaunchedEffect
        val turn = ((bearing - needle.value) % 360f + 540f) % 360f - 180f
        val target = needle.value + turn
        if (still) {
            needle.snapTo(target)
        } else {
            needle.animateTo(target, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow))
        }
    }
    return needle
}

@Composable
private fun FeelsLikeTile(feels: FeelsLike, actual: Double?, units: UnitFormatter, modifier: Modifier) {
    val reason = when (feels.source) {
        FeelsLikeSource.WindChill -> "Wind is making it feel colder"
        FeelsLikeSource.HeatIndex -> "Humidity is making it feel warmer"
    }
    val differs = actual == null || units.degrees(actual) != units.degrees(feels.temperatureF)
    MetricTile(
        title = "Feels like",
        value = units.temperature(feels.temperatureF),
        note = if (differs) reason else "Close to the actual temperature",
        modifier = modifier,
    ) {
        val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
        val ramp = remember { listOf(10.0, 40.0, 60.0, 80.0, 105.0).map(Thermal::color) }
        val needle = MaterialTheme.colorScheme.onSurface
        Canvas(Modifier.size(72.dp)) {
            drawArcMeter(((feels.temperatureF + 10) / 120).toFloat(), track, ramp, needle)
        }
    }
}

@Composable
private fun HumidityTile(humidity: Int, dewPoint: Double?, units: UnitFormatter, modifier: Modifier) {
    val note = dewPoint?.let { "Dew point ${units.degrees(it)} \u00B7 ${Comfort.dewPointLabel(it)}" }
    MetricTile("Humidity", "$humidity%", note, modifier) {
        val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
        val fill = MaterialTheme.colorScheme.primary
        val colors = listOf(fill.copy(alpha = 0.45f), fill)
        Canvas(Modifier.size(72.dp)) { drawArcMeter(humidity / 100f, track, colors) }
    }
}

@Composable
private fun DewPointTile(dewPoint: Double, units: UnitFormatter, modifier: Modifier) {
    MetricTile("Dew point", units.temperature(dewPoint), Comfort.dewPointLabel(dewPoint), modifier)
}

@Composable
private fun PressureTile(inHg: Double, units: UnitFormatter, modifier: Modifier) {
    MetricTile("Pressure", units.pressure(inHg), null, modifier) {
        val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
        val colors = listOf(MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.primary)
        val needle = MaterialTheme.colorScheme.onSurface
        val fraction = ((inHg - PRESSURE_LOW) / (PRESSURE_HIGH - PRESSURE_LOW)).toFloat()
        Canvas(Modifier.size(72.dp)) { drawArcMeter(fraction, track, colors, needle) }
    }
}

@Composable
private fun VisibilityTile(miles: Double, units: UnitFormatter, modifier: Modifier) {
    MetricTile("Visibility", units.distance(miles), Comfort.visibilityLabel(miles), modifier) {
        val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
        val colors = listOf(MaterialTheme.colorScheme.outline, MaterialTheme.colorScheme.primary)
        Canvas(Modifier.fillMaxWidth().padding(vertical = 30.dp).height(12.dp)) {
            drawRangeBar((miles / VISIBILITY_FULL).toFloat(), track, colors)
        }
    }
}
