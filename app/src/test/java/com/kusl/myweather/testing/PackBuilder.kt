package com.kusl.myweather.testing

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.zip.DeflaterOutputStream

class PackBuilder(private val title: String = "Test map") {
    private val tiles = sortedMapOf<Int, ByteArray>()

    class Tile {
        val numbers = mutableListOf<Int>()
        private var x = 0
        private var y = 0

        fun lines(vararg lines: List<Pair<Int, Int>>) {
            numbers += lines.size
            lines.forEach { line ->
                numbers += line.size
                line.forEach { (toX, toY) -> move(toX, toY) }
            }
        }

        fun labels(vararg labels: Triple<Int, Pair<Int, Int>, String>) {
            numbers += labels.size
            labels.forEach { (kind, at, text) ->
                numbers += listOf(kind, 7)
                move(at.first, at.second)
                numbers += text.codePointCount(0, text.length)
                numbers += text.codePoints().toArray().toList()
            }
        }

        private fun move(toX: Int, toY: Int) {
            numbers += listOf(zigzag(toX - x), zigzag(toY - y))
            x = toX
            y = toY
        }

        private fun zigzag(value: Int) = (value shl 1) xor (value shr 31)
    }

    fun tile(key: Int, fill: Tile.() -> Unit) = apply { tiles[key] = pack(Tile().apply(fill).numbers) }

    fun build(): ByteArray {
        val index = mutableListOf(TILES_PER_DEGREE, UNITS_PER_DEGREE, title.length)
        index += title.map(Char::code)
        index += tiles.size
        var previous = 0
        tiles.forEach { (key, bytes) ->
            index += listOf(key - previous, bytes.size)
            previous = key
        }
        val packedIndex = pack(index)
        val output = ByteArrayOutputStream()
        DataOutputStream(output).use { data ->
            data.write("MWMAP1".toByteArray())
            data.writeInt(packedIndex.size)
            data.write(packedIndex)
            tiles.values.forEach(data::write)
        }
        return output.toByteArray()
    }

    companion object {
        const val TILES_PER_DEGREE = 4
        const val UNITS_PER_DEGREE = 20_000

        fun keyOf(latitude: Double, longitude: Double): Int {
            val row = ((latitude + 90) * TILES_PER_DEGREE).toInt()
            val column = ((longitude + 180) * TILES_PER_DEGREE).toInt()
            return row * 360 * TILES_PER_DEGREE + column
        }

        private fun pack(numbers: List<Int>): ByteArray {
            val output = ByteArrayOutputStream()
            DeflaterOutputStream(output).use { stream ->
                numbers.forEach { number ->
                    var left = number
                    while (left ushr 7 != 0) {
                        stream.write(left and 0x7F or 0x80)
                        left = left ushr 7
                    }
                    stream.write(left)
                }
            }
            return output.toByteArray()
        }
    }
}
