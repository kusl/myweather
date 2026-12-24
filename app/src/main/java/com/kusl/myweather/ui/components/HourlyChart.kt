package com.kusl.myweather.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.kusl.myweather.core.ChartGeometry
import com.kusl.myweather.core.UnitFormatter
import com.kusl.myweather.core.WeatherTimeFormatter
import com.kusl.myweather.domain.model.ForecastPeriod
import com.kusl.myweather.domain.model.sky
import com.kusl.myweather.domain.model.temperatureF
import com.kusl.myweather.ui.feedback.FeedbackCue
import com.kusl.myweather.ui.feedback.LocalWeatherFeedback
import com.kusl.myweather.ui.theme.GlyphColors
import com.kusl.myweather.ui.theme.LocalGlyphColors
import com.kusl.myweather.ui.theme.LocalUnits
import com.kusl.myweather.ui.theme.Thermal
import kotlinx.coroutines.delay

private const val NONE = -1
private const val LABEL_EVERY = 4
private const val TOOLTIP_LINGER_MS = 2_600L

@Composable
fun HourlyChart(
    periods: List<ForecastPeriod>,
    times: WeatherTimeFormatter,
    onPeriodSelected: (ForecastPeriod) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (periods.size < 2) return
    val units = LocalUnits.current
    var asList by rememberSaveable { mutableStateOf(false) }

    GlassCard(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Next ${periods.size} hours", Modifier.weight(1f))
            TextButton(onClick = { asList = !asList }) { Text(if (asList) "Hide list" else "Show list") }
        }
        ScrubbableChart(periods, times, units)
        AnimatedVisibility(visible = asList) { HourlyList(periods, times, units, onPeriodSelected) }
    }
}

@Composable
private fun ScrubbableChart(periods: List<ForecastPeriod>, times: WeatherTimeFormatter, units: UnitFormatter) {
    val feedback = LocalWeatherFeedback.current
    val glyphs = LocalGlyphColors.current
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val labelStyle = MaterialTheme.typography.labelSmall
    val measurer = rememberTextMeasurer()
    var selected by remember(periods) { mutableIntStateOf(NONE) }
    var scrubbing by remember(periods) { mutableStateOf(false) }
    var widthPx by remember { mutableIntStateOf(0) }
    val currentFeedback by rememberUpdatedState(feedback)

    val temperatures = remember(periods) { periods.map { it.temperatureF } }
    val hourLabels = remember(periods, times, labelStyle, muted) {
        periods.map { measurer.measure(times.hour(it.startTime).orEmpty(), labelStyle.copy(color = muted)) }
    }
    val degreeLabels = remember(periods, units, labelStyle, ink) {
        temperatures.map { measurer.measure(units.degrees(it), labelStyle.copy(color = ink)) }
    }
    val lineColors = remember(temperatures) { temperatures.map(Thermal::color) }
    val summary = remember(periods, units, times) { describe(periods, times, units) }

    LaunchedEffect(selected, scrubbing) {
        if (selected != NONE && !scrubbing) {
            delay(TOOLTIP_LINGER_MS)
            selected = NONE
        }
    }

    Box(Modifier.fillMaxWidth().heightIn(min = 58.dp)) {
        val focus = periods.getOrNull(selected)
        if (focus == null) {
            Text(
                text = "Drag across the chart to explore each hour.",
                style = MaterialTheme.typography.bodySmall,
                color = muted,
                modifier = Modifier.padding(start = 4.dp),
            )
        } else {
            HourTooltip(focus, times, units, anchor = (selected + 0.5f) / periods.size, availablePx = widthPx)
        }
    }
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(196.dp)
            .onSizeChanged { widthPx = it.width }
            .clearAndSetSemantics { contentDescription = summary }
            .pointerInput(periods) {
                val plot = plotFor(temperatures, Size(size.width.toFloat(), size.height.toFloat()), density)
                fun focusOn(x: Float) {
                    val index = plot.indexAt(x)
                    if (index != selected) {
                        selected = index
                        currentFeedback.perform(FeedbackCue.ScrubTick)
                    }
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
                        change.consume()
                        scrubbing = true
                        focusOn(change.position.x)
                    }
                    if (drag != null) {
                        horizontalDrag(drag.id) { change ->
                            change.consume()
                            focusOn(change.position.x)
                        }
                    } else if (currentEvent.changes.any { it.id == down.id && it.changedToUp() }) {
                        focusOn(down.position.x)
                    }
                    scrubbing = false
                }
            },
    ) {
        val plot = plotFor(temperatures, size, density)
        drawPrecipitation(periods, plot, glyphs.rain)
        drawTemperature(plot, periods.size, lineColors)
        drawLabels(periods, plot, hourLabels, degreeLabels, glyphs)
        if (selected != NONE) drawFocus(plot, selected, ink, lineColors[selected])
    }
}

private fun plotFor(temperatures: List<Double>, size: Size, density: Float) = ChartGeometry(
    values = temperatures,
    left = 14f * density,
    right = size.width - 14f * density,
    top = 52f * density,
    bottom = size.height - 62f * density,
)

private fun DrawScope.drawPrecipitation(periods: List<ForecastPeriod>, plot: ChartGeometry, color: Color) {
    val base = size.height - 20f * density
    val room = 34f * density
    val barWidth = 6f * density
    periods.forEachIndexed { index, period ->
        val chance = (period.probabilityOfPrecipitation ?: 0).coerceIn(0, 100) / 100f
        if (chance <= 0f) return@forEachIndexed
        val height = (room * chance).coerceAtLeast(2f * density)
        drawRoundRect(
            color = color.copy(alpha = 0.30f + 0.55f * chance),
            topLeft = Offset(plot.xAt(index) - barWidth / 2, base - height),
            size = Size(barWidth, height),
            cornerRadius = CornerRadius(barWidth / 2, barWidth / 2),
        )
    }
}

