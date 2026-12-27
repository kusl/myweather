package com.kusl.myweather.data.settings

import com.kusl.myweather.core.UnitPreferences

enum class ThemeMode(val label: String) { System("System"), Light("Light"), Dark("Dark") }

data class AppSettings(
    val units: UnitPreferences = UnitPreferences(),
    val themeMode: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = false,
    val reduceMotion: Boolean = false,
    val skyBackdrop: Boolean = true,
    val haptics: Boolean = true,
    val sound: Boolean = false,
    val defaultLocationUid: String? = null,
    val hasAskedForLocation: Boolean = false,
    val hasAskedForPreciseLocation: Boolean = false,
)
