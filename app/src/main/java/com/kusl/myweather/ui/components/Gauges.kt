package com.kusl.myweather.ui.components

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val ARC_START = 150f
private const val ARC_SWEEP = 240f

private fun direction(degrees: Float): Offset {
    val radians = (degrees - 90f) * PI.toFloat() / 180f
    return Offset(cos(radians), sin(radians))
}

internal fun DrawScope.drawCompass(bearing: Float?, ink: Color, accent: Color) {
    val radius = size.minDimension / 2 * 0.94f
    drawCircle(ink.copy(alpha = 0.08f), radius, center)
    repeat(36) { tick ->
        val major = tick % 9 == 0
        val heading = direction(tick * 10f)
        val outer = center + heading * radius
        val inner = center + heading * (radius * if (major) 0.80f else 0.90f)
        drawLine(
            color = if (tick == 0) accent else ink.copy(alpha = if (major) 0.85f else 0.30f),
            start = inner,
            end = outer,
            strokeWidth = radius * if (major) 0.055f else 0.028f,
            cap = StrokeCap.Round,
        )
    }
    if (bearing == null) {
        drawCircle(ink.copy(alpha = 0.7f), radius * 0.10f, center)
        return
    }
    val heading = direction(bearing)
    val side = Offset(-heading.y, heading.x)
    val tip = center + heading * (radius * 0.68f)
    val neck = center + heading * (radius * 0.28f)
    drawLine(
        color = accent,
        start = center - heading * (radius * 0.58f),
        end = neck,
        strokeWidth = radius * 0.09f,
        cap = StrokeCap.Round,
    )
    val head = Path().apply {
        val leftCorner = neck + side * (radius * 0.22f)
        val rightCorner = neck - side * (radius * 0.22f)
        moveTo(tip.x, tip.y)
        lineTo(leftCorner.x, leftCorner.y)
        lineTo(rightCorner.x, rightCorner.y)
        close()
    }
    drawPath(head, accent)
}

internal fun DrawScope.drawArcMeter(fraction: Float, track: Color, colors: List<Color>, needle: Color? = null) {
    val thickness = size.minDimension * 0.10f
    val radius = size.minDimension / 2 - thickness / 2
    val topLeft = Offset(center.x - radius, center.y - radius)
    val bounds = Size(radius * 2, radius * 2)
    val stroke = Stroke(width = thickness, cap = StrokeCap.Round)
    val filled = fraction.coerceIn(0f, 1f)
    drawArc(track, ARC_START, ARC_SWEEP, false, topLeft, bounds, style = stroke)
    val brush = Brush.horizontalGradient(colors, startX = topLeft.x, endX = topLeft.x + bounds.width)
    if (needle == null) {
        drawArc(brush, ARC_START, ARC_SWEEP * filled.coerceAtLeast(0.01f), false, topLeft, bounds, style = stroke)
    } else {
        drawArc(brush, ARC_START, ARC_SWEEP, false, topLeft, bounds, alpha = 0.55f, style = stroke)
        val heading = direction(ARC_START + 90f + ARC_SWEEP * filled)
        drawLine(
            color = needle,
            start = center + heading * (radius * 0.42f),
            end = center + heading * (radius + thickness * 0.45f),
            strokeWidth = thickness * 0.42f,
            cap = StrokeCap.Round,
        )
    }
}

internal fun DrawScope.drawRangeBar(fraction: Float, track: Color, colors: List<Color>) {
    val corner = CornerRadius(size.height / 2, size.height / 2)
    val filled = fraction.coerceIn(0f, 1f)
    drawRoundRect(track, size = size, cornerRadius = corner)
    drawRoundRect(
        brush = Brush.horizontalGradient(colors, startX = 0f, endX = size.width),
        size = Size((size.width * filled).coerceAtLeast(size.height), size.height),
        cornerRadius = corner,
    )
}
