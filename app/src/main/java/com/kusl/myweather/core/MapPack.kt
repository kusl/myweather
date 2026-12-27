package com.kusl.myweather.core

import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.InflaterInputStream
import kotlin.math.floor

class MapLine(val latitudes: DoubleArray, val longitudes: DoubleArray) {
    val size: Int get() = latitudes.size
}

enum class MapLabelKind { Place, Interstate, UsRoute, StateRoute }

data class MapLabel(val kind: MapLabelKind, val weight: Int, val point: GeoPoint, val text: String)

class MapTile(
    val water: List<MapLine>,
    val primaryRoads: List<MapLine>,
    val secondaryRoads: List<MapLine>,
    val labels: List<MapLabel>,
)

class MapIndex internal constructor(
    val title: String,
    internal val tilesPerDegree: Int,
    internal val unitsPerDegree: Int,
    private val keys: IntArray,
    private val offsets: IntArray,
) {
    private val columns = 360 * tilesPerDegree

    val size: Int get() = keys.size

    fun keysIn(bounds: GeoBounds): List<Int> {
        val east = if (bounds.east < bounds.west) bounds.east + 360 else bounds.east
        val rows = stepsBetween(bounds.south + 90, bounds.north + 90)
        val spans = stepsBetween(bounds.west + 180, east + 180)
        return rows.flatMap { row -> spans.map { column -> row * columns + column.mod(columns) } }
            .filter { keys.binarySearch(it) >= 0 }
            .sorted()
    }

    fun allKeys(): List<Int> = keys.toList()

    internal fun extentOf(key: Int): IntRange {
        val position = keys.binarySearch(key)
        return offsets[position] until offsets[position + 1]
    }

    internal fun southOf(key: Int): Double = (key / columns).toDouble() / tilesPerDegree - 90

    internal fun westOf(key: Int): Double = (key % columns).toDouble() / tilesPerDegree - 180

    private fun stepsBetween(from: Double, to: Double): IntRange =
        floor(from * tilesPerDegree).toInt()..floor(to * tilesPerDegree).toInt()
}

object MapPack {
    private const val MAGIC = "MWMAP1"

    fun readIndex(input: InputStream): MapIndex {
        val data = DataInputStream(input)
        val magic = ByteArray(MAGIC.length).also(data::readFully)
        if (magic.toString(Charsets.US_ASCII) != MAGIC) throw IOException("Not a map pack.")
        val length = data.readInt()
        val numbers = PackedNumbers(ByteArray(length).also(data::readFully))
        val tilesPerDegree = numbers.next()
        val unitsPerDegree = numbers.next()
        val title = numbers.text()
        val count = numbers.next()
        val keys = IntArray(count)
        val offsets = IntArray(count + 1)
        offsets[0] = MAGIC.length + Int.SIZE_BYTES + length
        for (position in 0 until count) {
            keys[position] = numbers.next() + if (position == 0) 0 else keys[position - 1]
            offsets[position + 1] = offsets[position] + numbers.next()
        }
        return MapIndex(title, tilesPerDegree, unitsPerDegree, keys, offsets)
    }

    fun readTiles(input: InputStream, index: MapIndex, keys: List<Int>): Map<Int, MapTile> {
        val data = DataInputStream(input)
        var position = 0
        return keys.sorted().associateWith { key ->
            val extent = index.extentOf(key)
            skip(data, extent.first - position)
            val packed = ByteArray(extent.last - extent.first + 1).also(data::readFully)
            position = extent.last + 1
            TileReader(PackedNumbers(packed), index, key).read()
        }
    }

    private fun skip(input: InputStream, count: Int) {
        var left = count.toLong()
        while (left > 0) {
            val skipped = input.skip(left)
            if (skipped > 0) {
                left -= skipped
            } else {
                if (input.read() < 0) throw IOException("The map pack is cut short.")
                left--
            }
        }
    }

    private class TileReader(private val numbers: PackedNumbers, private val index: MapIndex, key: Int) {
        private val south = index.southOf(key)
        private val west = index.westOf(key)
        private var x = 0
        private var y = 0

        fun read() = MapTile(water = lines(), primaryRoads = lines(), secondaryRoads = lines(), labels = labels())

        private fun lines(): List<MapLine> = List(numbers.next()) {
            val size = numbers.next()
            val line = MapLine(DoubleArray(size), DoubleArray(size))
            for (position in 0 until size) {
                advance()
                line.latitudes[position] = latitude()
                line.longitudes[position] = longitude()
            }
            line
        }

        private fun labels(): List<MapLabel> = List(numbers.next()) {
            val kind = MapLabelKind.entries[numbers.next()]
            val weight = numbers.next()
            advance()
            MapLabel(kind, weight, GeoPoint(latitude(), longitude().coerceIn(-180.0, 180.0)), numbers.text())
        }

        private fun advance() {
            x += numbers.signed()
            y += numbers.signed()
        }

        private fun latitude() = south + y.toDouble() / index.unitsPerDegree

        private fun longitude() = west + x.toDouble() / index.unitsPerDegree
    }
}

private class PackedNumbers(packed: ByteArray) {
    private val bytes = InflaterInputStream(ByteArrayInputStream(packed)).use { it.readBytes() }
    private var position = 0

    fun next(): Int {
        var value = 0
        var shift = 0
        while (true) {
            val byte = bytes[position++].toInt()
            value = value or ((byte and 0x7F) shl shift)
            if (byte >= 0) return value
            shift += 7
        }
    }

    fun signed(): Int = next().let { (it ushr 1) xor -(it and 1) }

    fun text(): String = buildString { repeat(next()) { appendCodePoint(next()) } }
}
