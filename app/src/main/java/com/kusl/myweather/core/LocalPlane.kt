package com.kusl.myweather.core

import kotlin.math.PI
import kotlin.math.cos

data class PlanePoint(val east: Double, val north: Double)

class LocalPlane(private val origin: GeoPoint) {
    private val metersPerLongitude = (METERS_PER_DEGREE * cos(Math.toRadians(origin.latitude))).coerceAtLeast(1.0)

    fun east(longitude: Double): Double = shortWayAround(longitude - origin.longitude) * metersPerLongitude

    fun north(latitude: Double): Double = (latitude - origin.latitude) * METERS_PER_DEGREE

    fun project(point: GeoPoint): PlanePoint = PlanePoint(east(point.longitude), north(point.latitude))

    fun locate(point: PlanePoint): GeoPoint = GeoPoint(
        latitude = (origin.latitude + point.north / METERS_PER_DEGREE).coerceIn(-90.0, 90.0),
        longitude = shortWayAround(origin.longitude + point.east / metersPerLongitude),
    )

    private companion object {
        const val METERS_PER_DEGREE = 6_371_000.0 * PI / 180

        fun shortWayAround(degrees: Double): Double = when {
            degrees > 180 -> degrees - 360
            degrees < -180 -> degrees + 360
            else -> degrees
        }
    }
}
