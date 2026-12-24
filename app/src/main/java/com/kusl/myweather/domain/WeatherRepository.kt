package com.kusl.myweather.domain

import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.core.GridPoint
import com.kusl.myweather.domain.model.AreaWeather
import com.kusl.myweather.domain.model.CachedSummary

sealed interface AreaWeatherResult {
    data class Success(val area: AreaWeather) : AreaWeatherResult
    data object NoCoverage : AreaWeatherResult
    data class Unavailable(val message: String) : AreaWeatherResult
}

interface WeatherRepository {
    suspend fun getAreaWeather(point: GeoPoint, radius: Int, forceRefresh: Boolean = false): AreaWeatherResult

    suspend fun getAreaWeatherForGrid(
        center: GridPoint,
        radius: Int,
        label: String?,
        timeZone: String?,
        forceRefresh: Boolean = false,
    ): AreaWeatherResult

    suspend fun cachedArea(point: GeoPoint, radius: Int): AreaWeather?

    suspend fun cachedSummary(point: GeoPoint): CachedSummary?
}
