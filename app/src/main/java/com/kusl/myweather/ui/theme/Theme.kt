package com.kusl.myweather.ui.theme

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.unit.dp
import com.kusl.myweather.core.UnitFormatter
import com.kusl.myweather.data.settings.AppSettings
import com.kusl.myweather.data.settings.ThemeMode

private val WeatherShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun MyWeatherTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (settings.themeMode) {
        ThemeMode.System -> systemDark
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val context = LocalContext.current
    val scheme = remember(dark, settings.dynamicColor, context) {
        val base = if (dark) DarkSkyScheme else LightSkyScheme
        if (settings.dynamicColor) base.withAccentsFrom(dynamicScheme(context, dark)) else base
    }
    val glass = when {
        !settings.skyBackdrop -> GlassTokens.solid(scheme.surfaceContainer, scheme.outlineVariant)
        dark -> GlassTokens.Dark
        else -> GlassTokens.Light
    }
    val reduced = settings.reduceMotion || animationsDisabledBySystem(context)
    val locale = LocalLocale.current.platformLocale
    val units = remember(settings.units, locale) { UnitFormatter(settings.units, locale) }

    CompositionLocalProvider(
        LocalGlass provides glass,
        LocalGlyphColors provides if (dark) GlyphColors.Dark else GlyphColors.Light,
        LocalMapColors provides if (dark) MapColors.Dark else MapColors.Light,
        LocalMotion provides Motion(reduced),
        LocalUnits provides units,
        LocalDarkSky provides dark,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            shapes = WeatherShapes,
            typography = MyWeatherTypography,
            content = content,
        )
    }
}

private fun dynamicScheme(context: Context, dark: Boolean): ColorScheme =
    if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

private fun ColorScheme.withAccentsFrom(other: ColorScheme): ColorScheme = copy(
    primary = other.primary,
    onPrimary = other.onPrimary,
    primaryContainer = other.primaryContainer,
    onPrimaryContainer = other.onPrimaryContainer,
    secondary = other.secondary,
    onSecondary = other.onSecondary,
    secondaryContainer = other.secondaryContainer,
    onSecondaryContainer = other.onSecondaryContainer,
    tertiary = other.tertiary,
    onTertiary = other.onTertiary,
    tertiaryContainer = other.tertiaryContainer,
    onTertiaryContainer = other.onTertiaryContainer,
)

@Composable
private fun animationsDisabledBySystem(context: Context): Boolean {
    val resolver = context.contentResolver
    fun read() = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    var disabled by remember(resolver) { mutableStateOf(read()) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                disabled = read()
            }
        }
        resolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            observer,
        )
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return disabled
}
