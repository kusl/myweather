package com.kusl.myweather.data

import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.core.GridMath
import com.kusl.myweather.core.GridPoint
import com.kusl.myweather.data.local.dao.ForecastCacheDao
import com.kusl.myweather.data.local.dao.PointMetadataDao
import com.kusl.myweather.data.local.entity.ForecastCacheEntity
import com.kusl.myweather.data.local.entity.PointMetadataEntity
import com.kusl.myweather.data.remote.HttpCacheInterceptor
import com.kusl.myweather.data.remote.NwsApi
import com.kusl.myweather.data.remote.WeatherJson
import com.kusl.myweather.data.remote.dto.AlertFeatureDto
import com.kusl.myweather.data.remote.dto.AlertPropertiesDto
import com.kusl.myweather.data.remote.dto.AlertsResponseDto
import com.kusl.myweather.data.remote.dto.ForecastPropertiesDto
import com.kusl.myweather.data.remote.dto.ForecastResponseDto
import com.kusl.myweather.data.remote.dto.ObservationPropertiesDto
import com.kusl.myweather.data.remote.dto.ObservationResponseDto
import com.kusl.myweather.data.remote.dto.PeriodDto
import com.kusl.myweather.data.remote.dto.PointPropertiesDto
import com.kusl.myweather.data.remote.dto.PointResponseDto
import com.kusl.myweather.data.remote.dto.QuantitativeValueDto
import com.kusl.myweather.data.remote.dto.RelativeLocationDto
import com.kusl.myweather.data.remote.dto.RelativeLocationPropertiesDto
import com.kusl.myweather.data.remote.dto.StationFeatureDto
import com.kusl.myweather.data.remote.dto.StationPropertiesDto
import com.kusl.myweather.data.remote.dto.StationsResponseDto
import com.kusl.myweather.domain.AreaWeatherResult
import com.kusl.myweather.domain.model.AlertCheck
import com.kusl.myweather.domain.model.AreaWeather
import com.kusl.myweather.domain.model.DataOrigin
import com.kusl.myweather.domain.model.Forecast
import com.kusl.myweather.domain.model.Freshness
import com.kusl.myweather.testing.MutableTimeSource
import com.kusl.myweather.testing.Samples
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.Headers
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response as RawResponse
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.io.IOException

class WeatherRepositoryTest {

    private val query = Samples.norfolk
    private val primaryGrid = Samples.grid
    private val api = FakeNwsApi()
    private val pointDao = FakePointMetadataDao()
    private val forecastDao = FakeForecastCacheDao()
    private val time = MutableTimeSource(1_781_889_300_000L)
    private val repo = WeatherRepositoryImpl(api, pointDao, forecastDao, time)

    private suspend fun load(radius: Int = 1, force: Boolean = false): AreaWeather =
        (repo.getAreaWeather(query, radius, force) as AreaWeatherResult.Success).area

    @Test
    fun `cold load fetches, caches, and assembles a 3x3 tile matrix`() = runTest {
        val area = load()
        assertEquals("Norfolk, VA", area.metadata.displayName)
        assertEquals(primaryGrid, area.primary.grid)
        assertFalse(area.fromCache)
        assertEquals(Freshness(DataOrigin.Network, time.now), area.freshness)
        assertEquals(9, area.tiles.size)
        assertTrue(area.tiles.first().isPrimary)
        assertEquals(1, area.tiles.count { it.isPrimary })
        assertNotNull(pointDao.getByKey(query.toCacheKey()))
        assertEquals(9, forecastDao.store.size)
    }

    @Test
    fun `fresh cache is served with no network calls`() = runTest {
        primeMetadata()
        primeNeighborhood(expiresInMs = 60_000)
        api.throwOnPoint = true
        api.throwOnForecast = true

        val area = load()
        assertFalse(area.fromCache)
        assertEquals(DataOrigin.Cache, area.freshness.origin)
        assertEquals(0, api.pointCallCount)
        assertTrue(api.forecastCalls.isEmpty())
    }

    @Test
    fun `every square arrives with its outline and keeps it on disk`() = runTest {
        val area = load()
        assertEquals(Samples.cell(), area.primary.cell)
        assertTrue(area.tiles.all { it.forecast?.cell == Samples.cell(it.grid) })
        assertEquals(Samples.cell(), repo.cachedArea(query, 1)!!.primary.cell)
    }

