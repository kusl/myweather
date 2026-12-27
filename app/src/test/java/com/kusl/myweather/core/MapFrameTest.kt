package com.kusl.myweather.core

import com.kusl.myweather.testing.Samples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MapFrameTest {

    private val cells = (listOf(Samples.grid) + GridMath.surrounding(Samples.grid)).map(Samples::cell)
    private val frame = MapFrame.around(cells)!!

    @Test
    fun `every corner is on the map with north at the top`() {
        assertTrue(cells.flatMap { it.corners }.all { it in frame })
        assertEquals(0.5f, frame.x(Samples.norfolk.longitude), 0.001f)
        assertEquals(0.5f, frame.y(Samples.norfolk.latitude), 0.001f)
        assertTrue(frame.y(36.86) < frame.y(36.84))
        assertTrue(frame.x(-76.27) > frame.x(-76.29))
        assertEquals(0f, frame.offCenter(Samples.norfolk), 0.001f)
    }

    @Test
    fun `meters keep their proportions`() {
        assertEquals(1f, frame.aspectRatio, 0.01f)
        val east = GeoPoint(36.85, -76.27)
        val moved = frame.x(east.longitude) - frame.x(Samples.norfolk.longitude)
        assertEquals(moved, frame.widthOf(Samples.norfolk.distanceMetersTo(east)), 0.0005f)
    }

    @Test
    fun `the bounds cover exactly what is drawn`() {
        val bounds = frame.bounds
        assertEquals(0f, frame.x(bounds.west), 0.001f)
        assertEquals(1f, frame.x(bounds.east), 0.001f)
        assertEquals(0f, frame.y(bounds.north), 0.001f)
        assertEquals(1f, frame.y(bounds.south), 0.001f)
    }

    @Test
    fun `nothing to draw means no frame`() {
        assertNull(MapFrame.around(emptyList()))
    }

    @Test
    fun `labels never cover each other or run off the map`() {
        val board = LabelBoard(100f, 100f)
        board.reserve(LabelBox(40f, 40f, 60f, 60f))
        assertFalse(board.claim(LabelBox(55f, 55f, 80f, 65f)))
        assertTrue(board.claim(LabelBox(60f, 40f, 80f, 60f)))
        assertFalse(board.claim(LabelBox(70f, 50f, 90f, 70f)))
        assertFalse(board.claim(LabelBox(-1f, 0f, 20f, 10f)))
        assertFalse(board.claim(LabelBox(90f, 0f, 101f, 10f)))
    }
}
