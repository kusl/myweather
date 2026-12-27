package com.kusl.myweather.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ComfortTest {

    @Test
    fun `dew point reads as comfort`() {
        assertEquals("Very dry", Comfort.dewPointLabel(20.0))
        assertEquals("Comfortable", Comfort.dewPointLabel(55.0))
        assertEquals("Muggy", Comfort.dewPointLabel(72.0))
        assertEquals("Oppressive", Comfort.dewPointLabel(78.0))
    }

    @Test
    fun `compass wraps around north`() {
        assertEquals("N", Compass.cardinal(0))
        assertEquals("N", Compass.cardinal(355))
        assertEquals("N", Compass.cardinal(360))
        assertEquals("SW", Compass.cardinal(225))
        assertEquals("NNW", Compass.cardinal(-22))
    }

    @Test
    fun `the nearest side ignores the tilt of the grid`() {
        assertEquals(Cardinal.North, Compass.nearest(349.0))
        assertEquals(Cardinal.North, Compass.nearest(12.0))
        assertEquals(Cardinal.East, Compass.nearest(78.0))
        assertEquals(Cardinal.South, Compass.nearest(192.0))
        assertEquals(Cardinal.West, Compass.nearest(258.0))
    }

    @Test
    fun `compass points turn back into degrees`() {
        assertEquals(225f, Compass.degrees("SW"))
        assertEquals(0f, Compass.degrees(" n "))
        assertNull(Compass.degrees("VRB"))
    }
}
