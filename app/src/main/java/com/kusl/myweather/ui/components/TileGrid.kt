package com.kusl.myweather.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.core.GridPoint
import com.kusl.myweather.core.UnitFormatter
import com.kusl.myweather.core.WeatherTimeFormatter
import com.kusl.myweather.data.location.LocationResult
import com.kusl.myweather.domain.model.ForecastPeriod
import com.kusl.myweather.domain.model.WeatherTile
import com.kusl.myweather.domain.model.locate
import com.kusl.myweather.domain.model.sky
import com.kusl.myweather.domain.model.temperatureF
import com.kusl.myweather.ui.AppIcons
import com.kusl.myweather.ui.theme.LocalMotion
import com.kusl.myweather.ui.theme.LocalUnits
import com.kusl.myweather.ui.theme.Thermal
import kotlin.math.abs
import kotlin.math.max

private const val NOMINAL_CELL_METERS = 2_500.0
private const val METERS_PER_MILE = 1_609.344

@Composable
fun TileGrid(
    tiles: List<WeatherTile>,
    place: GeoPoint,
    fix: LocationResult.Available?,
    times: WeatherTimeFormatter,
    nowMs: Long,
    isRecentered: Boolean,
    onTileSelected: (WeatherTile) -> Unit,
    onReturn: () -> Unit,
    onUsePreciseLocation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = tiles.firstOrNull { it.isPrimary } ?: return
    val units = LocalUnits.current
    val scene = remember(tiles) { TileScene.of(tiles) }
    val live = fix?.takeIf { it.isCurrent(nowMs) }
    val side = primary.forecast?.cell?.sideMeters ?: NOMINAL_CELL_METERS
    GlassCard(modifier.fillMaxWidth()) {
        SectionTitle("Around you")
        Text(
            text = "North is up. Each square is about ${units.distance(side / METERS_PER_MILE)} across. " +
                "Tap one to see the weather there.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 12.dp),
        )
        AnimatedVisibility(visible = isRecentered) {
            AssistChip(
                onClick = onReturn,
                label = { Text("Back to original location") },
                leadingIcon = { Icon(AppIcons.LocationOn, contentDescription = null) },
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        if (scene == null) {
            PlainGrid(tiles, nowMs, onTileSelected)
        } else {
            Neighborhood(scene, place, live, times, nowMs, onTileSelected, onUsePreciseLocation)
        }
    }
}

@Composable
private fun PlainGrid(tiles: List<WeatherTile>, nowMs: Long, onTileSelected: (WeatherTile) -> Unit) {
    CompassLabel("N")
    Row(verticalAlignment = Alignment.CenterVertically) {
        CompassLabel("W", Modifier.padding(end = 6.dp))
        Crossfade(
            targetState = tiles,
            animationSpec = tween(fadeMs()),
            modifier = Modifier.weight(1f),
            label = "neighborhood",
        ) { shown -> Matrix(shown, nowMs, onTileSelected) }
        CompassLabel("E", Modifier.padding(start = 6.dp))
    }
    CompassLabel("S")
}

@Composable
private fun fadeMs(): Int = if (LocalMotion.current.reduced) 120 else 350

@Composable
private fun Neighborhood(
    scene: TileScene,
    place: GeoPoint,
    live: LocationResult.Available?,
    times: WeatherTimeFormatter,
    nowMs: Long,
    onTileSelected: (WeatherTile) -> Unit,
    onUsePreciseLocation: () -> Unit,
) {
    val units = LocalUnits.current
    val slice = rememberMapSlice(scene.frame)
    val here = remember(scene, live) { live?.let { scene.tiles.locate(it.point, it.accuracyMeters) } }
    val pinned = remember(scene, place) { scene.tiles.locate(place) }
    val position = here ?: pinned
    Crossfade(targetState = scene, animationSpec = tween(fadeMs()), label = "neighborhood map") { shown ->
        TileMap(shown, slice, place, live, nowMs, onTileSelected)
    }
    if (position != null) {
        Text(
            text = describePosition(position, live.takeIf { here != null }, units, times, nowMs),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp),
        )
    }
    if (here != null && live?.isPrecise == false) {
        TextButton(onClick = onUsePreciseLocation) { Text("Use precise location") }
    }
    if (slice != null) {
        Text(
            text = "Map: ${slice.title}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp),
        )
    }
}

@Composable
private fun CompassLabel(text: String, modifier: Modifier = Modifier) {
    val placement = if (text == "N" || text == "S") modifier.fillMaxWidth().padding(vertical = 4.dp) else modifier
    Box(placement, contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Matrix(
    tiles: List<WeatherTile>,
    nowMs: Long,
    onTileSelected: (WeatherTile) -> Unit,
) {
    val center = tiles.first { it.isPrimary }.grid
    val reach = tiles.maxOf { max(abs(it.grid.gridX - center.gridX), abs(it.grid.gridY - center.gridY)) }.coerceAtLeast(1)
    val columns = center.gridX - reach..center.gridX + reach
    val rows = center.gridY + reach downTo center.gridY - reach
    val byCell = remember(tiles) { tiles.associateBy { it.grid.gridX to it.grid.gridY } }
    val density = columns.count()
    val gap = if (density > 5) 4.dp else 8.dp
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        for (y in rows) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (x in columns) {
                    val tile = byCell[x to y]
                    val period = tile?.forecast?.currentAt(nowMs)
                    if (tile == null || period == null) {
                        EmptyCell(Modifier.weight(1f))
                    } else {
                        TileCell(
                            tile = tile,
                            period = period,
                            direction = directionFrom(center, tile.grid),
                            density = density,
                            onSelected = { onTileSelected(tile) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyCell(modifier: Modifier) {
    Box(
        modifier
            .aspectRatio(1f)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f)),
    )
}

@Composable
private fun TileCell(
    tile: WeatherTile,
    period: ForecastPeriod,
    direction: String,
    density: Int,
    onSelected: () -> Unit,
    modifier: Modifier,
) {
    val units = LocalUnits.current
    val interactions = remember { MutableInteractionSource() }
    val shape = if (density > 5) MaterialTheme.shapes.small else MaterialTheme.shapes.medium
    val heat = Thermal.color(period.temperatureF)
    val tint by animateColorAsState(heat.copy(alpha = if (tile.isPrimary) 0.46f else 0.30f), label = "tile tint")
    val accent = MaterialTheme.colorScheme.primary
    val chance = period.probabilityOfPrecipitation?.takeIf { it > 0 }
    val spoken = describeTile(tile, period, direction, units)
    val outline = if (tile.isPrimary) {
        Modifier
            .shadow(10.dp, shape, ambientColor = accent, spotColor = accent)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(BorderStroke(2.dp, accent), shape)
    } else {
        Modifier.clip(shape).border(1.dp, heat.copy(alpha = 0.55f), shape)
    }
    Column(
        modifier = modifier
            .aspectRatio(1f)
            .springyPress(interactions)
            .then(outline)
            .background(tint)
            .clickable(
                interactionSource = interactions,
                indication = ripple(),
                enabled = !tile.isPrimary,
                onClick = onSelected,
            )
            .clearAndSetSemantics { tileSemantics(tile, spoken, onSelected) }
            .padding(2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (density <= 5) WeatherGlyph(period.sky, if (density <= 3) 32.dp else 20.dp)
        Text(
            text = units.degrees(period.temperatureF),
            style = if (density <= 3) MaterialTheme.typography.titleLarge else MaterialTheme.typography.labelLarge,
            maxLines = 1,
        )
        if (density <= 3 && chance != null) {
            Text(
                text = "$chance%",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

internal fun describeTile(tile: WeatherTile, period: ForecastPeriod, direction: String, units: UnitFormatter): String =
    buildString {
        append(if (tile.isPrimary) "Center" else direction)
        append(", ").append(units.temperature(period.temperatureF)).append(", ").append(period.shortForecast)
        val chance = period.probabilityOfPrecipitation ?: 0
        if (chance > 0) append(", $chance percent chance of precipitation")
    }

internal fun SemanticsPropertyReceiver.tileSemantics(tile: WeatherTile, spoken: String, onSelected: () -> Unit) {
    contentDescription = spoken
    selected = tile.isPrimary
    if (!tile.isPrimary) {
        role = Role.Button
        onClick(label = "Center on this square") {
            onSelected()
            true
        }
    }
}

internal fun directionFrom(center: GridPoint, cell: GridPoint): String {
    val vertical = when {
        cell.gridY > center.gridY -> "North"
        cell.gridY < center.gridY -> "South"
        else -> ""
    }
    val horizontal = when {
        cell.gridX > center.gridX -> "east"
        cell.gridX < center.gridX -> "west"
        else -> ""
    }
    return (vertical + horizontal).replaceFirstChar(Char::uppercase)
}
