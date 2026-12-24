package com.kusl.myweather.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.MeshGradientPainter
import androidx.compose.ui.graphics.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.kusl.myweather.core.SkyScene
import com.kusl.myweather.ui.theme.LocalDarkSky
import com.kusl.myweather.ui.theme.LocalMotion
import com.kusl.myweather.ui.theme.SkyPalettes
import kotlin.math.sin

data class SceneState(val scene: SkyScene, val isDaytime: Boolean)

@Composable
fun WeatherAtmosphere(state: SceneState, enabled: Boolean, calm: Boolean, modifier: Modifier = Modifier) {
    if (!enabled) {
        Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        return
    }
    val dark = LocalDarkSky.current
    val still = LocalMotion.current.reduced
    val clock = rememberAmbientClock(running = !still && !calm)
    val palette = SkyPalettes.of(state.scene, state.isDaytime, dark)

    val zenith = skyColor(palette.zenith, still)
    val upper = skyColor(palette.upper, still)
    val lower = skyColor(palette.lower, still)
    val horizon = skyColor(palette.horizon, still)
    val glow = skyColor(palette.glow, still)

    val mesh = remember {
        MeshGradientPainter(rows = MESH_ROWS, columns = MESH_COLUMNS, hasBicubicColor = true) {
            val bands = arrayOf(zenith.value, upper.value, lower.value, horizon.value)
            val drift = sin(clock.floatValue * 0.16f) * 0.07f
            for (row in 0..MESH_ROWS) {
                val band = bands[row]
                val y = row / MESH_ROWS.toFloat()
                val warmth = if (row <= 1) 0.14f else 0.05f
                setVertex(row, 0, Offset(0f, y), lerp(band, zenith.value, 0.22f))
                setVertex(row, 1, Offset(0.5f + if (row in 1 until MESH_ROWS) drift else 0f, y), band)
                setVertex(row, 2, Offset(1f, y), lerp(band, glow.value, warmth))
            }
        }
    }

    Box(modifier.fillMaxSize().drawBehind { with(mesh) { draw(size) } }) {
        Crossfade(
            targetState = state,
            animationSpec = tween(if (still) QUICK_FADE_MS else SCENE_FADE_MS),
            label = "sky scene",
        ) { shown ->
            val ambient = remember(shown, dark) { AmbientSky(shown.scene, shown.isDaytime, dark) }
            Canvas(Modifier.fillMaxSize()) {
                ambient.draw(this, clock.floatValue, glow.value, still || calm)
            }
        }
    }
}

@Composable
private fun skyColor(target: Color, still: Boolean): State<Color> = animateColorAsState(
    targetValue = target,
    animationSpec = tween(if (still) QUICK_FADE_MS else SCENE_FADE_MS),
    label = "sky color",
)

@Composable
private fun rememberAmbientClock(running: Boolean): FloatState {
    val seconds = remember { mutableFloatStateOf(STILL_FRAME_SECONDS) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(running, owner) {
        if (!running) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var previous = 0L
            while (true) {
                withInfiniteAnimationFrameMillis { frame ->
                    val elapsed = frame - previous
                    if (previous == 0L) {
                        previous = frame
                    } else if (elapsed >= FRAME_INTERVAL_MS) {
                        val step = elapsed.coerceAtMost(MAX_STEP_MS) / 1000f
                        seconds.floatValue = (seconds.floatValue + step) % LOOP_SECONDS
                        previous = frame
                    }
                }
            }
        }
    }
    return seconds
}

private const val MESH_ROWS = 3
private const val MESH_COLUMNS = 2
private const val SCENE_FADE_MS = 900
private const val QUICK_FADE_MS = 160
private const val STILL_FRAME_SECONDS = 7f
private const val FRAME_INTERVAL_MS = 32L
private const val MAX_STEP_MS = 100L
private const val LOOP_SECONDS = 3_600f