    @Test
    fun `a forecast saved before outlines existed is fetched whole, even while fresh`() = runTest {
        primeMetadata()
        primeNeighborhood(expiresInMs = HOUR)
        primeForecast(primaryGrid, expiresInMs = HOUR, etag = "v1", temp = 60, hasOutline = false)
        assertEquals(Samples.cell(), load().primary.cell)
        assertEquals(ForecastCall("83,61", ifNoneMatch = null, refresh = null), api.forecastCalls.single())
    }

    @Test
    fun `a forecast without an outline still works offline`() = runTest {
        primeMetadata()
        primeForecast(primaryGrid, expiresInMs = HOUR, etag = "v1", temp = 60, hasOutline = false)
        api.throwOnForecast = true
        val area = load()
        assertNull(area.primary.cell)
        assertEquals(60, area.primary.current!!.temperature)
    }

    @Test
    fun `places looked up long ago are forgotten`() = runTest {
        load()
        time.advanceBy(WeatherRepositoryImpl.METADATA_TTL_MS + 8 * 24 * HOUR)
        repo.getAreaWeather(GeoPoint(42.36, -71.06), radius = 1)
        assertNull(pointDao.getByKey(query.toCacheKey()))
        assertNotNull(pointDao.getByKey("42.3600,-71.0600"))
    }

    @Test
    fun `sources survive a cache hit and an offline start`() = runTest {
        val first = load().sources
        assertEquals("KAKQ", first!!.radarStation)
        api.throwOnPoint = true
        assertEquals(first, load().sources)
        assertEquals(1, api.pointCallCount)

        time.advanceBy(WeatherRepositoryImpl.METADATA_TTL_MS + 1)
        assertEquals(first, load().sources)
        assertEquals(2, api.pointCallCount)
    }

    @Test
    fun `stale cache is served with its true age when the network is down`() = runTest {
        val retrievedAt = time.now - 3 * HOUR
        primeMetadata(expiresInMs = -1)
        primeNeighborhood(expiresInMs = -1, temp = 55, retrievedAt = retrievedAt)
        api.throwOnPoint = true
        api.throwOnForecast = true

        val area = load()
        assertTrue(area.fromCache)
        assertEquals(Freshness(DataOrigin.Stale, retrievedAt), area.freshness)
        assertEquals(55, area.primary.current!!.temperature)
    }

    @Test
    fun `an old copy replayed by the http layer is never saved as new`() = runTest {
        val retrievedAt = time.now - 3 * HOUR
        api.forecastResponder = {
            Response.success(
                forecastDto(61),
                Headers.headersOf(
                    HttpCacheInterceptor.CACHE_HEADER, HttpCacheInterceptor.CACHE_STALE,
                    HttpCacheInterceptor.RETRIEVED_AT_HEADER, retrievedAt.toString(),
                ),
            )
        }
        val area = load()
        assertTrue(area.fromCache)
        assertEquals(Freshness(DataOrigin.Stale, retrievedAt), area.freshness)
        assertTrue(forecastDao.store.isEmpty())
    }

    @Test
    fun `network down with empty cache reports unavailable`() = runTest {
        api.throwOnPoint = true
        assertTrue(repo.getAreaWeather(query, radius = 1) is AreaWeatherResult.Unavailable)
    }

    @Test
    fun `cancellation is not mistaken for a network failure`() = runTest {
        primeMetadata()
        primeNeighborhood(expiresInMs = -1)
        api.forecastResponder = { throw CancellationException("left the screen") }
        val outcome = runCatching { repo.getAreaWeather(query, radius = 1) }
        assertTrue(outcome.exceptionOrNull() is CancellationException)
    }

    @Test
    fun `point 404 with no cache reports no coverage`() = runTest {
        api.pointResponder = { Response.error(404, "".toResponseBody(null)) }
        assertEquals(AreaWeatherResult.NoCoverage, repo.getAreaWeather(query, radius = 1))
    }

    @Test
    fun `expired forecast triggers a conditional request with the stored ETag`() = runTest {
        primeMetadata()
        primeForecast(primaryGrid, expiresInMs = -1, etag = "v1", temp = 60)
        load()
        assertEquals("v1", api.forecastCalls.first { it.coords == "83,61" }.ifNoneMatch)
        assertEquals("v2", forecastDao.getByKey(primaryGrid.toString())!!.etag)
    }

