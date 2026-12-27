package com.kusl.myweather.core

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

data class NearestEdge(val distanceMeters: Double, val bearingDegrees: Double, val beyond: GeoPoint)

@Serializable
data class GeoPolygon(val corners: List<GeoPoint>) {

    init {
        require(corners.size >= MIN_CORNERS) { "A polygon needs at least $MIN_CORNERS corners (had ${corners.size})." }
    }

    val center: GeoPoint
        get() {
            val plane = LocalPlane(corners.first())
            return plane.locate(middleOf(corners.map(plane::project)))
        }

    val sideMeters: Double
        get() = edgesOf(outlineAround(corners.first())).map { (from, to) -> lengthOf(from, to) }.average()

    operator fun contains(point: GeoPoint): Boolean {
        var isInside = false
        edgesOf(outlineAround(point)).forEach { (from, to) ->
            val crosses = from.north > 0 != to.north > 0
            if (crosses && from.east - from.north * (to.east - from.east) / (to.north - from.north) > 0) {
                isInside = !isInside
            }
        }
        return isInside
    }

    fun nearestEdge(point: GeoPoint): NearestEdge {
        val outline = outlineAround(point)
        val middle = middleOf(outline)
        val (from, to) = edgesOf(outline).minBy { (from, to) -> lengthOf(ORIGIN, footOn(from, to)) }
        val foot = footOn(from, to)
        val length = lengthOf(from, to)
        var east = (to.north - from.north) / length
        var north = (from.east - to.east) / length
        if (east * (from.east - middle.east) + north * (from.north - middle.north) < 0) {
            east = -east
            north = -north
        }
        return NearestEdge(
            distanceMeters = lengthOf(ORIGIN, foot),
            bearingDegrees = (Math.toDegrees(atan2(east, north)) + 360) % 360,
            beyond = LocalPlane(point).locate(PlanePoint(foot.east + east * STEP_METERS, foot.north + north * STEP_METERS)),
        )
    }

    fun distanceMetersTo(point: GeoPoint): Double = if (point in this) 0.0 else nearestEdge(point).distanceMeters

    private fun outlineAround(point: GeoPoint): List<PlanePoint> {
        val plane = LocalPlane(corners.first())
        val middle = plane.project(point)
        return corners.map(plane::project).map { PlanePoint(it.east - middle.east, it.north - middle.north) }
    }

    companion object {
        private const val MIN_CORNERS = 3
        private const val MAX_CELL_CORNERS = 12
        private const val STEP_METERS = 100.0
        private val ORIGIN = PlanePoint(0.0, 0.0)
        private val CELL_SIDES = 1_000.0..6_000.0

        fun cellOrNull(ring: List<GeoPoint>): GeoPolygon? {
            val corners = if (ring.size > 1 && ring.first() == ring.last()) ring.dropLast(1) else ring
            if (corners.size !in MIN_CORNERS..MAX_CELL_CORNERS || corners.toSet().size != corners.size) return null
            val polygon = GeoPolygon(corners)
            val outline = polygon.outlineAround(corners.first())
            val doubledArea = abs(edgesOf(outline).sumOf { (from, to) -> from.east * to.north - to.east * from.north })
            val side = polygon.sideMeters
            return polygon.takeIf { side in CELL_SIDES && doubledArea > side * side }
        }

        private fun edgesOf(outline: List<PlanePoint>): List<Pair<PlanePoint, PlanePoint>> =
            outline.zipWithNext() + (outline.last() to outline.first())

        private fun middleOf(points: List<PlanePoint>) =
            PlanePoint(points.map { it.east }.average(), points.map { it.north }.average())

        private fun lengthOf(from: PlanePoint, to: PlanePoint) = hypot(to.east - from.east, to.north - from.north)

        private fun footOn(from: PlanePoint, to: PlanePoint): PlanePoint {
            val east = to.east - from.east
            val north = to.north - from.north
            val along = (-(from.east * east + from.north * north) / (east * east + north * north)).coerceIn(0.0, 1.0)
            return PlanePoint(from.east + along * east, from.north + along * north)
        }
    }
}
