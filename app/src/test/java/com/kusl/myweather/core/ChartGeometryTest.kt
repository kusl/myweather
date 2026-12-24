package com.kusl.myweather.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartGeometryTest {

    private val plot = ChartGeometry(listOf(60.0, 70.0, 80.0), left = 10f, right = 210f, top = 20f, bottom = 120f)

    @Test
    fun `points span the plot`() {
        assertEquals(10f, plot.xAt(0), 0.01f)
        assertEquals(110f, plot.xAt(1), 0.01f)
        assertEquals(210f, plot.xAt(2), 0.01f)
        assertEquals(120f, plot.yAt(0), 0.01f)
        assertEquals(20f, plot.yAt(2), 0.01f)
    }

    @Test
    fun `touches snap to the nearest hour and stay in range`() {
        assertEquals(0, plot.indexAt(-50f))
        assertEquals(0, plot.indexAt(55f))
        assertEquals(1, plot.indexAt(65f))
        assertEquals(2, plot.indexAt(900f))
    }

    @Test
    fun `the curve never overshoots a high or a low`() {
        assertEquals(0f, ChartGeometry(listOf(60.0, 80.0, 60.0), 0f, 100f, 0f, 100f).slopeAt(1), 0f)
        assertEquals(-50f, plot.slopeAt(1), 0.01f)
        assertEquals(plot.yAt(1) - plot.yAt(0), plot.slopeAt(0), 0.01f)
        assertEquals(0f, ChartGeometry(listOf(60.0), 0f, 100f, 0f, 100f).slopeAt(0), 0f)
    }

    @Test
    fun `a flat day draws a centred line`() {
        val flat = ChartGeometry(listOf(70.0, 70.0), left = 0f, right = 100f, top = 0f, bottom = 100f)
        assertEquals(50f, flat.yAt(0), 0.01f)
        assertEquals(50f, flat.yAt(1), 0.01f)
    }

    @Test
    fun `one point does not divide by zero`() {
        val single = ChartGeometry(listOf(70.0), left = 0f, right = 100f, top = 0f, bottom = 100f)
        assertEquals(50f, single.xAt(0), 0.01f)
        assertEquals(0, single.indexAt(80f))
        assertTrue(single.yAt(0).isFinite())
    }
}
