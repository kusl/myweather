package com.kusl.myweather.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces

internal fun p3(rgb: Long): Color = Color(
    red = ((rgb shr 16) and 0xFF) / 255f,
    green = ((rgb shr 8) and 0xFF) / 255f,
    blue = (rgb and 0xFF) / 255f,
    alpha = 1f,
    colorSpace = ColorSpaces.DisplayP3,
)

val DayInk = Color(0xFF0A2239)
val NightInk = Color(0xFFF5F9FD)

val LightSkyScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF0B5C94),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDE7FB),
    onPrimaryContainer = Color(0xFF06304F),
    secondary = Color(0xFF3D6078),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD3E6F3),
    onSecondaryContainer = Color(0xFF102B3C),
    tertiary = Color(0xFF8A5300),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE0B2),
    onTertiaryContainer = Color(0xFF3B2300),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD5),
    onErrorContainer = Color(0xFF410E0B),
    background = Color(0xFFEAF3FA),
    onBackground = DayInk,
    surface = Color(0xFFF4F9FD),
    onSurface = DayInk,
    surfaceVariant = Color(0xFFDCE8F1),
    onSurfaceVariant = Color(0xFF3B5063),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF0F6FB),
    surfaceContainer = Color(0xFFE9F2F9),
    surfaceContainerHigh = Color(0xFFE2EDF6),
    surfaceContainerHighest = Color(0xFFDAE8F2),
    outline = Color(0xFF63798B),
    outlineVariant = Color(0xFFB9CAD8),
    inverseSurface = Color(0xFF16324A),
    inverseOnSurface = Color(0xFFF1F7FC),
    inversePrimary = Color(0xFF9BD1F7),
    surfaceTint = Color(0xFF0B5C94),
)

val DarkSkyScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF9BD1F7),
    onPrimary = Color(0xFF00344F),
    primaryContainer = Color(0xFF11496E),
    onPrimaryContainer = Color(0xFFCDE7FB),
    secondary = Color(0xFFB4CCDD),
    onSecondary = Color(0xFF1E3444),
    secondaryContainer = Color(0xFF2C4759),
    onSecondaryContainer = Color(0xFFD3E6F3),
    tertiary = Color(0xFFFFC46B),
    onTertiary = Color(0xFF452B00),
    tertiaryContainer = Color(0xFF633F00),
    onTertiaryContainer = Color(0xFFFFDDB0),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF07131F),
    onBackground = NightInk,
    surface = Color(0xFF0B1926),
    onSurface = NightInk,
    surfaceVariant = Color(0xFF213546),
    onSurfaceVariant = Color(0xFFC0D0DD),
    surfaceContainerLowest = Color(0xFF050E17),
    surfaceContainerLow = Color(0xFF0E1E2D),
    surfaceContainer = Color(0xFF132535),
    surfaceContainerHigh = Color(0xFF1A2E40),
    surfaceContainerHighest = Color(0xFF22394D),
    outline = Color(0xFF8BA0B1),
    outlineVariant = Color(0xFF3A5063),
    inverseSurface = Color(0xFFE3EEF6),
    inverseOnSurface = Color(0xFF0F2233),
    inversePrimary = Color(0xFF0B5C94),
    surfaceTint = Color(0xFF9BD1F7),
)
