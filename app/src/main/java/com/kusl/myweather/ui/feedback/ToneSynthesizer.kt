package com.kusl.myweather.ui.feedback

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

data class ToneNote(
    val startMs: Int,
    val frequencyHz: Double,
    val gain: Double,
    val decayPerSecond: Double,
    val glideHz: Double = 0.0,
)

data class ToneSpec(val durationMs: Int, val peak: Double, val notes: List<ToneNote>)

object ToneSynthesizer {
    const val SAMPLE_RATE = 44_100
    const val HEADER_BYTES = 44
    private const val FADE_OUT_MS = 4
    private const val ATTACK_MS = 3
    private const val BYTES_PER_SAMPLE = 2
    private val BELL_PARTIALS = listOf(1.0 to 1.0, 2.0 to 0.42, 2.76 to 0.24, 5.4 to 0.08)

    fun specFor(cue: FeedbackCue): ToneSpec? = when (cue) {
        FeedbackCue.RefreshSuccess -> ToneSpec(
            durationMs = 520,
            peak = 0.42,
            notes = listOf(
                ToneNote(0, 740.0, 0.8, 11.0, glideHz = 420.0),
                ToneNote(95, 1_174.7, 1.0, 8.0),
            ),
        )
        FeedbackCue.ScrubTick -> ToneSpec(28, 0.12, listOf(ToneNote(0, 2_350.0, 1.0, 160.0)))
        FeedbackCue.TileTap -> ToneSpec(70, 0.18, listOf(ToneNote(0, 1_568.0, 1.0, 60.0)))
        FeedbackCue.Warning -> ToneSpec(
            durationMs = 760,
            peak = 0.46,
            notes = listOf(ToneNote(0, 587.3, 1.0, 6.0), ToneNote(210, 440.0, 1.0, 5.0)),
        )
        FeedbackCue.BackupComplete -> ToneSpec(
            durationMs = 460,
            peak = 0.36,
            notes = listOf(ToneNote(0, 783.99, 0.9, 9.0), ToneNote(110, 1_046.5, 1.0, 8.0)),
        )
        FeedbackCue.Toggle -> null
    }

    fun render(spec: ToneSpec): ByteArray {
        val mix = DoubleArray(SAMPLE_RATE * spec.durationMs / 1000)
        spec.notes.forEach { addNote(mix, it) }
        val loudest = mix.maxOfOrNull(::abs) ?: 0.0
        val scale = if (loudest > 0.0) spec.peak / loudest else 0.0
        val fadeSamples = SAMPLE_RATE * FADE_OUT_MS / 1000
        val pcm = ShortArray(mix.size) { index ->
            val remaining = mix.size - 1 - index
            val fade = min(1.0, remaining / fadeSamples.toDouble())
            (mix[index] * scale * fade * Short.MAX_VALUE).roundToInt().toShort()
        }
        return wave(pcm)
    }

    private fun addNote(mix: DoubleArray, note: ToneNote) {
        val start = SAMPLE_RATE * note.startMs / 1000
        val attack = SAMPLE_RATE * ATTACK_MS / 1000.0
        for (index in start until mix.size) {
            val elapsed = index - start
            val time = elapsed / SAMPLE_RATE.toDouble()
            val envelope = min(1.0, elapsed / attack)
            var sample = 0.0
            for ((ratio, level) in BELL_PARTIALS) {
                val frequency = note.frequencyHz * ratio
                if (frequency >= SAMPLE_RATE / 2.0) continue
                val phase = 2 * PI * (frequency * time + note.glideHz * ratio * time * time)
                sample += level * exp(-note.decayPerSecond * ratio * time) * sin(phase)
            }
            mix[index] += note.gain * envelope * sample
        }
    }

    private fun wave(pcm: ShortArray): ByteArray {
        val dataBytes = pcm.size * BYTES_PER_SAMPLE
        val buffer = ByteBuffer.allocate(HEADER_BYTES + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
        buffer.putInt(HEADER_BYTES - 8 + dataBytes)
        buffer.put("WAVEfmt ".toByteArray(Charsets.US_ASCII))
        buffer.putInt(16)
        buffer.putShort(1)
        buffer.putShort(1)
        buffer.putInt(SAMPLE_RATE)
        buffer.putInt(SAMPLE_RATE * BYTES_PER_SAMPLE)
        buffer.putShort(BYTES_PER_SAMPLE.toShort())
        buffer.putShort(16)
        buffer.put("data".toByteArray(Charsets.US_ASCII))
        buffer.putInt(dataBytes)
        pcm.forEach(buffer::putShort)
        return buffer.array()
    }
}
