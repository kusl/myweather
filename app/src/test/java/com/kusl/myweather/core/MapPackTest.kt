package com.kusl.myweather.core

import com.kusl.myweather.testing.PackBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class MapPackTest {

    private val norfolk = PackBuilder.keyOf(36.85, -76.28)
    private val pack = PackBuilder("Census 2026")
        .tile(norfolk) {
            lines(listOf(0 to 0, 5_000 to 0, 5_000 to 5_000), listOf(100 to 100, 200 to 100, 200 to 200))
            lines(listOf(-40 to 2_000, 5_040 to 2_010))
            lines()
            labels(Triple(0, 4_400 to 2_000, "Norfolk"), Triple(1, 4_000 to 1_000, "I-264"))
        }
        .tile(norfolk + 1) {
            lines()
            lines()
            lines(listOf(1 to 2, 3 to 4))
            labels(Triple(0, 10 to 10, "Ca\u00F1on \uD83C\uDF0A"))
        }
        .build()

    private val index = MapPack.readIndex(pack.inputStream())

    private fun read(vararg keys: Int) = MapPack.readTiles(pack.inputStream(), index, keys.toList())

    @Test
    fun `shapes and names come back where they were put`() {
        assertEquals("Census 2026", index.title)
        assertEquals(2, index.size)
        val tile = read(norfolk).getValue(norfolk)
        assertEquals(listOf(3, 3), tile.water.map { it.size })
        assertEquals(36.75, tile.water[0].latitudes[0], 1e-9)
        assertEquals(-76.5, tile.water[0].longitudes[0], 1e-9)
        assertEquals(-76.25, tile.water[0].longitudes[1], 1e-9)
        assertEquals(37.0, tile.water[0].latitudes[2], 1e-9)
        assertEquals(-76.502, tile.primaryRoads.single().longitudes[0], 1e-9)
        assertTrue(tile.secondaryRoads.isEmpty())
        assertEquals(
            listOf(MapLabelKind.Place to "Norfolk", MapLabelKind.Interstate to "I-264"),
            tile.labels.map { it.kind to it.text },
        )
        assertEquals(36.85, tile.labels[0].point.latitude, 1e-9)
    }

    @Test
    fun `tiles can be read in any order from one stream`() {
        val tiles = read(norfolk + 1, norfolk)
        assertEquals(setOf(norfolk, norfolk + 1), tiles.keys)
        assertEquals("Ca\u00F1on \uD83C\uDF0A", tiles.getValue(norfolk + 1).labels.single().text)
    }

    @Test
    fun `only tiles that touch the view are chosen`() {
        assertEquals(listOf(norfolk), index.keysIn(GeoBounds(36.80, -76.40, 36.90, -76.30)))
        assertEquals(listOf(norfolk, norfolk + 1), index.keysIn(GeoBounds(36.80, -76.30, 36.90, -76.20)))
        assertTrue(index.keysIn(GeoBounds(40.0, -100.0, 40.1, -99.9)).isEmpty())
    }

    @Test
    fun `a view across the date line finds both sides`() {
        val west = PackBuilder.keyOf(52.1, 179.9)
        val east = PackBuilder.keyOf(52.1, -179.9)
        val empty: PackBuilder.Tile.() -> Unit = {
            repeat(3) { lines() }
            labels()
        }
        val wrapped = MapPack.readIndex(PackBuilder().tile(west, empty).tile(east, empty).build().inputStream())
        assertEquals(listOf(east, west), wrapped.keysIn(GeoBounds(52.05, 179.95, 52.15, -179.95)))
    }

    @Test
    fun `other files and damaged packs are refused`() {
        assertThrows(IOException::class.java) { MapPack.readIndex("PK\u0003\u0004 not a map".byteInputStream()) }
        assertThrows(IOException::class.java) {
            MapPack.readTiles(pack.dropLast(5).toByteArray().inputStream(), index, listOf(norfolk + 1))
        }
        val scrambled = pack.copyOf().also { it[it.size - 6] = (it[it.size - 6] + 1).toByte() }
        assertThrows(IOException::class.java) {
            MapPack.readTiles(scrambled.inputStream(), index, listOf(norfolk + 1))
        }
    }
}
