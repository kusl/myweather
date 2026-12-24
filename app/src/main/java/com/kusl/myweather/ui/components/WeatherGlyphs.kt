package com.kusl.myweather.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import com.kusl.myweather.core.Sky
import com.kusl.myweather.core.WeatherCondition
import com.kusl.myweather.ui.theme.GlyphColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

fun DrawScope.drawWeatherGlyph(sky: Sky, colors: GlyphColors, topLeft: Offset, side: Float) {
    val pen = GlyphPen(this, colors, topLeft, side / 24f)
    val day = sky.isDaytime
    when (sky.condition) {
        WeatherCondition.Clear -> if (day) pen.sun(12f, 12f, 4.6f) else pen.moon(12f, 12f, 7f)
        WeatherCondition.PartlyCloudy -> {
            if (day) pen.sun(15.5f, 8.5f, 3.4f) else pen.moon(16f, 8f, 4.8f)
            pen.cloud(10f, 15f, 1f)
        }
        WeatherCondition.Cloudy -> {
            pen.cloud(15f, 10f, 0.72f, shaded = true)
            pen.cloud(10.8f, 14f, 1.05f)
        }
        WeatherCondition.Rain -> {
            pen.cloud(12f, 10.5f, 1f)
            pen.drops(listOf(8f, 12f, 16f), 17f, 3.2f)
        }
        WeatherCondition.HeavyRain -> {
            pen.cloud(12f, 9.5f, 1.05f, shaded = true)
            pen.drops(listOf(6.8f, 10.2f, 13.6f, 17f), 15.6f, 5.4f)
        }
        WeatherCondition.Thunderstorm -> {
            pen.cloud(12f, 9.5f, 1.05f, shaded = true)
            pen.drops(listOf(7f, 17.4f), 16f, 3.4f)
            pen.bolt()
        }
        WeatherCondition.Snow -> {
            pen.cloud(12f, 10f, 1f)
            pen.flake(8f, 18f, 1.7f)
            pen.flake(12.4f, 20.2f, 1.7f)
            pen.flake(16.6f, 17.8f, 1.7f)
        }
        WeatherCondition.Sleet -> {
            pen.cloud(12f, 10f, 1f)
            pen.drops(listOf(8f, 16f), 16.6f, 3.4f)
            pen.flake(12.2f, 19.2f, 1.8f)
        }
        WeatherCondition.Fog -> {
            pen.cloud(12f, 9f, 0.95f)
            pen.band(5f, 19f, 16f)
            pen.band(7f, 17f, 18.8f)
            pen.band(9f, 20f, 21.6f)
        }
        WeatherCondition.Wind -> pen.gusts()
    }
}

