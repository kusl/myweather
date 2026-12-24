package com.kusl.myweather.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

object Thermal {
    private val stops = listOf(
        -10.0 to p3(0x7B5BD6),
        20.0 to p3(0x3F6FE0),
        40.0 to p3(0x2FA3E6),
        55.0 to p3(0x2FBFA5),
        68.0 to p3(0x8CC63F),
        80.0 to p3(0xF7B731),
        92.0 to p3(0xF2722B),
        108.0 to p3(0xD9303E),
    )

    fun color(fahrenheit: Double): Color {
        if (fahrenheit <= stops.first().first) return stops.first().second
        val upper = stops.indexOfFirst { it.first >= fahrenheit }
        if (upper <= 0) return stops.last().second
        val (coldAt, cold) = stops[upper - 1]
        val (warmAt, warm) = stops[upper]
        return lerp(cold, warm, ((fahrenheit - coldAt) / (warmAt - coldAt)).toFloat())
    }
}
