package com.kusl.myweather.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.core.GeoPolygon
import com.kusl.myweather.core.LabelBoard
import com.kusl.myweather.core.LabelBox
import com.kusl.myweather.core.MapFrame
import com.kusl.myweather.core.MapLabel
import com.kusl.myweather.core.MapLabelKind
import com.kusl.myweather.core.MapLine
import com.kusl.myweather.core.Sky
import com.kusl.myweather.data.location.LocationResult
import com.kusl.myweather.domain.Basemap
import com.kusl.myweather.domain.MapSlice
import com.kusl.myweather.domain.model.ForecastPeriod
import com.kusl.myweather.domain.model.WeatherTile
import com.kusl.myweather.domain.model.sky
import com.kusl.myweather.domain.model.temperatureF
import com.kusl.myweather.ui.theme.GlyphColors
import com.kusl.myweather.ui.theme.LocalGlyphColors
import com.kusl.myweather.ui.theme.LocalMapColors
import com.kusl.myweather.ui.theme.LocalUnits
import com.kusl.myweather.ui.theme.MapColors
import com.kusl.myweather.ui.theme.Thermal
import kotlin.math.roundToInt

val LocalBasemap = staticCompositionLocalOf { Basemap { null } }

private const val SAME_SPOT_METERS = 40.0

@Immutable
internal class TileScene(val tiles: List<WeatherTile>, val cells: List<GeoPolygon>, val frame: MapFrame) {
    companion object {
        fun of(tiles: List<WeatherTile>): TileScene? {
            val ordered = tiles.sortedWith(compareBy({ -it.grid.gridY }, { it.grid.gridX }))
            val cells = ordered.map { it.forecast?.cell ?: return null }
            return TileScene(ordered, cells, MapFrame.around(cells) ?: return null)
        }
    }
}

@Composable
internal fun rememberMapSlice(frame: MapFrame?): MapSlice? {
    val basemap = LocalBasemap.current
    val slice by produceState<MapSlice?>(null, basemap, frame) { value = frame?.let { basemap.around(it.bounds) } }
    return slice
}

@Composable
internal fun TileMap(
    scene: TileScene,
    slice: MapSlice?,
    place: GeoPoint,
    fix: LocationResult.Available?,
    nowMs: Long,
    onTileSelected: (WeatherTile) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalMapColors.current
    val center = scene.tiles.first { it.isPrimary }.grid
    val periods = remember(scene, nowMs) { scene.tiles.map { it.forecast?.currentAt(nowMs) } }
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(scene.frame.aspectRatio)
            .clip(MaterialTheme.shapes.medium)
            .background(colors.land),
    ) {
        if (slice != null) Spacer(Modifier.matchParentSize().drawMap(slice, scene.frame, colors))
        scene.tiles.forEachIndexed { index, tile ->
            val period = periods[index]
            if (period != null) {
                key(tile.grid) {
                    Square(
                        tile = tile,
                        period = period,
                        outline = remember(scene) { SquareOutline.of(scene.cells[index], scene.frame) },
                        spoken = describeTile(tile, period, directionFrom(center, tile.grid), LocalUnits.current),
                        onSelected = { onTileSelected(tile) },
                    )
                }
            }
        }
        Markings(scene, periods, slice, place, fix, colors, Modifier.matchParentSize())
    }
}

@Composable
private fun Square(
    tile: WeatherTile,
    period: ForecastPeriod,
    outline: SquareOutline,
    spoken: String,
    onSelected: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val heat = Thermal.color(period.temperatureF).copy(alpha = if (tile.isPrimary) 0.38f else 0.22f)
    val tint by animateColorAsState(heat, label = "square tint")
    Box(
        Modifier
            .placedAt(outline)
            .clip(outline)
            .background(tint)
            .clickable(
                interactionSource = interactions,
                indication = ripple(),
                enabled = !tile.isPrimary,
                onClick = onSelected,
            )
            .clearAndSetSemantics { tileSemantics(tile, spoken, onSelected) },
    )
}

private class SquareOutline(
    private val corners: List<Offset>,
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(pathThrough(corners.map { Offset(it.x * size.width, it.y * size.height) }))

    companion object {
        fun of(cell: GeoPolygon, frame: MapFrame): SquareOutline {
            val corners = cell.corners.map { Offset(frame.x(it.longitude), frame.y(it.latitude)) }
            val left = corners.minOf { it.x }
            val top = corners.minOf { it.y }
            val width = corners.maxOf { it.x } - left
            val height = corners.maxOf { it.y } - top
            return SquareOutline(
                corners = corners.map { Offset((it.x - left) / width, (it.y - top) / height) },
                left = left,
                top = top,
                width = width,
                height = height,
            )
        }
    }
}

