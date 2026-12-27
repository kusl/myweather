package com.kusl.myweather.data.map

import com.kusl.myweather.core.GeoBounds
import com.kusl.myweather.core.MapFrame
import com.kusl.myweather.core.MapPack
import com.kusl.myweather.testing.PackBuilder
import com.kusl.myweather.testing.Samples
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream

class BundledBasemapTest {

    private val norfolk = PackBuilder.keyOf(36.85, -76.28)
    private val nearby = GeoBounds(36.80, -76.35, 36.90, -76.30)
    private val pack = PackBuilder()
        .tile(norfolk) {
            repeat(3) { lines() }
            labels(
                Triple(3, 4_400 to 2_000, "VA 168"),
                Triple(0, 4_300 to 1_900, "Norfolk"),
                Triple(3, 4_500 to 2_100, "VA 168"),
                Triple(0, 100 to 100, "Far away"),
            )
        }
        .build()

    private var opened = 0

    private fun TestScope.basemap(open: () -> InputStream) = BundledBasemap(StandardTestDispatcher(testScheduler)) {
        opened++
        open()
    }

    @Test
    fun `tiles are read once and then remembered`() = runTest {
        val basemap = basemap { pack.inputStream() }
        val slice = basemap.around(nearby)!!
        assertEquals("Test map", slice.title)
        assertEquals(2, opened)
        assertEquals(slice.tiles, basemap.around(nearby)!!.tiles)
        assertEquals(2, opened)
    }

    @Test
    fun `places come before roads and each name shows once`() = runTest {
        val frame = MapFrame.around(listOf(Samples.cell()))!!
        val labels = basemap { pack.inputStream() }.around(frame.bounds)!!.labelsIn(frame)
        assertEquals(listOf("Norfolk", "VA 168"), labels.map { it.text })
    }

    @Test
    fun `somewhere off the map is not an error`() = runTest {
        assertNull(basemap { pack.inputStream() }.around(GeoBounds(10.0, 10.0, 10.1, 10.1)))
    }

    @Test
    fun `a build without a map says so once and carries on`() = runTest {
        val basemap = basemap { throw FileNotFoundException("basemap.mwmap") }
        assertNull(basemap.around(nearby))
        assertNull(basemap.around(nearby))
        assertEquals(1, opened)
    }

    @Test
    fun `a damaged map is left out`() = runTest {
        assertNull(basemap { "garbage, not a map".byteInputStream() }.around(nearby))
        assertNull(basemap { pack.dropLast(9).toByteArray().inputStream() }.around(nearby))
    }

    @Test
    fun `the map that ships with the app can be read from end to end`() {
        val file = File("src/main/assets/${BundledBasemap.FILE}")
        assumeTrue("No map has been built yet.", file.exists())
        val index = file.inputStream().buffered().use(MapPack::readIndex)
        assertTrue(index.title.startsWith("U.S. Census Bureau"))
        index.allKeys().chunked(500).forEach { keys ->
            val tiles = file.inputStream().buffered().use { MapPack.readTiles(it, index, keys) }
            assertEquals(keys.size, tiles.size)
            assertTrue(tiles.values.all { tile -> (tile.primaryRoads + tile.secondaryRoads).all { it.size > 1 } })
            assertTrue(tiles.values.all { tile -> tile.water.all { it.size > 2 } })
        }
    }
}