private fun DrawScope.drawTemperature(plot: ChartGeometry, count: Int, colors: List<Color>) {
    val line = curveThrough(plot, count)
    val floor = size.height - 20f * density
    val area = curveThrough(plot, count).apply {
        lineTo(plot.xAt(count - 1), floor)
        lineTo(plot.xAt(0), floor)
        close()
    }
    val top = (0 until count).minOf(plot::yAt)
    val hottest = colors[(0 until count).minBy(plot::yAt)]
    drawPath(
        path = area,
        brush = Brush.verticalGradient(
            colors = listOf(hottest.copy(alpha = 0.42f), hottest.copy(alpha = 0f)),
            startY = top,
            endY = floor,
        ),
    )
    drawPath(
        path = line,
        brush = Brush.horizontalGradient(colors, startX = plot.xAt(0), endX = plot.xAt(count - 1)),
        style = Stroke(width = 3.2f * density, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

private fun curveThrough(plot: ChartGeometry, count: Int): Path = Path().apply {
    moveTo(plot.xAt(0), plot.yAt(0))
    for (index in 1 until count) {
        val reach = (plot.xAt(index) - plot.xAt(index - 1)) / 3
        cubicTo(
            plot.xAt(index - 1) + reach, plot.yAt(index - 1) + plot.slopeAt(index - 1) / 3,
            plot.xAt(index) - reach, plot.yAt(index) - plot.slopeAt(index) / 3,
            plot.xAt(index), plot.yAt(index),
        )
    }
}

private fun DrawScope.drawLabels(
    periods: List<ForecastPeriod>,
    plot: ChartGeometry,
    hours: List<TextLayoutResult>,
    degrees: List<TextLayoutResult>,
    glyphs: GlyphColors,
) {
    val glyphSide = 22f * density
    for (index in periods.indices step LABEL_EVERY) {
        val x = plot.xAt(index)
        val y = plot.yAt(index)
        fun leftFor(width: Float) = (x - width / 2).coerceIn(0f, (size.width - width).coerceAtLeast(0f))
        val hour = hours[index]
        drawText(hour, topLeft = Offset(leftFor(hour.size.width.toFloat()), size.height - hour.size.height))
        val degree = degrees[index]
        val degreeTop = y - degree.size.height - 7f * density
        drawText(degree, topLeft = Offset(leftFor(degree.size.width.toFloat()), degreeTop))
        drawWeatherGlyph(periods[index].sky, glyphs, Offset(leftFor(glyphSide), degreeTop - glyphSide), glyphSide)
    }
}

private fun DrawScope.drawFocus(plot: ChartGeometry, index: Int, ink: Color, dot: Color) {
    val x = plot.xAt(index)
    val center = Offset(x, plot.yAt(index))
    drawLine(
        color = ink.copy(alpha = 0.55f),
        start = Offset(x, 0f),
        end = Offset(x, size.height - 20f * density),
        strokeWidth = 1.2f * density,
    )
    drawCircle(ink, 7.5f * density, center)
    drawCircle(dot, 5.2f * density, center)
}

@Composable
private fun HourTooltip(
    period: ForecastPeriod,
    times: WeatherTimeFormatter,
    units: UnitFormatter,
    anchor: Float,
    availablePx: Int,
) {
    var ownWidth by remember { mutableIntStateOf(0) }
    Column(
        Modifier
            .onSizeChanged { ownWidth = it.width }
            .offset {
                val room = (availablePx - ownWidth).coerceAtLeast(0)
                IntOffset((anchor * availablePx - ownWidth / 2f).toInt().coerceIn(0, room), 0)
            },
    ) {
        Text(
            text = "${times.dayAndTime(period.startTime).orEmpty()} \u00B7 ${units.temperature(period.temperatureF)}",
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            text = listOfNotNull(
                period.shortForecast.takeIf { it.isNotBlank() },
                period.probabilityOfPrecipitation?.let { "$it% precip" },
                "${units.windText(period.windSpeed)} ${period.windDirection}".trim().takeIf { it.isNotEmpty() },
            ).joinToString(" \u00B7 "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
        )
    }
}

@Composable
private fun HourlyList(
    periods: List<ForecastPeriod>,
    times: WeatherTimeFormatter,
    units: UnitFormatter,
    onPeriodSelected: (ForecastPeriod) -> Unit,
) {
    Column(Modifier.padding(top = 12.dp)) {
        periods.forEach { period ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            PeriodRow(
                title = times.dayAndTime(period.startTime) ?: period.name,
                period = period,
                units = units,
                onClick = { onPeriodSelected(period) },
            )
        }
    }
}

private fun describe(periods: List<ForecastPeriod>, times: WeatherTimeFormatter, units: UnitFormatter): String {
    val warmest = periods.maxBy { it.temperatureF }
    val coolest = periods.minBy { it.temperatureF }
    val wettest = periods.maxBy { it.probabilityOfPrecipitation ?: 0 }
    val rain = wettest.probabilityOfPrecipitation?.takeIf { it > 0 }
        ?.let { " Highest chance of precipitation $it percent around ${times.dayAndTime(wettest.startTime)}." }
        .orEmpty()
    return "Hourly temperature chart. High of ${units.temperature(warmest.temperatureF)} around " +
        "${times.dayAndTime(warmest.startTime)}, low of ${units.temperature(coolest.temperatureF)} around " +
        "${times.dayAndTime(coolest.startTime)}.$rain Use Show list for every hour."
}