private fun Modifier.placedAt(outline: SquareOutline): Modifier = layout { measurable, constraints ->
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val placeable = measurable.measure(
        Constraints.fixed((outline.width * width).roundToInt(), (outline.height * height).roundToInt()),
    )
    layout(width, height) {
        placeable.place((outline.left * width).roundToInt(), (outline.top * height).roundToInt())
    }
}

private fun pathThrough(corners: List<Offset>): Path = Path().apply {
    corners.forEachIndexed { index, corner ->
        if (index == 0) moveTo(corner.x, corner.y) else lineTo(corner.x, corner.y)
    }
    close()
}

private fun Modifier.drawMap(slice: MapSlice, frame: MapFrame, colors: MapColors): Modifier = drawWithCache {
    val water = slice.tiles.map { tile ->
        Path().apply {
            fillType = PathFillType.EvenOdd
            tile.water.forEach { trace(it, frame, size, isClosed = true) }
        }
    }
    val secondary = Path().apply {
        slice.tiles.forEach { tile -> tile.secondaryRoads.forEach { trace(it, frame, size, isClosed = false) } }
    }
    val primary = Path().apply {
        slice.tiles.forEach { tile -> tile.primaryRoads.forEach { trace(it, frame, size, isClosed = false) } }
    }
    val thin = Stroke(width = 1.5f * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val thick = Stroke(width = 2.8f * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
    onDrawBehind {
        water.forEach { drawPath(it, colors.water) }
        drawPath(secondary, colors.secondaryRoad, style = thin)
        drawPath(primary, colors.primaryRoad, style = thick)
    }
}

private fun Path.trace(line: MapLine, frame: MapFrame, size: Size, isClosed: Boolean) {
    for (index in 0 until line.size) {
        val x = frame.x(line.longitudes[index]) * size.width
        val y = frame.y(line.latitudes[index]) * size.height
        if (index == 0) moveTo(x, y) else lineTo(x, y)
    }
    if (isClosed) close()
}

private class Plate(
    val center: Offset,
    val sky: Sky?,
    val temperature: TextLayoutResult,
    val chance: TextLayoutResult?,
)

private class Sign(val label: MapLabel, val text: TextLayoutResult)

@Composable
private fun Markings(
    scene: TileScene,
    periods: List<ForecastPeriod?>,
    slice: MapSlice?,
    place: GeoPoint,
    fix: LocationResult.Available?,
    colors: MapColors,
    modifier: Modifier,
) {
    val units = LocalUnits.current
    val glyphs = LocalGlyphColors.current
    val accent = MaterialTheme.colorScheme.primary
    val typography = MaterialTheme.typography
    val measurer = rememberTextMeasurer()
    val frame = scene.frame
    val isRoomy = scene.tiles.size <= 9
    val plates = remember(scene, periods, units, typography, colors, measurer) {
        val style = if (isRoomy) typography.titleSmall else typography.labelMedium
        scene.cells.zip(periods).mapNotNull { (cell, period) ->
            if (period == null) return@mapNotNull null
            val chance = period.probabilityOfPrecipitation?.takeIf { isRoomy && it > 0 }
            Plate(
                center = cell.center.let { Offset(frame.x(it.longitude), frame.y(it.latitude)) },
                sky = period.sky.takeIf { isRoomy },
                temperature = measurer.measure(units.degrees(period.temperatureF), style.copy(color = colors.ink)),
                chance = chance?.let { measurer.measure("$it%", typography.labelSmall.copy(color = colors.ink)) },
            )
        }
    }
    val signs = remember(slice, frame, typography, colors, measurer) {
        val style = typography.labelSmall.copy(color = colors.ink)
        slice?.labelsIn(frame).orEmpty().map { Sign(it, measurer.measure(it.text, style)) }
    }
    Canvas(modifier) {
        scene.cells.zip(scene.tiles).sortedBy { (_, tile) -> tile.isPrimary }.forEach { (cell, tile) ->
            val outline = pathThrough(cell.corners.map { on(frame, it) })
            val width = if (tile.isPrimary) 2.5f else 1f
            drawPath(outline, if (tile.isPrimary) accent else colors.line, style = Stroke(width * density))
        }
        val board = LabelBoard(size.width, size.height)
        val here = fix?.point?.takeIf { it in frame }
        val pin = place.takeIf { it in frame && (here == null || it.distanceMetersTo(here) > SAME_SPOT_METERS) }
        listOfNotNull(here, pin).forEach { board.reserve(boxAround(on(frame, it), Size(18f, 18f) * density)) }
        plates.forEach { drawPlate(it, glyphs, colors, board) }
        signs.forEach { drawSign(it, frame, colors, board) }
        if (pin != null) drawPin(on(frame, pin), accent, colors)
        if (here != null) drawHere(on(frame, here), frame.widthOf(fix.accuracyMeters?.toDouble() ?: 0.0), accent)
    }
}

private fun DrawScope.on(frame: MapFrame, point: GeoPoint) =
    Offset(frame.x(point.longitude) * size.width, frame.y(point.latitude) * size.height)

private fun boxAround(center: Offset, extent: Size) = LabelBox(
    left = center.x - extent.width / 2,
    top = center.y - extent.height / 2,
    right = center.x + extent.width / 2,
    bottom = center.y + extent.height / 2,
)

private fun DrawScope.drawPlate(plate: Plate, glyphs: GlyphColors, colors: MapColors, board: LabelBoard) {
    val gap = 3f * density
    val glyphSide = if (plate.sky == null) 0f else 20f * density
    val text = plate.temperature.size
    val chance = plate.chance?.size
    val rowWidth = text.width + if (plate.sky == null) 0f else glyphSide + gap
    val rowHeight = maxOf(glyphSide, text.height.toFloat())
    val extent = Size(
        width = maxOf(rowWidth, chance?.width?.toFloat() ?: 0f) + 4 * gap,
        height = rowHeight + (chance?.height ?: 0) + gap,
    )
    val middle = Offset(plate.center.x * size.width, plate.center.y * size.height)
    val box = boxAround(middle, extent)
    board.reserve(box)
    drawBadge(box, colors.plate)
    val top = box.top + gap / 2
    val left = middle.x - rowWidth / 2
    plate.sky?.let { drawWeatherGlyph(it, glyphs, Offset(left, top + (rowHeight - glyphSide) / 2), glyphSide) }
    drawText(
        plate.temperature,
        topLeft = Offset(left + rowWidth - text.width, top + (rowHeight - text.height) / 2),
    )
    plate.chance?.let { drawText(it, topLeft = Offset(middle.x - it.size.width / 2f, top + rowHeight)) }
}

private fun DrawScope.drawSign(sign: Sign, frame: MapFrame, colors: MapColors, board: LabelBoard) {
    val text = sign.text.size
    val isPlace = sign.label.kind == MapLabelKind.Place
    val margin = if (isPlace) 2f * density else 4f * density
    val box = boxAround(on(frame, sign.label.point), Size(text.width + 2 * margin, text.height + density))
    if (!board.claim(box)) return
    val topLeft = Offset(box.left + margin, box.top + density / 2)
    if (isPlace) {
        val halo = Stroke(width = 3f * density, join = StrokeJoin.Round)
        drawText(sign.text, color = colors.land, topLeft = topLeft, drawStyle = halo)
    } else {
        drawBadge(box, colors.sign)
    }
    drawText(sign.text, color = colors.ink, topLeft = topLeft, drawStyle = Fill)
}

private fun DrawScope.drawBadge(box: LabelBox, color: Color) {
    val radius = 6f * density
    drawRoundRect(
        color = color,
        topLeft = Offset(box.left, box.top),
        size = Size(box.right - box.left, box.bottom - box.top),
        cornerRadius = CornerRadius(radius, radius),
    )
}

private fun DrawScope.drawPin(at: Offset, accent: Color, colors: MapColors) {
    drawCircle(colors.sign, 6f * density, at)
    drawCircle(accent, 6f * density, at, style = Stroke(3f * density))
}

private fun DrawScope.drawHere(at: Offset, reach: Float, accent: Color) {
    val radius = reach * size.width
    if (radius > 8f * density) {
        drawCircle(accent.copy(alpha = 0.16f), radius, at)
        drawCircle(accent.copy(alpha = 0.60f), radius, at, style = Stroke(1.2f * density))
    }
    drawCircle(Color.White, 8.5f * density, at)
    drawCircle(accent, 6f * density, at)
}
