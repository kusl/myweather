package com.kusl.myweather.ui.feedback

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.kusl.myweather.core.Telemetry
import com.kusl.myweather.core.attempt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class WeatherFeedbackPlayer(
    private val context: Context,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val samples = ConcurrentHashMap<FeedbackCue, Int>()
    private val ready = ConcurrentHashMap.newKeySet<Int>()
    @Volatile
    private var pool: SoundPool? = null

    suspend fun prepare() = withContext(io) {
        synchronized(this@WeatherFeedbackPlayer) {
            if (pool != null) return@withContext
            val created = newPool()
            pool = created
            attempt { loadInto(created) }.onFailure { Telemetry.w("Sound", "cues unavailable: ${it.message}") }
        }
        Unit
    }

    fun play(cue: FeedbackCue) {
        val sample = samples[cue] ?: return
        if (sample in ready) pool?.play(sample, VOLUME, VOLUME, 1, 0, 1f)
    }

    fun release() = synchronized(this) {
        pool?.release()
        pool = null
        samples.clear()
        ready.clear()
    }

    private fun newPool(): SoundPool {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val created = SoundPool.Builder().setMaxStreams(MAX_STREAMS).setAudioAttributes(attributes).build()
        created.setOnLoadCompleteListener { _, sample, status -> if (status == 0) ready.add(sample) }
        return created
    }

    private fun loadInto(target: SoundPool) {
        val directory = File(context.cacheDir, DIRECTORY).apply { mkdirs() }
        FeedbackCue.entries.forEach { cue ->
            val spec = ToneSynthesizer.specFor(cue) ?: return@forEach
            val file = File(directory, "sfx-v$VERSION-${cue.name.lowercase()}.wav")
            if (file.length() == 0L) file.writeBytes(ToneSynthesizer.render(spec))
            samples[cue] = target.load(file.path, 1)
        }
    }

    private companion object {
        const val VERSION = 1
        const val DIRECTORY = "sfx"
        const val MAX_STREAMS = 3
        const val VOLUME = 0.6f
    }
}
