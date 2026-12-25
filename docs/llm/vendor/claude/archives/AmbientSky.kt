package com.kusl.myweather.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import com.kusl.myweather.core.SkyScene
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private val SunCore = Color(0xFFFFF6DC)

// Android rejects a gradient whose colors are in different color spaces, and the sky's glow is Display P3.
internal fun sunDisc(glow: Color): List<Color> = listOf(SunCore.convert(glow.colorSpace), glow)

internal class AmbientSky(private val scene: SkyScene, private val isDaytime: Boolean, private val darkSky: Boolean) {

    private class Particle(random: Random) {
        val x = random.nextFloat()
        val y = random.nextFloat()
        val depth = random.nextFloat()
        val phase = random.nextFloat()
    }

    private val particles = Random(SEED).let { random -> List(MAX_PARTICLES) { Particle(random) } }
    private val cloudTint = if (darkSky) Color(0xFFDDE7F2) else Color.White

    fun draw(scope: DrawScope, seconds: Float, glow: Color, still: Boolean) = with(scope) {
        when (scene) {
            SkyScene.Clear -> celestial(seconds, glow, 1f)
            SkyScene.PartlyCloudy -> {
                celestial(seconds, glow, 0.85f)
                clouds(seconds, count = 4, opacity = 0.9f)
            }
            SkyScene.Cloudy -> clouds(seconds, count = 7, opacity = 1.1f)
            SkyScene.Rain -> {
                clouds(seconds, count = 6, opacity = 0.9f)
                rain(seconds, 80)
            }
            SkyScene.Storm -> {
                clouds(seconds, count = 7, opacity = 0.8f)
                if (!still) lightning(seconds)
                rain(seconds, 100)
            }
            SkyScene.Snow -> {
                clouds(seconds, count = 5, opacity = 0.8f)
                snow(seconds)
            }
            SkyScene.Fog -> fog(seconds)
            SkyScene.Windy -> {
                clouds(seconds * 2.2f, count = 4, opacity = 0.8f)
                gusts(seconds)
            }
        }
    }

    private fun DrawScope.celestial(seconds: Float, glow: Color, strength: Float) {
        val center = Offset(size.width * 1.01f, size.height * 0.21f)
        if (isDaytime) sun(center, seconds, glow, strength) else night(center, seconds, glow, strength)
    }

    private fun DrawScope.sun(center: Offset, seconds: Float, glow: Color, strength: Float) {
        val radius = size.minDimension * 0.17f
        halo(center, radius * 4.6f, glow, 0.55f * strength)
        repeat(RAYS) { index ->
            val angle = (index * 360f / RAYS + seconds * 2f) * PI.toFloat() / 180f
            val length = radius * (1.95f + 0.22f * sin(seconds * 0.6f + index))
            val direction = Offset(cos(angle), sin(angle))
            drawLine(
                brush = Brush.linearGradient(
                    colors = listOf(glow.copy(alpha = 0.40f * strength), glow.copy(alpha = 0f)),
                    start = center + direction * (radius * 1.18f),
                    end = center + direction * length,
                ),
                start = center + direction * (radius * 1.18f),
                end = center + direction * length,
                strokeWidth = radius * 0.12f,
                cap = StrokeCap.Round,
            )
        }
        drawCircle(
            brush = Brush.radialGradient(
                colors = sunDisc(glow),
                center = center,
                radius = radius,
            ),
            radius = radius,
            center = center,
            alpha = 0.88f * strength,
        )
    }

