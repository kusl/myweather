package com.kusl.myweather.data.mapper

import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.core.GeoPolygon
import com.kusl.myweather.core.GridPoint
import com.kusl.myweather.data.remote.dto.AlertsResponseDto
import com.kusl.myweather.data.remote.dto.ForecastResponseDto
import com.kusl.myweather.data.remote.dto.ObservationResponseDto
import com.kusl.myweather.data.remote.dto.PeriodDto
import com.kusl.myweather.data.remote.dto.PointPropertiesDto
import com.kusl.myweather.data.remote.dto.PointResponseDto
import com.kusl.myweather.data.remote.dto.QuantitativeValueDto
import com.kusl.myweather.data.remote.dto.StationsResponseDto
import com.kusl.myweather.domain.model.CurrentObservation
import com.kusl.myweather.domain.model.Forecast
import com.kusl.myweather.domain.model.ForecastPeriod
import com.kusl.myweather.domain.model.LocationSources
import com.kusl.myweather.domain.model.PointMetadata
import com.kusl.myweather.domain.model.WeatherAlert
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.pow
import kotlin.math.roundToInt

object NwsMappers {

    fun toPointMetadata(query: GeoPoint, dto: PointResponseDto?): PointMetadata? {
        val props = dto?.properties ?: return null
        val place = props.relativeLocation?.properties
        return PointMetadata(
            queryLatitude = query.latitude,
            queryLongitude = query.longitude,
            gridId = props.gridId ?: return null,
            gridX = props.gridX ?: return null,
            gridY = props.gridY ?: return null,
            city = place?.city,
            state = place?.state,
            timeZone = props.timeZone,
        )
    }

    fun toSources(p: PointPropertiesDto): LocationSources = LocationSources(
        forecastOffice = p.forecastOffice,
        radarStation = p.radarStation,
        forecastZone = p.forecastZone,
        county = p.county,
        fireWeatherZone = p.fireWeatherZone,
        forecastUrl = p.forecast,
        hourlyForecastUrl = p.forecastHourly,
        gridDataUrl = p.forecastGridData,
        observationStationsUrl = p.observationStations,
    )

    fun toForecast(grid: GridPoint, dto: ForecastResponseDto?): Forecast? {
        val props = dto?.properties ?: return null
        return Forecast(
            gridId = grid.gridId,
            gridX = grid.gridX,
            gridY = grid.gridY,
            generatedAt = props.generatedAt,
            updateTime = props.updateTime,
            periods = props.periods.orEmpty().map { it.toDomain() },
            cell = toCell(dto.geometry),
        )
    }

    fun toCell(geometry: JsonElement?): GeoPolygon? {
        val shape = geometry as? JsonObject ?: return null
        if ((shape["type"] as? JsonPrimitive)?.contentOrNull != "Polygon") return null
        val ring = (shape["coordinates"] as? JsonArray)?.firstOrNull() as? JsonArray ?: return null
        val corners = ring.map { toPoint(it) ?: return null }
        return GeoPolygon.cellOrNull(corners)
    }

    private fun toPoint(position: JsonElement): GeoPoint? {
        val numbers = (position as? JsonArray)?.map { (it as? JsonPrimitive)?.doubleOrNull ?: return null }
        if (numbers == null || numbers.size < 2) return null
        val (longitude, latitude) = numbers
        return if (GeoPoint.isValid(latitude, longitude)) GeoPoint(latitude, longitude) else null
    }

    fun toAlerts(dto: AlertsResponseDto?): List<WeatherAlert> =
        dto?.features.orEmpty().mapNotNull { feature ->
            val p = feature.properties ?: return@mapNotNull null
            val event = p.event ?: return@mapNotNull null
            WeatherAlert(
                id = p.id ?: feature.id ?: event,
                event = event,
                severity = p.severity ?: UNKNOWN,
                urgency = p.urgency ?: UNKNOWN,
                certainty = p.certainty ?: UNKNOWN,
                headline = p.headline,
                description = p.description.orEmpty(),
                instruction = p.instruction,
                areaDesc = p.areaDesc,
                onset = p.onset,
                expires = p.expires,
                ends = p.ends,
                senderName = p.senderName,
                sent = p.sent,
                effective = p.effective,
                category = p.category,
                response = p.response,
                messageType = p.messageType,
            )
        }.distinctBy { it.id }.sortedBy { WeatherAlert.severityRank(it.severity) }

