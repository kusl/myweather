package com.kusl.myweather.data.settings

import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    val userAgent: Flow<String>
    val neighborhoodRadius: Flow<Int>
    val appSettings: Flow<AppSettings>

    suspend fun setUserAgent(value: String)
    suspend fun setNeighborhoodRadius(value: Int)
    suspend fun update(transform: (AppSettings) -> AppSettings)

    companion object {
        const val DEFAULT_RADIUS = 1
        const val MIN_RADIUS = 1
        const val MAX_RADIUS = 3
    }
}