    @Test
    fun `refresh asks again even when the copy is fresh`() = runTest {
        primeMetadata()
        primeNeighborhood(expiresInMs = HOUR, temp = 60)
        val area = load(force = true)
        assertEquals(75, area.primary.current!!.temperature)
        assertEquals(DataOrigin.Network, area.freshness.origin)
        assertEquals(listOf("83,61"), api.forecastCalls.map { it.coords })
        assertEquals("1", api.forecastCalls.single().refresh)
    }

    @Test
    fun `a 304 renews the saved forecast`() = runTest {
        primeMetadata()
        primeNeighborhood(expiresInMs = -1, temp = 60, retrievedAt = time.now - HOUR)
        api.forecastResponder = { notModified() }
        val area = load()
        assertEquals(60, area.primary.current!!.temperature)
        assertEquals(Freshness(DataOrigin.Network, time.now), area.freshness)
        assertTrue(forecastDao.getByKey(primaryGrid.toString())!!.expiresAtEpochMs > time.now)
    }

    @Test
    fun `forecast ttl is clamped to the maximum`() = runTest {
        api.forecastResponder = {
            Response.success(
                forecastDto(72),
                Headers.headersOf("Cache-Control", "public, max-age=99999999", "ETag", "v2"),
            )
        }
        load()
        val entry = forecastDao.getByKey(primaryGrid.toString())!!
        assertEquals(WeatherRepositoryImpl.MAX_FORECAST_TTL_MS, entry.expiresAtEpochMs - time.now)
    }

    @Test
    fun `forecast ttl falls back to default without cache-control`() = runTest {
        api.forecastResponder = { Response.success(forecastDto(72), Headers.headersOf("ETag", "v2")) }
        load()
        val entry = forecastDao.getByKey(primaryGrid.toString())!!
        assertEquals(WeatherRepositoryImpl.DEFAULT_FORECAST_TTL_MS, entry.expiresAtEpochMs - time.now)
    }

    @Test
    fun `recenter on a grid assembles the matrix without a points lookup`() = runTest {
        val center = GridPoint("AKQ", 84, 61)
        val result = repo.getAreaWeatherForGrid(center, 1, "Selected grid cell", "America/New_York")
        val area = (result as AreaWeatherResult.Success).area
        assertEquals(center, area.primary.grid)
        assertEquals(center, area.tiles.first { it.isPrimary }.grid)
        assertEquals(9, area.tiles.size)
        assertEquals(0, api.pointCallCount)
        assertEquals(0, api.alertsCallCount)
        assertEquals(AlertCheck.NotChecked, area.alertCheck)
        assertEquals("Selected grid cell", area.metadata.displayName)
        assertEquals("America/New_York", area.metadata.timeZone)
        assertTrue(area.query in Samples.cell(center))
    }

    @Test
    fun `active alerts are fetched and propagated for the primary location`() = runTest {
        api.alertsResponder = {
            Response.success(
                AlertsResponseDto(
                    listOf(
                        AlertFeatureDto(
                            id = "urn:oid:tornado-1",
                            properties = AlertPropertiesDto(
                                id = "urn:oid:tornado-1",
                                event = "Tornado Warning",
                                severity = "Extreme",
                                description = "A tornado was spotted near Norfolk.",
                                instruction = "Take shelter now.",
                            ),
                        ),
                    ),
                ),
            )
        }
        val area = load()
        val alert = area.alerts.single()
        assertEquals("Tornado Warning", alert.event)
        assertEquals("A tornado was spotted near Norfolk.", alert.description)
        assertEquals("Take shelter now.", alert.instruction)
        assertEquals(AlertCheck.Checked(Freshness(DataOrigin.Network, time.now)), area.alertCheck)
        assertEquals(1, api.alertsCallCount)
    }

    @Test
    fun `a failed alert check is not reported as no alerts`() = runTest {
        api.alertsResponder = { throw IOException("offline") }
        assertEquals(AlertCheck.Failed, load().alertCheck)
        api.alertsResponder = { Response.error(500, "".toResponseBody(null)) }
        assertEquals(AlertCheck.Failed, load().alertCheck)
    }