    fun stationIds(dto: StationsResponseDto?): List<String> =
        dto?.features.orEmpty().mapNotNull { feature ->
            feature.properties?.stationIdentifier?.takeIf { it.isNotBlank() }
                ?: feature.id?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        }

    fun toObservation(dto: ObservationResponseDto?, stationId: String?): CurrentObservation? {
        val p = dto?.properties ?: return null
        val observation = CurrentObservation(
            timestamp = p.timestamp,
            textDescription = p.textDescription?.takeIf { it.isNotBlank() },
            temperatureF = toFahrenheit(p.temperature)?.round(1),
            dewpointF = toFahrenheit(p.dewpoint)?.round(1),
            relativeHumidityPct = p.relativeHumidity?.value?.roundToInt()?.coerceIn(0, 100),
            windSpeedMph = toMph(p.windSpeed)?.round(1),
            windDirectionDeg = p.windDirection?.value?.roundToInt(),
            windGustMph = toMph(p.windGust)?.round(1),
            pressureInHg = (toInchesOfMercury(p.barometricPressure) ?: toInchesOfMercury(p.seaLevelPressure))?.round(2),
            visibilityMiles = toMiles(p.visibility)?.round(1),
            stationId = stationId,
            windChillF = toFahrenheit(p.windChill)?.round(1),
            heatIndexF = toFahrenheit(p.heatIndex)?.round(1),
        )
        return observation.takeUnless { it.isEmpty }
    }

    private fun toFahrenheit(q: QuantitativeValueDto?): Double? {
        val value = q?.value ?: return null
        return if (q.unitCode.orEmpty().contains("degF", ignoreCase = true)) value else value * 9.0 / 5.0 + 32.0
    }

    private fun toMph(q: QuantitativeValueDto?): Double? {
        val value = q?.value ?: return null
        val unit = q.unitCode.orEmpty()
        return when {
            unit.contains("mph", ignoreCase = true) || unit.contains("mi_h", ignoreCase = true) -> value
            unit.contains("m_s-1", ignoreCase = true) && !unit.contains("km", ignoreCase = true) -> value * MPH_PER_MPS
            else -> value * MPH_PER_KMH
        }
    }

    private fun toInchesOfMercury(q: QuantitativeValueDto?): Double? {
        val value = q?.value ?: return null
        val unit = q.unitCode.orEmpty()
        return when {
            unit.contains("inHg", ignoreCase = true) -> value
            unit.contains("hPa", ignoreCase = true) || unit.contains("mbar", ignoreCase = true) -> value / HPA_PER_INHG
            else -> value / (HPA_PER_INHG * 100)
        }
    }

    private fun toMiles(q: QuantitativeValueDto?): Double? {
        val value = q?.value ?: return null
        val unit = q.unitCode.orEmpty()
        return when {
            unit.contains("km", ignoreCase = true) -> value / KM_PER_MILE
            unit.contains("mile", ignoreCase = true) -> value
            else -> value / (KM_PER_MILE * 1000)
        }
    }

    private fun Double.round(decimals: Int): Double {
        val factor = 10.0.pow(decimals)
        return (this * factor).roundToInt() / factor
    }

    private fun PeriodDto.toDomain(): ForecastPeriod = ForecastPeriod(
        number = number,
        name = name.orEmpty(),
        startTime = startTime.orEmpty(),
        endTime = endTime.orEmpty(),
        isDaytime = isDaytime,
        temperature = temperature,
        temperatureUnit = temperatureUnit ?: "F",
        probabilityOfPrecipitation = probabilityOfPrecipitation?.value?.roundToInt(),
        windSpeed = windSpeed.orEmpty(),
        windDirection = windDirection.orEmpty(),
        shortForecast = shortForecast.orEmpty(),
        detailedForecast = detailedForecast.orEmpty(),
        icon = icon.orEmpty(),
    )

    private const val UNKNOWN = "Unknown"
    private const val MPH_PER_MPS = 2.236_936_292
    private const val MPH_PER_KMH = 0.621_371_192
    private const val HPA_PER_INHG = 33.863_886_667
    private const val KM_PER_MILE = 1.609_344
}
