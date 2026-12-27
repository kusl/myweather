package com.kusl.myweather.core

import kotlin.math.hypot

data class GeoBounds(val south: Double, val west: Double, val north: Double, val east: Double)

class MapFrame private constructor(
    private val plane: LocalPlane,
    private val west: Double,
    private val north: Double,
    private val widthMeters: Double,
    private val heightMeters: Double,
) {
    val aspectRatio: Float = (widthMeters / heightMeters).toFloat()

    val bounds: GeoBounds
        get() {
            val topLeft = plane.locate(PlanePoint(west, north))
            val bottomRight = plane.locate(PlanePoint(west + widthMeters, north - heightMeters))
            return GeoBounds(bottomRight.latitude, topLeft.longitude, topLeft.latitude, bottomRight.longitude)
        }

    fun x(longitude: Double): Float = ((plane.east(longitude) - west) / widthMeters).toFloat()

    fun y(latitude: Double): Float = ((north - plane.north(latitude)) / heightMeters).toFloat()

    fun widthOf(meters: Double): Float = (meters / widthMeters).toFloat()

    operator fun contains(point: GeoPoint): Boolean = x(point.longitude) in 0f..1f && y(point.latitude) in 0f..1f

    fun offCenter(point: GeoPoint): Float = hypot(x(point.longitude) - 0.5f, y(point.latitude) - 0.5f)

    companion object {
        private const val MARGIN = 0.02

        fun around(cells: List<GeoPolygon>): MapFrame? {
            val plane = LocalPlane(cells.firstOrNull()?.center ?: return null)
            val corners = cells.flatMap { it.corners }.map(plane::project)
            val west = corners.minOf { it.east }
            val north = corners.maxOf { it.north }
            val width = corners.maxOf { it.east } - west
            val height = north - corners.minOf { it.north }
            return MapFrame(
                plane = plane,
                west = west - width * MARGIN,
                north = north + height * MARGIN,
                widthMeters = width * (1 + 2 * MARGIN),
                heightMeters = height * (1 + 2 * MARGIN),
            )
        }
    }
}

data class LabelBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun overlaps(other: LabelBox): Boolean =
        left < other.right && other.left < right && top < other.bottom && other.top < bottom
}

class LabelBoard(private val width: Float, private val height: Float) {
    private val taken = mutableListOf<LabelBox>()

    fun reserve(box: LabelBox) {
        taken += box
    }

    fun claim(box: LabelBox): Boolean {
        val fits = box.left >= 0 && box.top >= 0 && box.right <= width && box.bottom <= height
        if (!fits || taken.any(box::overlaps)) return false
        taken += box
        return true
    }
}
