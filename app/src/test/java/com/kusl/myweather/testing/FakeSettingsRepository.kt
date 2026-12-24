package com.kusl.myweather.testing

import com.kusl.myweather.data.settings.AppSettings
import com.kusl.myweather.data.settings.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow

class FakeSettingsRepository(radius: Int = 1, settings: AppSettings = AppSettings()) : SettingsRepository {
    override val userAgent = MutableStateFlow("MyWeather/test")
    override val neighborhoodRadius = MutableStateFlow(radius)
    override val appSettings = MutableStateFlow(settings)

    override suspend fun setUserAgent(value: String) {
        userAgent.value = value
    }

    override suspend fun setNeighborhoodRadius(value: Int) {
        neighborhoodRadius.value = value
    }

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        appSettings.value = transform(appSettings.value)
    }
}
