package com.kusl.myweather.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoPolygonTest {

    private fun cell(vararg corners: Pair<Double, Double>) =
        GeoPolygon.cellOrNull(corners.map { (longitude, latitude) -> GeoPoint(latitude, longitude) })!!

    private val boston = cell(-71.1852 to 41.9459, -71.1801 to 41.9674, -71.209 to 41.9712, -71.2141 to 41.9497)
    private val seattle = cell(
        -123.1371773 to 47.2251378,
        -123.1308023 to 47.2045714,
        -123.100561 to 47.2088941,
        -123.1069296 to 47.2294608,
    )
    private val alaska = cell(-157.0405 to 69.509, -157.0503 to 69.5365, -157.1291 to 69.5331, -157.1193 to 69.5055)
    private val aleutians = cell(179.99 to 51.9, 179.99 to 51.922, -179.975 to 51.922, -179.975 to 51.9)

    @Test
    fun `recorded NWS points fall inside the squares NWS gave them`() {
        assertTrue(GeoPoint(41.967, -71.189) in boston)
        assertTrue(GeoPoint(47.212, -123.106) in seattle)
        assertFalse(GeoPoint(41.967, -71.215) in boston)
        assertFalse(GeoPoint(47.212, -123.090) in seattle)
    }

    @Test
    fun `squares are not the same size everywhere`() {
        assertEquals(2_427.0, boston.sideMeters, 5.0)
        assertEquals(2_335.0, seattle.sideMeters, 5.0)
        assertEquals(3_088.0, alaska.sideMeters, 10.0)
    }

    @Test
    fun `each side is found whichever corner the outline starts at`() {
        val corners = boston.corners
        corners.indices.forEach { start ->
            listOf(corners.drop(start) + corners.take(start), (corners.drop(start) + corners.take(start)).reversed())
                .map(::GeoPolygon)
                .forEach { polygon ->
                    val sides = listOf(
                        GeoPoint(41.9690, -71.1945), GeoPoint(41.9560, -71.1835),
                        GeoPoint(41.9482, -71.1995), GeoPoint(41.9600, -71.2110),
                    ).map { Compass.nearest(polygon.nearestEdge(it).bearingDegrees) }
                    assertEquals(Cardinal.entries, sides)
                }
        }
    }

    @Test
    fun `the distance to an edge is measured in meters on the ground`() {
        val square = cell(-76.0 to 37.0, -76.0 to 37.0225, -76.0281 to 37.0225, -76.0281 to 37.0)
        val point = GeoPoint(37.0112, -76.0015)
        val edge = square.nearestEdge(point)
        assertEquals(point.distanceMetersTo(GeoPoint(37.0112, -76.0)), edge.distanceMeters, 1.0)
        assertEquals(90.0, edge.bearingDegrees, 0.5)
        assertFalse(edge.beyond in square)
        assertEquals(edge.distanceMeters + 100, point.distanceMetersTo(edge.beyond), 1.0)
    }

    @Test
    fun `a point on the very edge still knows which way is out`() {
        val square = cell(-76.0 to 37.0, -76.0 to 37.0225, -76.0281 to 37.0225, -76.0281 to 37.0)
        val edge = square.nearestEdge(GeoPoint(37.01, -76.0))
        assertEquals(0.0, edge.distanceMeters, 0.01)
        assertEquals(Cardinal.East, Compass.nearest(edge.bearingDegrees))
        assertFalse(edge.beyond in square)
    }

    @Test
    fun `distance to a square is zero inside it`() {
        assertEquals(0.0, boston.distanceMetersTo(GeoPoint(41.96, -71.197)), 0.0)
        assertTrue(boston.distanceMetersTo(GeoPoint(41.96, -71.15)) > 2_000)
    }

    @Test
    fun `squares across the date line work`() {
        assertTrue(GeoPoint(51.911, 179.999) in aleutians)
        assertTrue(GeoPoint(51.911, -179.99) in aleutians)
        assertFalse(GeoPoint(51.911, 179.98) in aleutians)
        assertFalse(GeoPoint(51.911, 0.0) in aleutians)
        assertEquals(-179.9925, aleutians.center.longitude, 0.0001)
        assertTrue(aleutians.center in aleutians)
    }

    @Test
    fun `shapes that can't be squares are refused`() {
        val corners = boston.corners
        assertNotNull(GeoPolygon.cellOrNull(corners + corners.first()))
        assertNull(GeoPolygon.cellOrNull(emptyList()))
        assertNull(GeoPolygon.cellOrNull(corners.take(2)))
        assertNull(GeoPolygon.cellOrNull(corners + corners[1]))
        assertNull(GeoPolygon.cellOrNull(listOf(0.0, 0.0, 2.0, 2.0).zip(listOf(0.0, 2.0, 0.0, 2.0), ::GeoPoint)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a polygon needs three corners`() {
        GeoPolygon(boston.corners.take(2))
    }
}
