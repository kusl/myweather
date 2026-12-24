package com.kusl.myweather.core

import java.security.SecureRandom
import java.util.Random
import java.util.UUID

data class Uuid7(private val high: Long, private val low: Long) : Comparable<Uuid7> {

    init {
        require(isVersion7(high, low)) { "Not an RFC 9562 version 7 UUID." }
    }

    val epochMs: Long get() = high ushr 16

    override fun compareTo(other: Uuid7): Int {
        val byHigh = java.lang.Long.compareUnsigned(high, other.high)
        return if (byHigh != 0) byHigh else java.lang.Long.compareUnsigned(low, other.low)
    }

    override fun toString(): String = UUID(high, low).toString()

    companion object {
        private val CANONICAL = Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")

        fun parse(text: String): Uuid7? {
            if (!CANONICAL.matches(text)) return null
            val uuid = UUID.fromString(text)
            val high = uuid.mostSignificantBits
            val low = uuid.leastSignificantBits
            return if (isVersion7(high, low)) Uuid7(high, low) else null
        }

        private fun isVersion7(high: Long, low: Long): Boolean =
            (high ushr 12) and 0xF == 7L && low ushr 62 == 2L
    }
}

class Uuid7Generator(
    private val clock: TimeSource = SystemTimeSource,
    private val random: Random = SecureRandom(),
) {
    private var lastMs = -1L
    private var counter = 0

    @Synchronized
    fun next(): Uuid7 {
        val now = clock.nowMs().coerceIn(0L, MAX_TIMESTAMP)
        if (now > lastMs) {
            lastMs = now
            counter = seedCounter()
        } else if (counter < MAX_COUNTER) {
            counter++
        } else {
            lastMs++
            counter = seedCounter()
        }
        val high = (lastMs shl 16) or VERSION_BITS or counter.toLong()
        val low = VARIANT_BITS or (random.nextLong() ushr 2)
        return Uuid7(high, low)
    }

    private fun seedCounter(): Int = random.nextInt(SEED_BOUND)

    private companion object {
        const val MAX_TIMESTAMP = (1L shl 48) - 1
        const val MAX_COUNTER = 0xFFF
        const val SEED_BOUND = 0x800
        const val VERSION_BITS = 0x7000L
        const val VARIANT_BITS = Long.MIN_VALUE
    }
}
