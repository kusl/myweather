package com.kusl.myweather.domain.model

import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.core.Sky
import com.kusl.myweather.core.UnitFormatter
import com.kusl.myweather.core.WeatherConditions

enum class DataOrigin { Network, Cache, Stale }

data class Freshness(val origin: DataOrigin, val retrievedAtMs: Long) {
    val isStale: Boolean get() = origin == DataOrigin.Stale
}

sealed interface AlertCheck {
    data object NotChecked : AlertCheck
    data class Checked(val freshness: Freshness) : AlertCheck
    data object Failed : AlertCheck
}

data class AreaWeather(
    val query: GeoPoint,
    val metadata: PointMetadata,
    val primary: Forecast,
    val tiles: List<WeatherTile>,
    val fromCache: Boolean,
    val alerts: List<WeatherAlert> = emptyList(),
    val hourly: List<ForecastPeriod> = emptyList(),
    val observation: CurrentObservation? = null,
    val sources: LocationSources? = null,
    val freshness: Freshness = Freshness(if (fromCache) DataOrigin.Stale else DataOrigin.Network, 0L),
    val alertCheck: AlertCheck = AlertCheck.NotChecked,
) {
    fun hourlyFrom(nowMs: Long): List<ForecastPeriod> =
        hourly.filterNot { it.isOver(nowMs) }.take(HOURS_SHOWN)

    fun reading(nowMs: Long): CurrentReading? {
        val period = primary.currentAt(nowMs) ?: return null
        val hour = hourlyFrom(nowMs).firstOrNull()
        val outlook = hour ?: period
        val measured = observation?.takeIf { it.isRecent(nowMs) }
        val measuredTemperature = measured?.temperatureF
        val summary = outlook.shortForecast.ifBlank { period.shortForecast }
        if (measured != null && measuredTemperature != null) {
            val observed = measured.textDescription ?: summary
            return CurrentReading(
                temperatureF = measuredTemperature,
                source = ReadingSource.Observed,
                summary = observed,
                sky = WeatherConditions.sky(observed, outlook.icon, outlook.isDaytime),
                period = period,
                feelsLike = measured.feelsLike,
            )
        }
        return CurrentReading(
            temperatureF = outlook.temperatureF,
            source = if (hour != null) ReadingSource.HourlyForecast else ReadingSource.PeriodForecast,
            summary = summary,
            sky = WeatherConditions.sky(summary, outlook.icon, outlook.isDaytime),
            period = period,
            feelsLike = measured?.feelsLike,
        )
    }

    fun range(nowMs: Long): DayRange {
        val next = primary.remaining(nowMs).take(2)
        return DayRange(
            highF = next.firstOrNull()?.takeIf { it.isDaytime }?.temperatureF,
            lowF = next.firstOrNull { !it.isDaytime }?.temperatureF,
        )
    }

    private companion object {
        const val HOURS_SHOWN = 24
    }
}

enum class ReadingSource { Observed, HourlyForecast, PeriodForecast }

data class CurrentReading(
    val temperatureF: Double,
    val source: ReadingSource,
    val summary: String,
    val sky: Sky,
    val period: ForecastPeriod,
    val feelsLike: FeelsLike?,
)

data class DayRange(val highF: Double?, val lowF: Double?)

data class CachedSummary(val temperatureF: Double, val sky: Sky, val summary: String, val retrievedAtMs: Long)

val ForecastPeriod.temperatureF: Double
    get() = UnitFormatter.toFahrenheit(temperature.toDouble(), temperatureUnit)

val ForecastPeriod.sky: Sky
    get() = WeatherConditions.sky(shortForecast, icon, isDaytime)
