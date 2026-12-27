package com.kusl.myweather.testing

import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.core.GeoPolygon
import com.kusl.myweather.core.GridPoint
import com.kusl.myweather.domain.model.AlertCheck
import com.kusl.myweather.domain.model.AreaWeather
import com.kusl.myweather.domain.model.CurrentObservation
import com.kusl.myweather.domain.model.DataOrigin
import com.kusl.myweather.domain.model.Forecast
import com.kusl.myweather.domain.model.ForecastPeriod
import com.kusl.myweather.domain.model.Freshness
import com.kusl.myweather.domain.model.PointMetadata
import com.kusl.myweather.domain.model.WeatherAlert
import com.kusl.myweather.domain.model.WeatherTile

object Samples {
    val norfolk = GeoPoint(36.85, -76.28)
    val grid = GridPoint("AKQ", 83, 61)

    fun cell(square: GridPoint = grid): GeoPolygon {
        val west = norfolk.longitude + (square.gridX - grid.gridX - 0.5) * CELL_LONGITUDE
        val south = norfolk.latitude + (square.gridY - grid.gridY - 0.5) * CELL_LATITUDE
        return GeoPolygon(
            listOf(
                GeoPoint(south, west + CELL_LONGITUDE),
                GeoPoint(south + CELL_LATITUDE, west + CELL_LONGITUDE),
                GeoPoint(south + CELL_LATITUDE, west),
                GeoPoint(south, west),
            ),
        )
    }

    fun tile(square: GridPoint = grid, temperature: Int = 81, summary: String = "Sunny") = WeatherTile(
        grid = square,
        forecast = Forecast(
            gridId = square.gridId,
            gridX = square.gridX,
            gridY = square.gridY,
            generatedAt = null,
            updateTime = null,
            periods = listOf(period(temperature = temperature, shortForecast = summary)),
            cell = cell(square),
        ),
        isPrimary = square == grid,
        distanceMeters = null,
    )

    fun period(
        name: String = "This Afternoon",
        start: String = "",
        end: String = "",
        isDaytime: Boolean = true,
        temperature: Int = 81,
        shortForecast: String = "Sunny",
        icon: String = "",
        chance: Int? = 20,
    ) = ForecastPeriod(
        number = 1,
        name = name,
        startTime = start,
        endTime = end,
        isDaytime = isDaytime,
        temperature = temperature,
        temperatureUnit = "F",
        probabilityOfPrecipitation = chance,
        windSpeed = "7 mph",
        windDirection = "SW",
        shortForecast = shortForecast,
        detailedForecast = "$shortForecast.",
        icon = icon,
    )

    fun observation(
        timestamp: String? = "2026-06-19T17:15:00+00:00",
        text: String? = "Mostly Clear",
        temperatureF: Double? = 78.8,
        heatIndexF: Double? = null,
        windChillF: Double? = null,
    ) = CurrentObservation(
        timestamp = timestamp,
        textDescription = text,
        temperatureF = temperatureF,
        dewpointF = 64.0,
        relativeHumidityPct = 60,
        windSpeedMph = 8.0,
        windDirectionDeg = 225,
        windGustMph = null,
        pressureInHg = 30.02,
        visibilityMiles = 10.0,
        stationId = "KORF",
        windChillF = windChillF,
        heatIndexF = heatIndexF,
    )

    fun alert(
        id: String = "alert-1",
        severity: String = "Severe",
        onset: String? = null,
        effective: String? = null,
        expires: String? = null,
        ends: String? = null,
    ) = WeatherAlert(
        id = id,
        event = "Severe Thunderstorm Warning",
        severity = severity,
        urgency = "Immediate",
        certainty = "Observed",
        headline = "Severe Thunderstorm Warning for Norfolk",
        description = "* WHAT...60 mph wind gusts.\n\n* WHERE...Norfolk.",
        instruction = "For your protection move to an interior room.",
        areaDesc = "Norfolk, VA",
        onset = onset,
        expires = expires,
        ends = ends,
        senderName = "NWS Wakefield VA",
        effective = effective,
    )

    fun area(
        point: GeoPoint = norfolk,
        cell: GridPoint = grid,
        periods: List<ForecastPeriod> = listOf(period()),
        hourly: List<ForecastPeriod> = emptyList(),
        observation: CurrentObservation? = null,
        alerts: List<WeatherAlert> = emptyList(),
        origin: DataOrigin = DataOrigin.Network,
        retrievedAtMs: Long = 0L,
        alertCheck: AlertCheck = AlertCheck.Checked(Freshness(origin, retrievedAtMs)),
    ): AreaWeather {
        val forecast = Forecast(cell.gridId, cell.gridX, cell.gridY, null, null, periods, cell(cell))
        return AreaWeather(
            query = point,
            metadata = PointMetadata(
                point.latitude, point.longitude, cell.gridId, cell.gridX, cell.gridY,
                "Norfolk", "VA", "America/New_York",
            ),
            primary = forecast,
            tiles = listOf(WeatherTile(cell, forecast, isPrimary = true, distanceMeters = 0.0)),
            fromCache = origin == DataOrigin.Stale,
            alerts = alerts,
            hourly = hourly,
            observation = observation,
            freshness = Freshness(origin, retrievedAtMs),
            alertCheck = alertCheck,
        )
    }

    private const val CELL_LATITUDE = 0.0225
    private const val CELL_LONGITUDE = 0.0281
}
