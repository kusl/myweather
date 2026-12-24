package com.kusl.myweather.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class GeoPointTest {

    @Test
    fun `rounds to four decimal places`() {
        val p = GeoPoint(37.087912, -76.450567).rounded()
        assertEquals(37.0879, p.latitude, 0.0)
        assertEquals(-76.4506, p.longitude, 0.0)
    }

    @Test
    fun `api string is invariant and four dp`() {
        assertEquals("37.0879,-76.4506", GeoPoint(37.0879, -76.4506).toApiString())
        assertEquals("9.5000,-1.2500", GeoPoint(9.5, -1.25).toApiString())
    }

    @Test
    fun `cache key matches rounded api string`() {
        assertEquals("37.0879,-76.4506", GeoPoint(37.08792, -76.45061).toCacheKey())
    }

    @Test
    fun `parse accepts comma and space separated`() {
        assertEquals(GeoPoint(40.0, -75.0), GeoPoint.parse("40, -75"))
        assertEquals(GeoPoint(40.0, -75.0), GeoPoint.parse("40 -75"))
        assertEquals(GeoPoint(40.5, -75.25), GeoPoint.parse("  40.5 , -75.25 "))
    }

    @Test
    fun `parse rejects nonsense and out of range`() {
        assertNull(GeoPoint.parse("hello"))
        assertNull(GeoPoint.parse("40"))
        assertNull(GeoPoint.parse("91, 0"))
        assertNull(GeoPoint.parse("0, 200"))
    }

    @Test
    fun `parse accepts what people paste from maps`() {
        val norfolk = GeoPoint(36.85, -76.28)
        assertEquals(norfolk, GeoPoint.parse("(36.85, -76.28)"))
        assertEquals(norfolk, GeoPoint.parse("36.85\u00B0 N, 76.28\u00B0 W"))
        assertEquals(norfolk, GeoPoint.parse("36.85N 76.28W"))
        assertEquals(norfolk, GeoPoint.parse("36.85, \u221276.28"))
        assertEquals(GeoPoint(-33.87, 151.21), GeoPoint.parse("33.87 S, 151.21 E"))
        assertNull(GeoPoint.parse("-36.85 N, 76.28 W"))
    }

    @Test
    fun `display text keeps dot decimals in every locale`() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertEquals("36.8500, -76.2800", GeoPoint(36.85, -76.28).toDisplayString())
            assertEquals("36.8500,-76.2800", GeoPoint(36.85, -76.28).toApiString())
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun `isValid enforces bounds`() {
        assertTrue(GeoPoint.isValid(-90.0, 180.0))
        assertTrue(GeoPoint.isValid(90.0, -180.0))
        assertFalse(GeoPoint.isValid(90.001, 0.0))
        assertFalse(GeoPoint.isValid(0.0, 180.001))
        assertFalse(GeoPoint.isValid(Double.NaN, 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `constructor rejects bad latitude`() {
        GeoPoint(120.0, 0.0)
    }

    @Test
    fun `haversine distance is roughly correct`() {
        val d = GeoPoint(40.0, -75.0).distanceMetersTo(GeoPoint(41.0, -75.0))
        assertTrue("expected ~111km but was $d", d in 110_000.0..112_500.0)
        assertEquals(0.0, GeoPoint(40.0, -75.0).distanceMetersTo(GeoPoint(40.0, -75.0)), 1e-6)
    }
}
