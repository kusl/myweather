package com.kusl.myweather.domain.model

import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.core.GeoPolygon
import com.kusl.myweather.core.GridPoint
import com.kusl.myweather.core.UtcTimestamp
import kotlinx.serialization.Serializable

@Serializable
data class ForecastPeriod(
    val number: Int,
    val name: String,
    val startTime: String,
    val endTime: String,
    val isDaytime: Boolean,
    val temperature: Int,
    val temperatureUnit: String,
    val probabilityOfPrecipitation: Int?,
    val windSpeed: String,
    val windDirection: String,
    val shortForecast: String,
    val detailedForecast: String,
    val icon: String,
) {
    fun isOver(nowMs: Long): Boolean = UtcTimestamp.parse(endTime)?.let { it <= nowMs } ?: false
}

@Serializable
data class Forecast(
    val gridId: String,
    val gridX: Int,
    val gridY: Int,
    val generatedAt: String?,
    val updateTime: String?,
    val periods: List<ForecastPeriod>,
    val cell: GeoPolygon? = null,
) {
    val grid: GridPoint get() = GridPoint(gridId, gridX, gridY)

    val current: ForecastPeriod? get() = periods.firstOrNull()

    fun remaining(nowMs: Long): List<ForecastPeriod> =
        periods.filterNot { it.isOver(nowMs) }.ifEmpty { periods.takeLast(1) }

    fun currentAt(nowMs: Long): ForecastPeriod? = remaining(nowMs).firstOrNull()

    fun upcomingAfter(nowMs: Long): List<ForecastPeriod> = remaining(nowMs).drop(1)
}

@Serializable
data class PointMetadata(
    val queryLatitude: Double,
    val queryLongitude: Double,
    val gridId: String,
    val gridX: Int,
    val gridY: Int,
    val city: String?,
    val state: String?,
    val timeZone: String?,
) {
    val grid: GridPoint get() = GridPoint(gridId, gridX, gridY)
    val query: GeoPoint get() = GeoPoint(queryLatitude, queryLongitude)
    val displayName: String
        get() = when {
            city != null && state != null -> "$city, $state"
            city != null -> city
            else -> grid.toString()
        }
}

@Serializable
data class LocationSources(
    val forecastOffice: String? = null,
    val radarStation: String? = null,
    val forecastZone: String? = null,
    val county: String? = null,
    val fireWeatherZone: String? = null,
    val forecastUrl: String? = null,
    val hourlyForecastUrl: String? = null,
    val gridDataUrl: String? = null,
    val observationStationsUrl: String? = null,
)

data class WeatherTile(
    val grid: GridPoint,
    val forecast: Forecast?,
    val isPrimary: Boolean,
    val distanceMeters: Double?,
)
