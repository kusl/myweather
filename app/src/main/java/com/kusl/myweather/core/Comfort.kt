package com.kusl.myweather.core

import kotlin.math.roundToInt

object Comfort {
    fun dewPointLabel(dewPointF: Double): String = when {
        dewPointF < 35 -> "Very dry"
        dewPointF < 50 -> "Dry"
        dewPointF < 60 -> "Comfortable"
        dewPointF < 65 -> "A little humid"
        dewPointF < 70 -> "Humid"
        dewPointF < 75 -> "Muggy"
        else -> "Oppressive"
    }

    fun visibilityLabel(miles: Double): String = when {
        miles < 0.25 -> "Dense fog range"
        miles < 1 -> "Very poor"
        miles < 3 -> "Poor"
        miles < 6 -> "Moderate"
        miles < 9.5 -> "Good"
        else -> "Clear view"
    }
}

enum class Cardinal { North, East, South, West }

object Compass {
    private val POINTS = listOf(
        "N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE",
        "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW",
    )

    fun cardinal(degrees: Int): String {
        val normalized = ((degrees % 360) + 360) % 360
        return POINTS[(normalized / 22.5).roundToInt() % POINTS.size]
    }

    fun nearest(degrees: Double): Cardinal = Cardinal.entries[(degrees / 90).roundToInt().mod(Cardinal.entries.size)]

    fun degrees(cardinal: String): Float? {
        val index = POINTS.indexOf(cardinal.trim().uppercase())
        return if (index < 0) null else index * 22.5f
    }
}
