package com.kusl.myweather.ui.feedback

import androidx.compose.runtime.staticCompositionLocalOf

enum class FeedbackCue { RefreshSuccess, ScrubTick, TileTap, Warning, Toggle, BackupComplete }

fun interface WeatherFeedback {
    fun perform(cue: FeedbackCue)
}

val LocalWeatherFeedback = staticCompositionLocalOf { WeatherFeedback { } }