    private fun DrawScope.night(center: Offset, seconds: Float, glow: Color, strength: Float) {
        particles.take(STARS).forEach { star ->
            val twinkle = 0.45f + 0.55f * (0.5f + 0.5f * sin(seconds * (0.5f + star.depth) + star.phase * TWO_PI))
            drawCircle(
                color = Color.White,
                radius = (0.6f + star.depth * 1.1f) * density,
                center = Offset(star.x * size.width, star.y * size.height * 0.26f),
                alpha = twinkle * strength * (1f - 0.7f * star.y) * if (darkSky) 0.85f else 0.55f,
            )
        }
        val radius = size.minDimension * 0.15f
        halo(center, radius * 3.4f, glow, 0.34f * strength)
        val opacity = strength * if (darkSky) 0.80f else 0.72f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFFFDF4), Color(0xFFDDDDE6)),
                center = center - Offset(radius * 0.45f, radius * 0.25f),
                radius = radius * 1.6f,
            ),
            radius = radius,
            center = center,
            alpha = opacity,
        )
        CRATERS.forEach { (x, y, scale) ->
            drawCircle(
                color = Color(0xFFB9BCCB),
                radius = radius * scale,
                center = center + Offset(radius * x, radius * y),
                alpha = opacity * 0.38f,
            )
        }
    }

    private fun DrawScope.halo(center: Offset, radius: Float, glow: Color, alpha: Float) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glow.copy(alpha = alpha), glow.copy(alpha = alpha * 0.28f), glow.copy(alpha = 0f)),
                center = center,
                radius = radius,
            ),
            radius = radius,
            center = center,
        )
    }

    private fun DrawScope.clouds(seconds: Float, count: Int, opacity: Float) {
        particles.take(count).forEachIndexed { index, cloud ->
            val unit = size.minDimension * (0.018f + 0.022f * cloud.depth)
            val span = size.width + unit * 22f
            val travel = wrap(cloud.x + index * 0.37f + seconds * (0.0012f + 0.0026f * cloud.depth), 1f)
            val center = Offset(travel * span - unit * 11f, size.height * (0.05f + 0.34f * wrap(cloud.y + index * 0.21f, 1f)))
            val alpha = (if (darkSky) 0.10f else 0.34f) * (0.55f + 0.45f * cloud.depth) * opacity
            drawPath(
                path = cloudPath(center, unit),
                brush = Brush.verticalGradient(
                    colors = listOf(cloudTint.copy(alpha = alpha), cloudTint.copy(alpha = 0f)),
                    startY = center.y - unit * 5f,
                    endY = center.y + unit * 4f,
                ),
            )
        }
    }

    private fun DrawScope.rain(seconds: Float, count: Int) {
        val tint = if (darkSky) Color(0xFFBFE0FF) else Color(0xFF2F5D86)
        particles.take(count).forEach { drop ->
            val length = size.height * (0.018f + 0.022f * drop.depth)
            val fall = wrap(drop.y + seconds * (0.55f + 0.55f * drop.depth), 1f)
            val y = fall * (size.height + length * 2) - length
            val x = drop.x * (size.width + size.height * RAIN_SLANT) - y * RAIN_SLANT
            drawLine(
                color = tint,
                start = Offset(x, y),
                end = Offset(x - length * RAIN_SLANT, y + length),
                strokeWidth = (0.8f + 0.7f * drop.depth) * density,
                cap = StrokeCap.Round,
                alpha = 0.16f + 0.24f * drop.depth,
            )
        }
    }

    private fun DrawScope.lightning(seconds: Float) {
        val moment = wrap(seconds, FLASH_PERIOD)
        val strength = when {
            moment < 0.10f -> moment / 0.10f
            moment < 0.55f -> 1f - (moment - 0.10f) / 0.45f
            else -> 0f
        }
        if (strength <= 0f) return
        drawRect(
            brush = Brush.verticalGradient(
                listOf(Color(0xFFE9E4FF).copy(alpha = 0.26f * strength), Color(0xFFE9E4FF).copy(alpha = 0f)),
            ),
            size = Size(size.width, size.height * 0.6f),
        )
    }

    private fun DrawScope.snow(seconds: Float) {
        val tint = if (darkSky) Color.White else Color(0xFFFDFEFF)
        particles.take(FLAKES).forEach { flake ->
            val fall = wrap(flake.y + seconds * (0.035f + 0.045f * flake.depth), 1f)
            val sway = sin(seconds * (0.4f + 0.5f * flake.phase) + flake.phase * TWO_PI) * 0.025f
            drawCircle(
                color = tint,
                radius = (1.1f + 2.1f * flake.depth) * density,
                center = Offset((flake.x + sway) * size.width, fall * size.height),
                alpha = 0.30f + 0.40f * flake.depth,
            )
        }
    }

    private fun DrawScope.fog(seconds: Float) {
        repeat(FOG_BANDS) { index ->
            val band = particles[index]
            val drift = sin(seconds * 0.07f + band.phase * TWO_PI) * 0.18f
            val center = Offset(size.width * (0.5f + drift), size.height * (0.08f + index * 0.15f))
            val reach = size.width * 0.95f
            val flatness = size.height * (0.07f + 0.05f * band.depth) / reach
            scale(scaleX = 1f, scaleY = flatness, pivot = center) {
                halo(center, reach, cloudTint, if (darkSky) 0.20f else 0.58f)
            }
        }
    }

    private fun DrawScope.gusts(seconds: Float) {
        val stroke = Stroke(width = 1.6f * density, cap = StrokeCap.Round)
        particles.take(GUSTS).forEach { gust ->
            val progress = wrap(gust.phase + seconds * (0.06f + 0.05f * gust.depth), 1f)
            val length = size.width * (0.22f + 0.2f * gust.depth)
            val x = progress * (size.width + length * 2) - length
            val y = size.height * (0.06f + 0.55f * gust.y)
            val lift = size.height * 0.012f
            val path = Path().apply {
                moveTo(x - length, y)
                cubicTo(x - length * 0.65f, y - lift, x - length * 0.35f, y + lift, x, y - lift * 0.4f)
            }
            val fade = sin(progress * PI.toFloat())
            drawPath(path, cloudTint, alpha = (if (darkSky) 0.22f else 0.60f) * fade, style = stroke)
        }
    }

    private fun wrap(value: Float, limit: Float): Float = ((value % limit) + limit) % limit

    private companion object {
        const val SEED = 20_260_619
        const val MAX_PARTICLES = 110
        const val STARS = 60
        const val FLAKES = 80
        const val RAYS = 14
        const val FOG_BANDS = 6
        const val GUSTS = 12
        const val FLASH_PERIOD = 14f
        const val RAIN_SLANT = 0.18f
        val CRATERS = listOf(
            Triple(-0.42f, -0.30f, 0.20f),
            Triple(-0.62f, 0.22f, 0.13f),
            Triple(-0.16f, 0.38f, 0.24f),
            Triple(-0.12f, -0.66f, 0.10f),
        )
        const val TWO_PI = (2 * PI).toFloat()
    }
}
