package com.kusl.myweather.ui.feedback

import android.content.Context
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager

class AndroidHaptics(context: Context) {

    private data class Beat(val primitive: Int, val scale: Float, val delayMs: Int = 0)

    private val vibrator = context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        ?.takeIf { it.hasVibrator() }
    private val attributes = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)
    private val effects = HashMap<FeedbackCue, VibrationEffect>()

    fun perform(cue: FeedbackCue) {
        val target = vibrator ?: return
        val effect = effects.getOrPut(cue) { effectFor(cue) }
        target.vibrate(effect, attributes)
    }

    private fun effectFor(cue: FeedbackCue): VibrationEffect {
        val beats = composed(cue)
        val primitives = beats.map { it.primitive }.toIntArray()
        if (vibrator?.areAllPrimitivesSupported(*primitives) != true) {
            return VibrationEffect.createPredefined(predefined(cue))
        }
        val composition = VibrationEffect.startComposition()
        beats.forEach { composition.addPrimitive(it.primitive, it.scale, it.delayMs) }
        return composition.compose()
    }

    private fun composed(cue: FeedbackCue): List<Beat> = when (cue) {
        FeedbackCue.RefreshSuccess -> listOf(
            Beat(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.45f),
            Beat(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.60f, 30),
        )
        FeedbackCue.ScrubTick -> listOf(Beat(VibrationEffect.Composition.PRIMITIVE_TICK, 0.40f))
        FeedbackCue.TileTap -> listOf(Beat(VibrationEffect.Composition.PRIMITIVE_TICK, 0.75f))
        FeedbackCue.Warning -> listOf(
            Beat(VibrationEffect.Composition.PRIMITIVE_THUD, 0.60f),
            Beat(VibrationEffect.Composition.PRIMITIVE_THUD, 0.45f, 120),
        )
        FeedbackCue.Toggle -> listOf(Beat(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.35f))
        FeedbackCue.BackupComplete -> listOf(
            Beat(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.50f),
            Beat(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.40f, 40),
        )
    }

    private fun predefined(cue: FeedbackCue): Int = when (cue) {
        FeedbackCue.Warning -> VibrationEffect.EFFECT_DOUBLE_CLICK
        FeedbackCue.RefreshSuccess, FeedbackCue.BackupComplete -> VibrationEffect.EFFECT_CLICK
        FeedbackCue.ScrubTick, FeedbackCue.TileTap, FeedbackCue.Toggle -> VibrationEffect.EFFECT_TICK
    }
}
