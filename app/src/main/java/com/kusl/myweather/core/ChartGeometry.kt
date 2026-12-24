package com.kusl.myweather.core

import kotlin.math.roundToInt

class ChartGeometry(
    private val values: List<Double>,
    private val left: Float,
    private val right: Float,
    private val top: Float,
    private val bottom: Float,
) {
    private val low = values.minOrNull() ?: 0.0
    private val high = values.maxOrNull() ?: 0.0
    private val span = (high - low).coerceAtLeast(MIN_SPAN)
    private val floor = (low + high) / 2 - span / 2
    private val step = if (values.size > 1) (right - left) / (values.size - 1) else 0f

    fun xAt(index: Int): Float = if (values.size > 1) left + step * index else (left + right) / 2

    fun yAt(index: Int): Float = bottom - ((values[index] - floor) / span).toFloat() * (bottom - top)

    fun slopeAt(index: Int): Float {
        if (values.size < 2) return 0f
        val before = if (index > 0) yAt(index) - yAt(index - 1) else null
        val after = if (index < values.size - 1) yAt(index + 1) - yAt(index) else null
        if (before == null || after == null) return before ?: after ?: 0f
        return if (before * after <= 0f) 0f else 2 * before * after / (before + after)
    }

    fun indexAt(x: Float): Int {
        if (values.size < 2 || step <= 0f) return 0
        return ((x - left) / step).roundToInt().coerceIn(0, values.size - 1)
    }

    private companion object {
        const val MIN_SPAN = 6.0
    }
}
