package com.kusl.myweather.domain

import com.kusl.myweather.core.Cardinal
import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.core.GridMath
import com.kusl.myweather.domain.model.locate
import com.kusl.myweather.testing.Samples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TilePositionTest {

    private val tiles = (listOf(Samples.grid) + GridMath.surrounding(Samples.grid)).map { Samples.tile(it) }
    private val nearEast = GeoPoint(36.8500, -76.2674)
    private val nearCorner = GeoPoint(36.8609, -76.2662)

    @Test
    fun `a point near an edge knows the square on the other side`() {
        val position = tiles.locate(nearEast)!!
        assertEquals(Samples.grid, position.tile.grid)
        assertEquals(Cardinal.East, position.side)
        assertEquals(Samples.grid.copy(gridX = 84), position.across?.grid)
        assertEquals(129.0, position.edgeMeters, 3.0)
        assertEquals(1, position.squaresInReach)
    }

    @Test
    fun `accuracy decides how many squares you could be in`() {
        assertEquals(1, tiles.locate(nearEast, 100f)!!.squaresInReach)
        assertEquals(2, tiles.locate(nearEast, 150f)!!.squaresInReach)
        assertEquals(4, tiles.locate(nearCorner, 150f)!!.squaresInReach)
        assertEquals(9, tiles.locate(Samples.norfolk, 2_000f)!!.squaresInReach)
    }

    @Test
    fun `the square you are in need not be the one in the middle`() {
        assertEquals(Samples.grid.copy(gridY = 62), tiles.locate(GeoPoint(36.87, -76.28))!!.tile.grid)
    }

    @Test
    fun `the last square on the map has nothing across its outer edge`() {
        assertNull(tiles.locate(GeoPoint(36.85, -76.2385))!!.across)
    }

    @Test
    fun `off the map or without outlines there is no answer`() {
        assertNull(tiles.locate(GeoPoint(40.0, -75.0)))
        val plain = tiles.map { it.copy(forecast = it.forecast?.copy(cell = null)) }
        assertNull(plain.locate(Samples.norfolk))
    }
}
