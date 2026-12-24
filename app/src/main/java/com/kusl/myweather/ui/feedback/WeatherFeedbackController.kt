package com.kusl.myweather.ui.feedback

import android.content.Context
import com.kusl.myweather.core.Telemetry
import com.kusl.myweather.core.attempt
import com.kusl.myweather.data.settings.AppSettings
import com.kusl.myweather.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class WeatherFeedbackController(
    context: Context,
    settings: SettingsRepository,
    scope: CoroutineScope,
) : WeatherFeedback {

    private val haptics = AndroidHaptics(context)
    private val player = WeatherFeedbackPlayer(context)

    @Volatile
    private var current = AppSettings(haptics = false)

    init {
        scope.launch { settings.appSettings.collect { current = it } }
        scope.launch {
            settings.appSettings.map { it.sound }.distinctUntilChanged().collect { enabled ->
                if (enabled) player.prepare() else player.release()
            }
        }
    }

    override fun perform(cue: FeedbackCue) {
        val active = current
        if (active.haptics) {
            attempt { haptics.perform(cue) }.onFailure { Telemetry.w("Haptics", "skipped: ${it.message}") }
        }
        if (active.sound) player.play(cue)
    }
}
