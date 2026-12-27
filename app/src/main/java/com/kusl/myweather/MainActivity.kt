package com.kusl.myweather

import android.content.pm.ActivityInfo
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kusl.myweather.ui.MyWeatherRoot
import com.kusl.myweather.ui.components.LocalBasemap
import com.kusl.myweather.ui.feedback.LocalWeatherFeedback
import com.kusl.myweather.ui.theme.LocalDarkSky
import com.kusl.myweather.ui.theme.MyWeatherTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (resources.configuration.isScreenWideColorGamut) {
            window.colorMode = ActivityInfo.COLOR_MODE_WIDE_COLOR_GAMUT
        }
        val container = (application as MyWeatherApp).container
        setContent {
            val settings by container.appSettings.collectAsStateWithLifecycle()
            val loaded = settings ?: return@setContent
            MyWeatherTheme(loaded) {
                val dark = LocalDarkSky.current
                LaunchedEffect(dark) { matchSystemBars(dark) }
                CompositionLocalProvider(
                    LocalWeatherFeedback provides container.feedback,
                    LocalBasemap provides container.basemap,
                ) {
                    MyWeatherRoot(container.viewModelFactory, skyBackdrop = loaded.skyBackdrop)
                }
            }
        }
    }

    private fun matchSystemBars(dark: Boolean) {
        val style = if (dark) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }
}
