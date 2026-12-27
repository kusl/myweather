package com.kusl.myweather.data.mapper

import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.core.GridPoint
import com.kusl.myweather.data.remote.WeatherJson
import com.kusl.myweather.data.remote.dto.AlertsResponseDto
import com.kusl.myweather.data.remote.dto.ForecastResponseDto
import com.kusl.myweather.data.remote.dto.ObservationResponseDto
import com.kusl.myweather.data.remote.dto.PointResponseDto
import com.kusl.myweather.data.remote.dto.StationsResponseDto
import com.kusl.myweather.domain.model.AlertSeverity
import com.kusl.myweather.domain.model.FeelsLike
import com.kusl.myweather.domain.model.FeelsLikeSource
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NwsMapperTest {

    private val json: Json = WeatherJson

    @Test
    fun `maps point response to metadata`() {
        val body = """
            {"properties":{"gridId":"AKQ","gridX":83,"gridY":61,
             "timeZone":"America/New_York",
             "relativeLocation":{"properties":{"city":"Norfolk","state":"VA"}}}}
        """.trimIndent()
        val dto = json.decodeFromString<PointResponseDto>(body)
        val meta = NwsMappers.toPointMetadata(GeoPoint(36.85, -76.28), dto)!!
        assertEquals("AKQ", meta.gridId)
        assertEquals(83, meta.gridX)
        assertEquals(61, meta.gridY)
        assertEquals("Norfolk, VA", meta.displayName)
        assertEquals("America/New_York", meta.timeZone)
    }

    @Test
    fun `point mapping returns null when grid identity missing`() {
        val dto = json.decodeFromString<PointResponseDto>("""{"properties":{"timeZone":"X"}}""")
        assertNull(NwsMappers.toPointMetadata(GeoPoint(0.0, 0.0), dto))
        assertNull(NwsMappers.toPointMetadata(GeoPoint(0.0, 0.0), null))
    }

    @Test
    fun `maps forecast periods and rounds precipitation`() {
        val body = """
            {"properties":{"generatedAt":"2026-06-19T12:00:00Z","updateTime":"2026-06-19T11:30:00Z",
             "periods":[
               {"number":1,"name":"This Afternoon","startTime":"2026-06-19T12:00:00-04:00",
                "endTime":"2026-06-19T18:00:00-04:00","isDaytime":true,"temperature":81,
                "temperatureUnit":"F","probabilityOfPrecipitation":{"unitCode":"wmoUnit:percent","value":36.4},
                "windSpeed":"7 mph","windDirection":"SW","icon":"https://x/y",
                "shortForecast":"Partly Sunny","detailedForecast":"Partly sunny, with a high near 81."}
             ]}}
        """.trimIndent()
        val dto = json.decodeFromString<ForecastResponseDto>(body)
        val forecast = NwsMappers.toForecast(GridPoint("AKQ", 83, 61), dto)!!
        assertEquals(1, forecast.periods.size)
        val p = forecast.current!!
        assertEquals("This Afternoon", p.name)
        assertEquals(81, p.temperature)
        assertEquals(36, p.probabilityOfPrecipitation)
        assertEquals("SW", p.windDirection)
    }

    private fun cellFrom(geometry: String) = NwsMappers.toCell(
        json.decodeFromString<ForecastResponseDto>("""{"type":"Feature","geometry":$geometry,"properties":{}}""").geometry,
    )

    @Test
    fun `the outline of a real square is read longitude first`() {
        val cell = cellFrom(
            """{"type":"Polygon","coordinates":[[[-71.1852,41.9459],[-71.1801,41.9674],[-71.209,41.9712],
               [-71.2141,41.9497],[-71.1852,41.9459]]]}""",
        )!!
        assertEquals(4, cell.corners.size)
        assertEquals(GeoPoint(41.9459, -71.1852), cell.corners.first())
        assertTrue(GeoPoint(41.967, -71.189) in cell)
        assertEquals(2_427.0, cell.sideMeters, 5.0)
    }

    @Test
    fun `anything that isn't a sensible square is no outline, and never an error`() {
        listOf(
            "null",
            """"somewhere"""",
            """{"type":"Point","coordinates":[-71.1,41.9]}""",
            """{"type":"Polygon"}""",
            """{"type":"Polygon","coordinates":[]}""",
            """{"type":"Polygon","coordinates":[[]]}""",
            """{"type":"Polygon","coordinates":[[["a","b"],["c","d"],["e","f"]]]}""",
            """{"type":"Polygon","coordinates":[[[-71.1,941.9],[-71.2,41.9],[-71.2,41.8]]]}""",
            """{"type":"Polygon","coordinates":[[[0,0],[0,2],[2,0],[2,2],[0,0]]]}""",
            """{"type":"Polygon","coordinates":[[[-71.20,41.9],[-71.18,41.9],[-71.16,41.9],[-71.20,41.9]]]}""",
        ).forEach { assertNull(it, cellFrom(it)) }
    }

    @Test
    fun `null probability stays null`() {
        val body = """
            {"properties":{"periods":[
               {"number":1,"name":"Tonight","startTime":"","endTime":"","isDaytime":false,
                "temperature":60,"temperatureUnit":"F","probabilityOfPrecipitation":{"value":null},
                "windSpeed":"5 mph","windDirection":"N","icon":"","shortForecast":"Clear",
                "detailedForecast":"Clear."}]}}
        """.trimIndent()
        val dto = json.decodeFromString<ForecastResponseDto>(body)
        val forecast = NwsMappers.toForecast(GridPoint("AKQ", 1, 1), dto)!!
        assertNull(forecast.current!!.probabilityOfPrecipitation)
    }

    @Test
    fun `ignores unknown keys`() {
        val body = """{"properties":{"gridId":"BOX","gridX":1,"gridY":2,"unknownThing":{"a":1},"extra":[1,2,3]}}"""
        val dto = json.decodeFromString<PointResponseDto>(body)
        assertEquals("BOX", NwsMappers.toPointMetadata(GeoPoint(42.0, -71.0), dto)!!.gridId)
    }

    private fun observation(properties: String) =
        NwsMappers.toObservation(json.decodeFromString<ObservationResponseDto>("""{"properties":{$properties}}"""), "KORF")

    @Test
    fun `observation keeps heat index and converts metric units`() {
        val mapped = observation(
            """
            "timestamp":"2026-06-19T17:15:00+00:00","textDescription":"Mostly Clear",
            "temperature":{"unitCode":"wmoUnit:degC","value":31.1},
            "dewpoint":{"unitCode":"wmoUnit:degC","value":22.2},
            "windSpeed":{"unitCode":"wmoUnit:km_h-1","value":14.76},
            "windDirection":{"unitCode":"wmoUnit:degree_(angle)","value":220},
            "windGust":{"unitCode":"wmoUnit:km_h-1","value":null},
            "barometricPressure":{"unitCode":"wmoUnit:Pa","value":101660},
            "visibility":{"unitCode":"wmoUnit:m","value":16093.44},
            "relativeHumidity":{"unitCode":"wmoUnit:percent","value":59.4},
            "windChill":{"unitCode":"wmoUnit:degC","value":null},
            "heatIndex":{"unitCode":"wmoUnit:degC","value":33.9}
            """.trimIndent(),
        )!!
        assertEquals(88.0, mapped.temperatureF!!, 0.05)
        assertEquals(93.0, mapped.heatIndexF!!, 0.05)
        assertNull(mapped.windChillF)
        assertEquals(FeelsLike(93.0, FeelsLikeSource.HeatIndex), mapped.feelsLike)
        assertEquals(9.2, mapped.windSpeedMph!!, 0.05)
        assertNull(mapped.windGustMph)
        assertEquals(30.02, mapped.pressureInHg!!, 0.005)
        assertEquals(10.0, mapped.visibilityMiles!!, 0.05)
        assertEquals(59, mapped.relativeHumidityPct)
        assertEquals(1_781_889_300_000L, mapped.observedAtMs)
    }

    @Test
    fun `observation keeps wind chill`() {
        val mapped = observation(
            """"temperature":{"unitCode":"wmoUnit:degC","value":-5},"windChill":{"unitCode":"wmoUnit:degC","value":-12.2}""",
        )!!
        assertEquals(23.0, mapped.temperatureF!!, 0.05)
        assertEquals(FeelsLike(10.0, FeelsLikeSource.WindChill), mapped.feelsLike)
    }

    @Test
    fun `sea level pressure fills in when the barometer is null`() {
        val mapped = observation(
            """"barometricPressure":{"unitCode":"wmoUnit:Pa","value":null},"seaLevelPressure":{"unitCode":"wmoUnit:Pa","value":101325}""",
        )!!
        assertEquals(29.92, mapped.pressureInHg!!, 0.005)
    }

    @Test
    fun `units that change on the wire are respected`() {
        val mapped = observation(
            """
            "temperature":{"unitCode":"wmoUnit:degF","value":70},
            "windSpeed":{"unitCode":"wmoUnit:m_s-1","value":10},
            "barometricPressure":{"unitCode":"wmoUnit:hPa","value":1016.6},
            "visibility":{"unitCode":"wmoUnit:km","value":16.09344}
            """.trimIndent(),
        )!!
        assertEquals(70.0, mapped.temperatureF!!, 0.0)
        assertEquals(22.4, mapped.windSpeedMph!!, 0.05)
        assertEquals(30.02, mapped.pressureInHg!!, 0.005)
        assertEquals(10.0, mapped.visibilityMiles!!, 0.05)
    }

    @Test
    fun `a station that reports nothing is no observation`() {
        assertNull(observation(""""timestamp":"2026-06-19T17:15:00+00:00","temperature":{"value":null}"""))
    }

    @Test
    fun `alerts keep their timing and context, word for word and worst first`() {
        val body = """
            {"features":[
              {"id":"a","properties":{"id":"urn:1","event":"Heat Advisory","severity":"Moderate","headline":"Heat",
               "description":"* WHAT...Hot.\n\n* WHERE...Norfolk.  ","instruction":"Drink water.\n",
               "sent":"2026-06-19T10:00:00-04:00","effective":"2026-06-19T10:05:00-04:00",
               "onset":"2026-06-19T12:00:00-04:00","expires":"2026-06-19T20:00:00-04:00",
               "ends":"2026-06-19T21:00:00-04:00","category":"Met","response":"Execute","messageType":"Update"}},
              {"id":"b","properties":{"id":"urn:2","event":"Tornado Warning","severity":"Extreme"}},
              {"id":"b","properties":{"id":"urn:2","event":"Tornado Warning","severity":"Extreme"}},
              {"id":"c","properties":{"severity":"Severe"}}
            ]}
        """.trimIndent()
        val alerts = NwsMappers.toAlerts(json.decodeFromString<AlertsResponseDto>(body))
        assertEquals(listOf("Tornado Warning", "Heat Advisory"), alerts.map { it.event })
        val heat = alerts.last()
        assertEquals("* WHAT...Hot.\n\n* WHERE...Norfolk.  ", heat.description)
        assertEquals("Drink water.\n", heat.instruction)
        assertEquals("2026-06-19T10:00:00-04:00", heat.sent)
        assertEquals("2026-06-19T10:05:00-04:00", heat.effective)
        assertEquals("Met", heat.category)
        assertEquals("Execute", heat.response)
        assertEquals("Update", heat.messageType)
        assertEquals("2026-06-19T12:00:00-04:00", heat.begins)
        assertEquals("2026-06-19T21:00:00-04:00", heat.finishes)
        assertEquals(AlertSeverity.Moderate, heat.level)
    }

    @Test
    fun `sources come from the point response`() {
        val dto = json.decodeFromString<PointResponseDto>(
            """{"properties":{"forecastOffice":"https://api.weather.gov/offices/AKQ","radarStation":"KAKQ","county":"https://api.weather.gov/zones/county/VAC710"}}""",
        )
        val sources = NwsMappers.toSources(dto.properties!!)
        assertEquals("KAKQ", sources.radarStation)
        assertEquals("https://api.weather.gov/offices/AKQ", sources.forecastOffice)
        assertNull(sources.forecastZone)
    }

    @Test
    fun `station ids come from the property or the link`() {
        val dto = json.decodeFromString<StationsResponseDto>(
            """{"features":[{"properties":{"stationIdentifier":"KORF"}},{"id":"https://api.weather.gov/stations/KNGU"},{}]}""",
        )
        assertEquals(listOf("KORF", "KNGU"), NwsMappers.stationIds(dto))
    }
}
