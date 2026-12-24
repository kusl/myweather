package com.kusl.myweather.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private const val TABULAR = "tnum"

private fun TextStyle.tabular(weight: FontWeight? = null) =
    copy(fontFeatureSettings = TABULAR, fontWeight = weight ?: fontWeight)

private val base = Typography()

val MyWeatherTypography = Typography(
    displayLarge = base.displayLarge.tabular(FontWeight.Medium).copy(
        fontSize = 88.sp,
        lineHeight = 92.sp,
        letterSpacing = (-3).sp,
    ),
    displayMedium = base.displayMedium.tabular(FontWeight.Medium),
    displaySmall = base.displaySmall.tabular(FontWeight.Medium),
    headlineLarge = base.headlineLarge.tabular(FontWeight.SemiBold),
    headlineMedium = base.headlineMedium.tabular(FontWeight.SemiBold),
    headlineSmall = base.headlineSmall.tabular(FontWeight.SemiBold),
    titleLarge = base.titleLarge.tabular(FontWeight.SemiBold),
    titleMedium = base.titleMedium.tabular(FontWeight.SemiBold),
    titleSmall = base.titleSmall.tabular(FontWeight.SemiBold),
    bodyLarge = base.bodyLarge.tabular(),
    bodyMedium = base.bodyMedium.tabular(),
    bodySmall = base.bodySmall.tabular(),
    labelLarge = base.labelLarge.tabular(FontWeight.SemiBold),
    labelMedium = base.labelMedium.tabular(FontWeight.SemiBold),
    labelSmall = base.labelSmall.tabular(FontWeight.SemiBold),
)
