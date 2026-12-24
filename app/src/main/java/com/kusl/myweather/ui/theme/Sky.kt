package com.kusl.myweather.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.kusl.myweather.core.SkyScene

@Immutable
data class SkyPalette(val zenith: Color, val upper: Color, val lower: Color, val horizon: Color, val glow: Color)

object SkyPalettes {
    private val Dusk = p3(0xB7B3E4)
    private val Sunlight = p3(0xFFD27A)
    private val Moonlight = p3(0xB9C8F2)

    private val dayLight = mapOf(
        SkyScene.Clear to palette(0x4FA8F0, 0x7CC1F7, 0xB5DDFB, 0xFCE9C8),
        SkyScene.PartlyCloudy to palette(0x6FB2E8, 0x97C8EF, 0xC3DEF4, 0xEEF1EE),
        SkyScene.Cloudy to palette(0x9FB4C7, 0xB5C6D5, 0xCBD7E1, 0xE3E8EC),
        SkyScene.Rain to palette(0x86A2BA, 0x9DB5C9, 0xB7CAD8, 0xD0DCE4),
        SkyScene.Storm to palette(0x8E98B5, 0xA2AAC3, 0xB8BCCF, 0xCFCCD5),
        SkyScene.Snow to palette(0xB4CBE0, 0xC9DAEA, 0xDDE8F2, 0xF3F7FB),
        SkyScene.Fog to palette(0xB7C0C4, 0xC6CDD0, 0xD6DBDC, 0xE6E8E7),
        SkyScene.Windy to palette(0x78B7D6, 0x9CCBE0, 0xC0DEE9, 0xE6EFEA),
    )

    private val dayDark = mapOf(
        SkyScene.Clear to palette(0x0B4A8F, 0x1559A0, 0x2468AB, 0x3A719B),
        SkyScene.PartlyCloudy to palette(0x1B4E80, 0x27598B, 0x356693, 0x476B88),
        SkyScene.Cloudy to palette(0x2C3E50, 0x394C5E, 0x465969, 0x526471),
        SkyScene.Rain to palette(0x1F3347, 0x2A4157, 0x365066, 0x435D72),
        SkyScene.Storm to palette(0x1B1D38, 0x282A4A, 0x38365A, 0x4B4263),
        SkyScene.Snow to palette(0x2F4A66, 0x3B5774, 0x496580, 0x566F87),
        SkyScene.Fog to palette(0x3A4449, 0x465156, 0x525D61, 0x5D676A),
        SkyScene.Windy to palette(0x17506B, 0x215E79, 0x2F6D85, 0x437586),
    )

    private val night = mapOf(
        SkyScene.Clear to palette(0x050B24, 0x0B1840, 0x1A2B5E, 0x33407A),
        SkyScene.PartlyCloudy to palette(0x08122B, 0x111F42, 0x1F305A, 0x344468),
        SkyScene.Cloudy to palette(0x10161F, 0x1A222E, 0x26303E, 0x35404E),
        SkyScene.Rain to palette(0x0A131E, 0x13202E, 0x1E2E3F, 0x2B3D4F),
        SkyScene.Storm to palette(0x0B0A1F, 0x151332, 0x231E47, 0x352B57),
        SkyScene.Snow to palette(0x14223A, 0x1F304B, 0x2D405D, 0x42546F),
        SkyScene.Fog to palette(0x14191C, 0x1F2629, 0x2C3437, 0x3B4446),
        SkyScene.Windy to palette(0x06202B, 0x0D303F, 0x184353, 0x275767),
    )

    fun of(scene: SkyScene, isDaytime: Boolean, darkTheme: Boolean): SkyPalette = when {
        darkTheme && isDaytime -> dayDark.getValue(scene)
        darkTheme -> night.getValue(scene).copy(glow = Moonlight)
        isDaytime -> dayLight.getValue(scene)
        else -> dayLight.getValue(scene).towards(Dusk, 0.5f)
    }

    private fun palette(zenith: Long, upper: Long, lower: Long, horizon: Long) =
        SkyPalette(p3(zenith), p3(upper), p3(lower), p3(horizon), Sunlight)

    private fun SkyPalette.towards(target: Color, fraction: Float) = SkyPalette(
        zenith = lerp(zenith, target, fraction),
        upper = lerp(upper, target, fraction),
        lower = lerp(lower, target, fraction),
        horizon = lerp(horizon, target, fraction),
        glow = Moonlight,
    )
}