    @Test
    fun `the next station is tried when the nearest has no temperature`() = runTest {
        api.stations = listOf("KAAA", "KBBB", "KCCC")
        api.observations = mapOf(
            "KAAA" to ObservationPropertiesDto(textDescription = "Clear"),
            "KBBB" to ObservationPropertiesDto(temperature = QuantitativeValueDto("wmoUnit:degC", 20.0)),
        )
        val observation = load().observation!!
        assertEquals("KBBB", observation.stationId)
        assertEquals(68.0, observation.temperatureF!!, 0.0)
        assertEquals(listOf("KAAA", "KBBB"), api.stationCalls)
    }

    @Test
    fun `cached area is assembled from disk alone`() = runTest {
        assertNull(repo.cachedArea(query, 1))
        load()
        val calls = api.forecastCalls.size
        time.advanceBy(24 * HOUR)
        val area = repo.cachedArea(query, 1)!!
        assertEquals(9, area.tiles.size)
        assertEquals("KAKQ", area.sources!!.radarStation)
        assertEquals(time.now - 24 * HOUR, area.freshness.retrievedAtMs)
        assertEquals(calls, api.forecastCalls.size)
    }

    @Test
    fun `cached summary needs no network`() = runTest {
        assertNull(repo.cachedSummary(query))
        load()
        val summary = repo.cachedSummary(query)!!
        assertEquals(75.0, summary.temperatureF, 0.0)
        assertEquals("Clear", summary.summary)
        assertEquals(time.now, summary.retrievedAtMs)
    }

    private fun primeMetadata(expiresInMs: Long = 30L * 24 * HOUR) {
        pointDao.store[query.toCacheKey()] = PointMetadataEntity(
            cacheKey = query.toCacheKey(),
            queryLatitude = query.latitude,
            queryLongitude = query.longitude,
            gridId = primaryGrid.gridId,
            gridX = primaryGrid.gridX,
            gridY = primaryGrid.gridY,
            city = "Norfolk",
            state = "VA",
            timeZone = "America/New_York",
            retrievedAtEpochMs = time.now,
            expiresAtEpochMs = time.now + expiresInMs,
        )
    }

    private fun primeNeighborhood(expiresInMs: Long, temp: Int = 70, retrievedAt: Long = time.now) =
        (listOf(primaryGrid) + GridMath.surrounding(primaryGrid, 1)).forEach {
            primeForecast(it, expiresInMs, "v1", temp, retrievedAt)
        }

    private fun primeForecast(
        grid: GridPoint,
        expiresInMs: Long,
        etag: String?,
        temp: Int,
        retrievedAt: Long = time.now,
        hasOutline: Boolean = true,
    ) {
        val forecast = Forecast(
            gridId = grid.gridId,
            gridX = grid.gridX,
            gridY = grid.gridY,
            generatedAt = null,
            updateTime = null,
            periods = listOf(Samples.period(temperature = temp)),
            cell = if (hasOutline) Samples.cell(grid) else null,
        )
        forecastDao.store[grid.toString()] = ForecastCacheEntity(
            gridKey = grid.toString(),
            gridId = grid.gridId,
            gridX = grid.gridX,
            gridY = grid.gridY,
            payloadJson = WeatherJson.encodeToString(Forecast.serializer(), forecast),
            etag = etag,
            retrievedAtEpochMs = retrievedAt,
            expiresAtEpochMs = time.now + expiresInMs,
        )
    }

    private companion object {
        const val HOUR = 3_600_000L
    }
}

private fun pointDto() = PointResponseDto(
    PointPropertiesDto(
        gridId = "AKQ",
        gridX = 83,
        gridY = 61,
        timeZone = "America/New_York",
        radarStation = "KAKQ",
        relativeLocation = RelativeLocationDto(RelativeLocationPropertiesDto("Norfolk", "VA")),
    ),
)

private fun geometryOf(coords: String): JsonElement {
    val (x, y) = coords.split(",").map(String::toInt)
    val corners = Samples.cell(Samples.grid.copy(gridX = x, gridY = y)).corners
    return buildJsonObject {
        put("type", "Polygon")
        putJsonArray("coordinates") {
            addJsonArray {
                (corners + corners.first()).forEach { corner ->
                    addJsonArray {
                        add(corner.longitude)
                        add(corner.latitude)
                    }
                }
            }
        }
    }
}

