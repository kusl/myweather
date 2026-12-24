package com.kusl.myweather.ui.feedback

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

class ToneSynthesizerTest {

    private val specs = FeedbackCue.entries.mapNotNull { cue -> ToneSynthesizer.specFor(cue)?.let { cue to it } }

    private fun samples(wav: ByteArray): List<Int> {
        val data = ByteBuffer.wrap(wav, ToneSynthesizer.HEADER_BYTES, wav.size - ToneSynthesizer.HEADER_BYTES)
            .slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return List(data.remaining()) { data.get(it).toInt() }
    }

    @Test
    fun `switches stay silent and every other cue has a tone`() {
        assertNull(ToneSynthesizer.specFor(FeedbackCue.Toggle))
        assertEquals(FeedbackCue.entries.toSet() - FeedbackCue.Toggle, specs.map { it.first }.toSet())
    }

    @Test
    fun `writes a valid 16-bit mono wave header`() {
        specs.forEach { (cue, spec) ->
            val wav = ToneSynthesizer.render(spec)
            val header = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(cue.name, "RIFF", String(wav, 0, 4, Charsets.US_ASCII))
            assertEquals(wav.size - 8, header.getInt(4))
            assertEquals("WAVEfmt ", String(wav, 8, 8, Charsets.US_ASCII))
            assertEquals(16, header.getInt(16))
            assertEquals(1, header.getShort(20).toInt())
            assertEquals(1, header.getShort(22).toInt())
            assertEquals(ToneSynthesizer.SAMPLE_RATE, header.getInt(24))
            assertEquals(ToneSynthesizer.SAMPLE_RATE * 2, header.getInt(28))
            assertEquals(2, header.getShort(32).toInt())
            assertEquals(16, header.getShort(34).toInt())
            assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))
            assertEquals(wav.size - ToneSynthesizer.HEADER_BYTES, header.getInt(40))
            assertEquals(ToneSynthesizer.SAMPLE_RATE * spec.durationMs / 1000 * 2, header.getInt(40))
        }
    }

    @Test
    fun `is audible, never clips, and starts and ends at silence`() {
        specs.forEach { (cue, spec) ->
            val samples = samples(ToneSynthesizer.render(spec))
            val peak = samples.maxOf(::abs)
            assertTrue("${cue.name} peaks at $peak", peak in 2_000..(spec.peak * Short.MAX_VALUE + 1).toInt())
            assertEquals(cue.name, 0, samples.first())
            assertEquals(cue.name, 0, samples.last())
        }
    }

    @Test
    fun `the last four milliseconds fade out`() {
        val loud = ToneSpec(50, 0.5, listOf(ToneNote(0, 440.0, 1.0, 0.0)))
        val samples = samples(ToneSynthesizer.render(loud))
        val fade = ToneSynthesizer.SAMPLE_RATE * 4 / 1000
        samples.takeLast(fade).forEachIndexed { index, sample ->
            val ceiling = 0.5 * Short.MAX_VALUE * (fade - 1 - index) / fade
            assertTrue(abs(sample) <= ceiling + 1)
        }
    }

    @Test
    fun `rendering is deterministic`() {
        specs.forEach { (_, spec) ->
            assertArrayEquals(ToneSynthesizer.render(spec), ToneSynthesizer.render(spec))
        }
    }
}
