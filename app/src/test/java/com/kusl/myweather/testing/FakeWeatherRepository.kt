package com.kusl.myweather.testing

import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.core.GridPoint
import com.kusl.myweather.domain.AreaWeatherResult
import com.kusl.myweather.domain.WeatherRepository
import com.kusl.myweather.domain.model.AreaWeather
import com.kusl.myweather.domain.model.CachedSummary

class FakeWeatherRepository(var result: AreaWeatherResult) : WeatherRepository {
    var callCount = 0
    var gridCallCount = 0
    var lastGrid: GridPoint? = null
    var lastPoint: GeoPoint? = null
    var lastForced = false
    var cached: AreaWeather? = null
    var summary: CachedSummary? = null
    var respond: suspend (GeoPoint) -> AreaWeatherResult = { result }
    var gridResult: AreaWeatherResult? = null

    override suspend fun getAreaWeather(point: GeoPoint, radius: Int, forceRefresh: Boolean): AreaWeatherResult {
        callCount++
        lastPoint = point
        lastForced = forceRefresh
        return respond(point)
    }

    override suspend fun getAreaWeatherForGrid(
        center: GridPoint,
        radius: Int,
        label: String?,
        timeZone: String?,
        forceRefresh: Boolean,
    ): AreaWeatherResult {
        gridCallCount++
        lastGrid = center
        lastForced = forceRefresh
        return gridResult ?: AreaWeatherResult.Success(Samples.area(cell = center))
    }

    override suspend fun cachedArea(point: GeoPoint, radius: Int): AreaWeather? = cached

    override suspend fun cachedSummary(point: GeoPoint): CachedSummary? = summary
}