private fun forecastDto(temp: Int) = ForecastResponseDto(
    ForecastPropertiesDto(
        generatedAt = "2026-06-19T12:00:00Z",
        updateTime = "2026-06-19T11:30:00Z",
        periods = listOf(
            PeriodDto(
                number = 1,
                name = "This Afternoon",
                temperature = temp,
                temperatureUnit = "F",
                windSpeed = "5 mph",
                windDirection = "N",
                shortForecast = "Clear",
                detailedForecast = "Clear.",
            ),
        ),
    ),
)

private fun <T> notModified(): Response<T> = Response.error(
    "".toResponseBody(null),
    RawResponse.Builder()
        .request(Request.Builder().url("https://api.weather.gov/").build())
        .protocol(Protocol.HTTP_1_1)
        .code(304)
        .message("Not Modified")
        .build(),
)

private data class ForecastCall(val coords: String, val ifNoneMatch: String?, val refresh: String?)

private class FakeNwsApi : NwsApi {
    var throwOnPoint = false
    var throwOnForecast = false
    var pointCallCount = 0
    var alertsCallCount = 0
    val forecastCalls = mutableListOf<ForecastCall>()
    val stationCalls = mutableListOf<String>()
    var stations = emptyList<String>()
    var observations = emptyMap<String, ObservationPropertiesDto>()

    var pointResponder: () -> Response<PointResponseDto> = { Response.success(pointDto()) }
    var forecastResponder: () -> Response<ForecastResponseDto> = {
        Response.success(forecastDto(75), Headers.headersOf("Cache-Control", "max-age=1800", "ETag", "v2"))
    }
    var alertsResponder: () -> Response<AlertsResponseDto> = { Response.success(AlertsResponseDto(emptyList())) }

    override suspend fun getPoint(point: String): Response<PointResponseDto> {
        pointCallCount++
        if (throwOnPoint) throw IOException("offline")
        return pointResponder()
    }

    override suspend fun getForecast(
        office: String,
        coords: String,
        ifNoneMatch: String?,
        refresh: String?,
    ): Response<ForecastResponseDto> {
        forecastCalls += ForecastCall(coords, ifNoneMatch, refresh)
        if (throwOnForecast) throw IOException("offline")
        val response = forecastResponder()
        val body = response.body() ?: return response
        return Response.success(body.copy(geometry = geometryOf(coords)), response.headers())
    }

    override suspend fun getActiveAlerts(point: String, refresh: String?): Response<AlertsResponseDto> {
        alertsCallCount++
        return alertsResponder()
    }

    override suspend fun getForecastHourly(
        office: String,
        coords: String,
        refresh: String?,
    ): Response<ForecastResponseDto> = Response.success(ForecastResponseDto(null))

    override suspend fun getObservationStations(office: String, coords: String): Response<StationsResponseDto> =
        Response.success(StationsResponseDto(stations.map { StationFeatureDto(properties = StationPropertiesDto(it)) }))

    override suspend fun getLatestObservation(stationId: String, refresh: String?): Response<ObservationResponseDto> {
        stationCalls += stationId
        return Response.success(ObservationResponseDto(observations[stationId]))
    }
}

private class FakePointMetadataDao : PointMetadataDao {
    val store = mutableMapOf<String, PointMetadataEntity>()
    override suspend fun getByKey(key: String) = store[key]
    override suspend fun upsert(entity: PointMetadataEntity) {
        store[entity.cacheKey] = entity
    }
    override suspend fun deleteExpiredBefore(cutoffEpochMs: Long) {
        store.values.removeAll { it.expiresAtEpochMs < cutoffEpochMs }
    }
}

private class FakeForecastCacheDao : ForecastCacheDao {
    val store = mutableMapOf<String, ForecastCacheEntity>()
    override suspend fun getByKey(key: String) = store[key]
    override suspend fun upsert(entity: ForecastCacheEntity) {
        store[entity.gridKey] = entity
    }
    override suspend fun deleteExpiredBefore(cutoffEpochMs: Long) {
        store.values.removeAll { it.expiresAtEpochMs < cutoffEpochMs }
    }
}
