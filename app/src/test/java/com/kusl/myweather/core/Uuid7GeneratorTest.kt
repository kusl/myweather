package com.kusl.myweather.core

import com.kusl.myweather.testing.MutableTimeSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import java.util.UUID

class Uuid7GeneratorTest {

    private val clock = MutableTimeSource(1_781_889_300_123L)
    private val generator = Uuid7Generator(clock, Random(7))

    @Test
    fun `matches the RFC 9562 version 7 layout`() {
        val id = generator.next()
        val standard = UUID.fromString(id.toString())
        assertEquals(7, standard.version())
        assertEquals(2, standard.variant())
        assertEquals(clock.now, id.epochMs)
        assertEquals(clock.now, standard.mostSignificantBits ushr 16)
    }

    @Test
    fun `ids from the same millisecond keep increasing`() {
        val ids = List(2_000) { generator.next() }
        assertEquals(ids, ids.sorted())
        assertEquals(ids.map { it.toString() }, ids.map { it.toString() }.sorted())
    }

    @Test
    fun `a backward clock step never goes backwards`() {
        val before = generator.next()
        clock.advanceBy(-60_000)
        val after = generator.next()
        assertTrue(after > before)
        assertEquals(before.epochMs, after.epochMs)
    }

    @Test
    fun `counter overflow borrows the next millisecond`() {
        val ids = List(10_000) { generator.next() }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(ids, ids.sorted())
        assertTrue(ids.last().epochMs > clock.now)
        clock.advanceBy(10_000)
        assertEquals(clock.now, generator.next().epochMs)
    }

    @Test
    fun `ids stay unique across threads`() {
        val shared = Uuid7Generator(clock)
        val batches = List(4) { ArrayList<Uuid7>() }
        batches.map { batch -> Thread { repeat(1_000) { batch += shared.next() } }.apply { start() } }.forEach(Thread::join)
        assertEquals(4_000, batches.flatten().toSet().size)
    }

    @Test
    fun `parse accepts only version 7`() {
        val id = generator.next()
        assertEquals(id, Uuid7.parse(id.toString()))
        assertEquals(id, Uuid7.parse(id.toString().uppercase()))
        assertNull(Uuid7.parse(UUID.randomUUID().toString()))
        assertNull(Uuid7.parse("1-1-7001-8001-1"))
        assertNull(Uuid7.parse("nope"))
    }
}