private class GlyphPen(
    private val scope: DrawScope,
    private val colors: GlyphColors,
    private val origin: Offset,
    private val unit: Float,
) {
    private fun at(x: Float, y: Float) = Offset(origin.x + x * unit, origin.y + y * unit)

    fun sun(x: Float, y: Float, radius: Float) = with(scope) {
        val center = at(x, y)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(colors.sunGlow.copy(alpha = 0.55f), Color.Transparent),
                center = center,
                radius = radius * 2.4f * unit,
            ),
            radius = radius * 2.4f * unit,
            center = center,
        )
        repeat(8) { index ->
            val angle = index * PI / 4
            val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
            drawLine(
                color = colors.sun,
                start = center + direction * (radius * 1.38f * unit),
                end = center + direction * (radius * 1.82f * unit),
                strokeWidth = 1.5f * unit,
                cap = StrokeCap.Round,
            )
        }
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(colors.sunGlow, colors.sun),
                center = center - Offset(radius * 0.3f * unit, radius * 0.3f * unit),
                radius = radius * 1.3f * unit,
            ),
            radius = radius * unit,
            center = center,
        )
    }

    fun moon(x: Float, y: Float, radius: Float) = with(scope) {
        val disc = Path().apply { addOval(circleBounds(at(x, y), radius * unit)) }
        val bite = Path().apply { addOval(circleBounds(at(x + radius * 0.52f, y - radius * 0.32f), radius * 0.86f * unit)) }
        val crescent = Path.combine(PathOperation.Difference, disc, bite)
        drawPath(
            path = crescent,
            brush = Brush.linearGradient(
                colors = listOf(colors.moon, colors.moonShade),
                start = at(x - radius, y - radius),
                end = at(x + radius, y + radius),
            ),
        )
    }

    fun cloud(x: Float, y: Float, scale: Float, shaded: Boolean = false) = with(scope) {
        val path = cloudPath(at(x, y), unit * scale)
        val top = if (shaded) colors.cloudShade else colors.cloud
        drawPath(
            path = path,
            brush = Brush.verticalGradient(
                colors = listOf(top, if (shaded) colors.cloudShade else softShade()),
                startY = at(x, y - 5f * scale).y,
                endY = at(x, y + 4f * scale).y,
            ),
        )
        drawPath(path, colors.cloudShade.copy(alpha = 0.75f), style = Stroke(width = 0.55f * unit))
    }

    private fun softShade() = lerp(colors.cloud, colors.cloudShade, 0.35f)

    fun drops(columns: List<Float>, y: Float, length: Float) = with(scope) {
        columns.forEachIndexed { index, x ->
            val offset = if (index % 2 == 0) 0f else 1.1f
            drawLine(
                color = colors.rain,
                start = at(x, y + offset),
                end = at(x - length * 0.32f, y + offset + length),
                strokeWidth = 1.5f * unit,
                cap = StrokeCap.Round,
            )
        }
    }

    fun flake(x: Float, y: Float, radius: Float) = with(scope) {
        repeat(3) { index ->
            val angle = index * PI / 3
            val arm = Offset((cos(angle) * radius * unit).toFloat(), (sin(angle) * radius * unit).toFloat())
            drawLine(colors.snow, at(x, y) - arm, at(x, y) + arm, 0.95f * unit, StrokeCap.Round)
        }
    }

    fun bolt() = with(scope) {
        val path = Path().apply {
            val points = listOf(12.9f to 12.4f, 9.4f to 17.8f, 11.8f to 17.8f, 10.8f to 22.4f, 15f to 16.2f, 12.5f to 16.2f)
            points.forEachIndexed { index, (x, y) ->
                val p = at(x, y)
                if (index == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
            }
            close()
        }
        drawPath(path, colors.bolt)
    }

    fun band(startX: Float, endX: Float, y: Float) = with(scope) {
        drawLine(colors.mist, at(startX, y), at(endX, y), 1.5f * unit, StrokeCap.Round)
    }

    fun gusts() = with(scope) {
        val stroke = Stroke(width = 1.6f * unit, cap = StrokeCap.Round)
        gust(3f, 9f, 13f, 2.6f, -1f, stroke)
        gust(5f, 13f, 17f, 2.9f, -1f, stroke)
        gust(4f, 17f, 11.5f, 2.3f, 1f, stroke)
    }

    private fun DrawScope.gust(startX: Float, y: Float, endX: Float, radius: Float, turn: Float, stroke: Stroke) {
        val start = at(startX, y)
        val bend = at(endX, y)
        val curl = radius * unit
        val path = Path().apply {
            moveTo(start.x, start.y)
            lineTo(bend.x, bend.y)
            cubicTo(
                bend.x + curl * 1.5f, bend.y,
                bend.x + curl * 1.5f, bend.y + turn * curl * 1.7f,
                bend.x + curl * 0.1f, bend.y + turn * curl * 1.5f,
            )
        }
        drawPath(path, colors.mist, style = stroke)
    }
}

internal fun circleBounds(center: Offset, radius: Float) = Rect(center - Offset(radius, radius), Size(radius * 2, radius * 2))

internal fun cloudPath(center: Offset, unit: Float): Path = Path().apply {
    fun x(value: Float) = center.x + value * unit
    fun y(value: Float) = center.y + value * unit
    moveTo(x(-5.5f), y(4f))
    cubicTo(x(-8.6f), y(4f), x(-9.4f), y(-0.4f), x(-6.2f), y(-1.1f))
    cubicTo(x(-6.1f), y(-4.6f), x(-1.6f), y(-6.4f), x(0.5f), y(-3.6f))
    cubicTo(x(2.8f), y(-5.4f), x(6.4f), y(-3.6f), x(5.9f), y(-0.7f))
    cubicTo(x(9.4f), y(-0.6f), x(9.3f), y(4f), x(6f), y(4f))
    close()
}
