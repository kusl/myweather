package com.kusl.myweather.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.kusl.myweather.core.UnitFormatter

@Immutable
data class GlassTokens(val fill: Color, val strong: Color, val edgeTop: Color, val edgeBottom: Color) {
    val edge: Brush get() = Brush.verticalGradient(listOf(edgeTop, edgeBottom))

    companion object {
        val Light = GlassTokens(
            fill = Color.White.copy(alpha = 0.42f),
            strong = Color.White.copy(alpha = 0.72f),
            edgeTop = Color.White.copy(alpha = 0.85f),
            edgeBottom = Color.White.copy(alpha = 0.30f),
        )
        val Dark = GlassTokens(
            fill = Color(0xFF06121F).copy(alpha = 0.30f),
            strong = Color(0xFF06121F).copy(alpha = 0.66f),
            edgeTop = Color.White.copy(alpha = 0.26f),
            edgeBottom = Color.White.copy(alpha = 0.06f),
        )

        fun solid(fill: Color, edge: Color) = GlassTokens(fill, fill, edge, edge)
    }
}

@Immutable
data class GlyphColors(
    val sun: Color,
    val sunGlow: Color,
    val moon: Color,
    val moonShade: Color,
    val cloud: Color,
    val cloudShade: Color,
    val rain: Color,
    val snow: Color,
    val bolt: Color,
    val mist: Color,
    val needle: Color,
) {
    companion object {
        val Light = GlyphColors(
            sun = Color(0xFFF9A825),
            sunGlow = Color(0xFFFFD54F),
            moon = Color(0xFF5C6BC0),
            moonShade = Color(0xFF9FA8DA),
            cloud = Color(0xFFFFFFFF),
            cloudShade = Color(0xFF90A9BD),
            rain = Color(0xFF1976D2),
            snow = Color(0xFF3F8FC4),
            bolt = Color(0xFFE08A00),
            mist = Color(0xFF6F8796),
            needle = Color(0xFFC2570C),
        )
        val Dark = GlyphColors(
            sun = Color(0xFFFFCA45),
            sunGlow = Color(0xFFFFE38A),
            moon = Color(0xFFF1F3FF),
            moonShade = Color(0xFFB6C1EA),
            cloud = Color(0xFFE6EEF5),
            cloudShade = Color(0xFF8CA2B5),
            rain = Color(0xFF74C0FC),
            snow = Color(0xFFF2FAFF),
            bolt = Color(0xFFFFD43B),
            mist = Color(0xFFC3D0D8),
            needle = Color(0xFFFFB454),
        )
    }
}

@Immutable
data class MapColors(
    val land: Color,
    val water: Color,
    val primaryRoad: Color,
    val secondaryRoad: Color,
    val ink: Color,
    val sign: Color,
    val plate: Color,
    val line: Color,
) {
    companion object {
        val Light = MapColors(
            land = Color(0xFFF5F2EA),
            water = Color(0xFF8FBEDD),
            primaryRoad = Color(0xFF7A6A55),
            secondaryRoad = Color(0xFFB8AC99),
            ink = Color(0xFF22313D),
            sign = Color(0xFFFFFFFF),
            plate = Color(0xE6FFFFFF),
            line = Color(0x8C0A2239),
        )
        val Dark = MapColors(
            land = Color(0xFF17232D),
            water = Color(0xFF0A3A5C),
            primaryRoad = Color(0xFFC2B49C),
            secondaryRoad = Color(0xFF66707A),
            ink = Color(0xFFE6EEF5),
            sign = Color(0xFF26343F),
            plate = Color(0xE60B1926),
            line = Color(0x99F5F9FD),
        )
    }
}

@Immutable
data class Motion(val reduced: Boolean = false)

val LocalGlass = staticCompositionLocalOf { GlassTokens.Light }
val LocalGlyphColors = staticCompositionLocalOf { GlyphColors.Light }
val LocalMapColors = staticCompositionLocalOf { MapColors.Light }
val LocalMotion = staticCompositionLocalOf { Motion() }
val LocalUnits = staticCompositionLocalOf { UnitFormatter() }
val LocalDarkSky = staticCompositionLocalOf { false }
