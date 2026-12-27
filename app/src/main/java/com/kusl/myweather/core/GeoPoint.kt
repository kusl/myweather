package com.kusl.myweather.core

import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

@Serializable
data class GeoPoint(val latitude: Double, val longitude: Double) {

    init {
        require(!latitude.isNaN() && latitude in LATITUDES) {
            "Latitude must be between -90 and 90 degrees (was $latitude)."
        }
        require(!longitude.isNaN() && longitude in LONGITUDES) {
            "Longitude must be between -180 and 180 degrees (was $longitude)."
        }
    }

    fun rounded(decimals: Int = API_DECIMALS): GeoPoint {
        val factor = 10.0.pow(decimals)
        fun round(value: Double) = (value * factor).roundToLong() / factor
        return GeoPoint(round(latitude), round(longitude))
    }

    fun toApiString(): String = String.format(Locale.US, "%.4f,%.4f", latitude, longitude)

    fun toDisplayString(): String = String.format(Locale.US, "%.4f, %.4f", latitude, longitude)

    fun toCacheKey(): String = rounded().toApiString()

    fun distanceMetersTo(other: GeoPoint): Double {
        val lat1 = Math.toRadians(latitude)
        val lat2 = Math.toRadians(other.latitude)
        val sinLat = sin(Math.toRadians(other.latitude - latitude) / 2)
        val sinLon = sin(Math.toRadians(other.longitude - longitude) / 2)
        val a = sinLat * sinLat + cos(lat1) * cos(lat2) * sinLon * sinLon
        return EARTH_RADIUS_METERS * 2 * atan2(sqrt(a), sqrt(1 - a))
    }

    override fun toString(): String = toApiString()

    companion object {
        private const val API_DECIMALS = 4
        private const val EARTH_RADIUS_METERS = 6_371_000.0
        private val LATITUDES = -90.0..90.0
        private val LONGITUDES = -180.0..180.0
        private val PAIR = Regex(
            """^\s*\(?\s*([+-]?\d*\.?\d+)\s*°?\s*([NSns])?[\s,;]+([+-]?\d*\.?\d+)\s*°?\s*([EWew])?\s*\)?\s*$""",
        )

        fun isValid(latitude: Double, longitude: Double): Boolean =
            !latitude.isNaN() && latitude in LATITUDES && !longitude.isNaN() && longitude in LONGITUDES

        fun parse(text: String): GeoPoint? {
            val match = PAIR.matchEntire(text.replace('\u2212', '-')) ?: return null
            val (latText, latHemisphere, lonText, lonHemisphere) = match.destructured
            val lat = signed(latText, latHemisphere, "S") ?: return null
            val lon = signed(lonText, lonHemisphere, "W") ?: return null
            return if (isValid(lat, lon)) GeoPoint(lat, lon) else null
        }

        private fun signed(number: String, hemisphere: String, negative: String): Double? {
            val value = number.toDoubleOrNull() ?: return null
            if (hemisphere.isEmpty()) return value
            if (value < 0) return null
            return if (hemisphere.equals(negative, ignoreCase = true)) -value else value
        }
    }
}
