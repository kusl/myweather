package com.kusl.myweather.data

import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.core.GridMath
import com.kusl.myweather.core.GridPoint
import com.kusl.myweather.core.SystemTimeSource
import com.kusl.myweather.core.Telemetry
import com.kusl.myweather.core.TimeSource
import com.kusl.myweather.core.attempt
import com.kusl.myweather.data.local.dao.ForecastCacheDao
import com.kusl.myweather.data.local.dao.PointMetadataDao
import com.kusl.myweather.data.local.entity.ForecastCacheEntity
import com.kusl.myweather.data.local.entity.PointMetadataEntity
import com.kusl.myweather.data.mapper.NwsMappers
import com.kusl.myweather.data.remote.NwsApi
import com.kusl.myweather.data.remote.WeatherJson
import com.kusl.myweather.data.remote.cacheMetadata
import com.kusl.myweather.domain.AreaWeatherResult
import com.kusl.myweather.domain.WeatherRepository
import com.kusl.myweather.domain.model.AlertCheck
import com.kusl.myweather.domain.model.AreaWeather
import com.kusl.myweather.domain.model.CachedSummary
import com.kusl.myweather.domain.model.CurrentObservation
import com.kusl.myweather.domain.model.DataOrigin
import com.kusl.myweather.domain.model.Forecast
import com.kusl.myweather.domain.model.ForecastPeriod
import com.kusl.myweather.domain.model.Freshness
import com.kusl.myweather.domain.model.LocationSources
import com.kusl.myweather.domain.model.PointMetadata
import com.kusl.myweather.domain.model.WeatherAlert
import com.kusl.myweather.domain.model.WeatherTile
import com.kusl.myweather.domain.model.sky
import com.kusl.myweather.domain.model.temperatureF
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import retrofit2.Response
import kotlin.math.sqrt

class WeatherRepositoryImpl(
    private val api: NwsApi,
    private val pointDao: PointMetadataDao,
    private val forecastDao: ForecastCacheDao,
    private val time: TimeSource = SystemTimeSource,
) : WeatherRepository {

    override suspend fun getAreaWeather(point: GeoPoint, radius: Int, forceRefresh: Boolean): AreaWeatherResult {
        val coord = point.rounded()
        Telemetry.i(TAG, "area for ${coord.toApiString()} r=$radius force=$forceRefresh")
        return when (val resolved = resolveMetadata(coord)) {
            MetadataResult.NoCoverage -> AreaWeatherResult.NoCoverage
            MetadataResult.Unavailable ->
                AreaWeatherResult.Unavailable("Couldn't reach the weather service. Check your connection and try again.")
            is MetadataResult.Resolved -> assemble(
                center = resolved.metadata.grid,
                radius = radius,
                metadataFor = { resolved.metadata },
                forceRefresh = forceRefresh,
                supplementary = { gatherSupplementary(resolved.metadata.grid, coord, forceRefresh) },
                sources = resolved.sources,
            )
        }
    }

    override suspend fun getAreaWeatherForGrid(
        center: GridPoint,
        radius: Int,
        label: String?,
        timeZone: String?,
        forceRefresh: Boolean,
    ): AreaWeatherResult {
        Telemetry.i(TAG, "recenter on $center r=$radius")
        return assemble(
            center = center,
            radius = radius,
            metadataFor = { forecast ->
                val middle = forecast.cell?.center
                PointMetadata(
                    queryLatitude = middle?.latitude ?: 0.0,
                    queryLongitude = middle?.longitude ?: 0.0,
                    gridId = center.gridId,
                    gridX = center.gridX,
                    gridY = center.gridY,
                    city = label,
                    state = null,
                    timeZone = timeZone,
                )
            },
            forceRefresh = forceRefresh,
            supplementary = { Supplementary() },
            sources = null,
        )
    }

    override suspend fun cachedArea(point: GeoPoint, radius: Int): AreaWeather? {
        val row = pointDao.getByKey(point.toCacheKey()) ?: return null
        val metadata = row.toDomain()
        val primary = forecastDao.getByKey(metadata.grid.toString()) ?: return null
        val forecast = primary.decode() ?: return null
        val neighbors = GridMath.surrounding(metadata.grid, radius).mapNotNull { grid ->
            forecastDao.getByKey(grid.toString())?.decode()?.let { neighborTile(metadata.grid, grid, it) }
        }
        return AreaWeather(
            query = metadata.query,
            metadata = metadata,
            primary = forecast,
            tiles = listOf(primaryTile(metadata.grid, forecast)) + neighbors.sortedBy { it.distanceMeters },
            fromCache = false,
            sources = row.decodeSources(),
            freshness = Freshness(DataOrigin.Cache, primary.retrievedAtEpochMs),
        )
    }

    override suspend fun cachedSummary(point: GeoPoint): CachedSummary? {
        val row = pointDao.getByKey(point.toCacheKey()) ?: return null
        val cached = forecastDao.getByKey(row.toDomain().grid.toString()) ?: return null
        val period = cached.decode()?.currentAt(time.nowMs()) ?: return null
        return CachedSummary(period.temperatureF, period.sky, period.shortForecast, cached.retrievedAtEpochMs)
    }

    private suspend fun assemble(
        center: GridPoint,
        radius: Int,
        metadataFor: (Forecast) -> PointMetadata,
        forceRefresh: Boolean,
        supplementary: suspend () -> Supplementary,
        sources: LocationSources?,
    ): AreaWeatherResult = coroutineScope {
        val primary = when (val result = fetchForecast(center, forceRefresh)) {
            is ForecastResult.Loaded -> result
            ForecastResult.Unavailable -> return@coroutineScope AreaWeatherResult.Unavailable(
                "The forecast didn't load. Check your connection and try again.",
            )
        }
        val permits = Semaphore(NEIGHBOR_CONCURRENCY)
        val neighbors = GridMath.surrounding(center, radius).map { grid ->
            async {
                val result = permits.withPermit { fetchForecast(grid, forceRefresh = false) }
                (result as? ForecastResult.Loaded)?.let { neighborTile(center, grid, it.forecast) }
            }
        }
        val extras = supplementary()
        val tiles = neighbors.awaitAll().filterNotNull().sortedBy { it.distanceMeters }

        attempt {
            val cutoff = time.nowMs() - STALE_RETENTION_MS
            forecastDao.deleteExpiredBefore(cutoff)
            pointDao.deleteExpiredBefore(cutoff)
        }.onFailure { Telemetry.w(TAG, "prune failed: ${it.message}") }

        val all = listOf(primaryTile(center, primary.forecast)) + tiles
        val metadata = metadataFor(primary.forecast)
        Telemetry.i(
            TAG,
            "assembled $center tiles=${all.size} outlines=${all.count { it.forecast?.cell != null }} " +
                "origin=${primary.freshness.origin} " +
                "alerts=${extras.alerts.size} hourly=${extras.hourly.size} obs=${extras.observation != null}",
        )
        AreaWeatherResult.Success(
            AreaWeather(
                query = metadata.query,
                metadata = metadata,
                primary = primary.forecast,
                tiles = all,
                fromCache = primary.freshness.isStale,
                alerts = extras.alerts,
                hourly = extras.hourly,
                observation = extras.observation,
                sources = sources,
                freshness = primary.freshness,
                alertCheck = extras.alertCheck,
            ),
        )
    }

    private fun primaryTile(grid: GridPoint, forecast: Forecast) =
        WeatherTile(grid = grid, forecast = forecast, isPrimary = true, distanceMeters = 0.0)

    private fun neighborTile(center: GridPoint, grid: GridPoint, forecast: Forecast) =
        WeatherTile(grid = grid, forecast = forecast, isPrimary = false, distanceMeters = approxMeters(center, grid))

    private data class Supplementary(
        val alerts: List<WeatherAlert> = emptyList(),
        val alertCheck: AlertCheck = AlertCheck.NotChecked,
        val hourly: List<ForecastPeriod> = emptyList(),
        val observation: CurrentObservation? = null,
    )

    private suspend fun gatherSupplementary(
        center: GridPoint,
        point: GeoPoint,
        forceRefresh: Boolean,
    ): Supplementary = coroutineScope {
        val coords = "${center.gridX},${center.gridY}"
        val refresh = refreshFlag(forceRefresh)
        val alerts = async { fetchAlerts(point, refresh) }
        val hourly = async { fetchHourly(center, coords, refresh) }
        val observation = async { fetchObservation(center, coords, refresh) }
        val (activeAlerts, alertCheck) = alerts.await()
        Supplementary(activeAlerts, alertCheck, hourly.await(), observation.await())
    }

    private suspend fun fetchAlerts(point: GeoPoint, refresh: String?): Pair<List<WeatherAlert>, AlertCheck> =
        attempt {
            val response = api.getActiveAlerts(point.toApiString(), refresh)
            if (response.isSuccessful) {
                val freshness = response.cacheMetadata(time.nowMs()).freshness
                NwsMappers.toAlerts(response.body()) to AlertCheck.Checked(freshness)
            } else {
                Telemetry.w(TAG, "alerts returned HTTP ${response.code()}")
                emptyList<WeatherAlert>() to AlertCheck.Failed
            }
        }.getOrElse {
            Telemetry.w(TAG, "alerts failed: ${it.message}")
            emptyList<WeatherAlert>() to AlertCheck.Failed
        }

    private suspend fun fetchHourly(center: GridPoint, coords: String, refresh: String?): List<ForecastPeriod> =
        attempt {
            val response = api.getForecastHourly(center.gridId, coords, refresh)
            if (response.isSuccessful) {
                NwsMappers.toForecast(center, response.body())?.periods?.take(HOURLY_LIMIT).orEmpty()
            } else {
                emptyList()
            }
        }.getOrElse {
            Telemetry.w(TAG, "hourly failed: ${it.message}")
            emptyList()
        }

    private suspend fun fetchObservation(center: GridPoint, coords: String, refresh: String?): CurrentObservation? =
        attempt {
            val stations = api.getObservationStations(center.gridId, coords)
            if (!stations.isSuccessful) return null
            var partial: CurrentObservation? = null
            for (station in NwsMappers.stationIds(stations.body()).take(STATIONS_TO_TRY)) {
                val response = api.getLatestObservation(station, refresh)
                val observation = if (response.isSuccessful) NwsMappers.toObservation(response.body(), station) else null
                if (observation?.temperatureF != null) return observation
                partial = partial ?: observation
            }
            partial
        }.getOrElse {
            Telemetry.w(TAG, "observation failed: ${it.message}")
            null
        }

    private sealed interface MetadataResult {
        data class Resolved(val metadata: PointMetadata, val sources: LocationSources?) : MetadataResult
        data object NoCoverage : MetadataResult
        data object Unavailable : MetadataResult
    }

    private suspend fun resolveMetadata(coord: GeoPoint): MetadataResult {
        val key = coord.toCacheKey()
        val now = time.nowMs()
        val cached = pointDao.getByKey(key)
        val fallback = cached?.let { MetadataResult.Resolved(it.toDomain(), it.decodeSources()) }
        if (fallback != null && now < cached.expiresAtEpochMs) return fallback

        val response = attempt { api.getPoint(coord.toApiString()) }.getOrNull()
            ?: return fallback ?: MetadataResult.Unavailable
        if (response.code() == 404) return fallback ?: MetadataResult.NoCoverage
        if (!response.isSuccessful) return fallback ?: MetadataResult.Unavailable

        val properties = response.body()?.properties
        val metadata = NwsMappers.toPointMetadata(coord, response.body())
            ?: return fallback ?: MetadataResult.NoCoverage
        val sources = properties?.let(NwsMappers::toSources)
        val freshness = response.cacheMetadata(now).freshness
        if (!freshness.isStale) {
            pointDao.upsert(metadata.toEntity(key, sources, freshness.retrievedAtMs, now + METADATA_TTL_MS))
        }
        return MetadataResult.Resolved(metadata, sources)
    }

    private sealed interface ForecastResult {
        data class Loaded(val forecast: Forecast, val freshness: Freshness) : ForecastResult
        data object Unavailable : ForecastResult
    }

    private suspend fun fetchForecast(grid: GridPoint, forceRefresh: Boolean): ForecastResult {
        val key = grid.toString()
        val now = time.nowMs()
        val cached = forecastDao.getByKey(key)
        val cachedForecast = cached?.decode()
        val hasOutline = cachedForecast?.cell != null
        if (cached != null && cachedForecast != null && hasOutline && !forceRefresh && now < cached.expiresAtEpochMs) {
            return ForecastResult.Loaded(cachedForecast, Freshness(DataOrigin.Cache, cached.retrievedAtEpochMs))
        }
        val fallback = if (cached != null && cachedForecast != null) {
            ForecastResult.Loaded(cachedForecast, Freshness(DataOrigin.Stale, cached.retrievedAtEpochMs))
        } else {
            ForecastResult.Unavailable
        }

        val response = attempt {
            api.getForecast(
                office = grid.gridId,
                coords = "${grid.gridX},${grid.gridY}",
                ifNoneMatch = cached?.etag?.takeIf { hasOutline },
                refresh = refreshFlag(forceRefresh),
            )
        }.getOrNull() ?: return fallback

        val metadata = response.cacheMetadata(now)
        if (metadata.freshness.isStale) {
            return fallback as? ForecastResult.Loaded
                ?: NwsMappers.toForecast(grid, response.body())?.let { ForecastResult.Loaded(it, metadata.freshness) }
                ?: ForecastResult.Unavailable
        }
        val expiresAt = metadata.expiresAtMs ?: (now + computeTtlMs(response))
        val etag = response.headers()["ETag"]

        if (response.code() == 304 && cached != null && cachedForecast != null) {
            forecastDao.upsert(
                cached.copy(
                    etag = etag ?: cached.etag,
                    retrievedAtEpochMs = metadata.freshness.retrievedAtMs,
                    expiresAtEpochMs = expiresAt,
                ),
            )
            return ForecastResult.Loaded(cachedForecast, metadata.freshness)
        }
        if (!response.isSuccessful) {
            if (response.code() != 404) Telemetry.w(TAG, "forecast for $grid returned HTTP ${response.code()}")
            return fallback
        }
        val forecast = NwsMappers.toForecast(grid, response.body()) ?: return fallback
        forecastDao.upsert(
            ForecastCacheEntity(
                gridKey = key,
                gridId = grid.gridId,
                gridX = grid.gridX,
                gridY = grid.gridY,
                payloadJson = WeatherJson.encodeToString(Forecast.serializer(), forecast),
                etag = etag,
                retrievedAtEpochMs = metadata.freshness.retrievedAtMs,
                expiresAtEpochMs = expiresAt,
            ),
        )
        return ForecastResult.Loaded(forecast, metadata.freshness)
    }

    private fun computeTtlMs(response: Response<*>): Long {
        val maxAgeMs = parseMaxAgeSeconds(response.headers()["Cache-Control"])
            ?.coerceAtMost(MAX_FORECAST_TTL_MS)
            ?.times(1000L)
            ?.takeIf { it > 0 }
        return (maxAgeMs ?: DEFAULT_FORECAST_TTL_MS).coerceAtMost(MAX_FORECAST_TTL_MS)
    }

    private fun refreshFlag(forceRefresh: Boolean): String? = if (forceRefresh) "1" else null

    companion object {
        private const val TAG = "WeatherRepository"
        private const val NOMINAL_CELL_METERS = 2_500.0
        private const val NEIGHBOR_CONCURRENCY = 4
        private const val HOURLY_LIMIT = 48
        private const val STATIONS_TO_TRY = 3
        private const val STALE_RETENTION_MS = 7L * 24 * 60 * 60 * 1000

        const val METADATA_TTL_MS = 30L * 24 * 60 * 60 * 1000
        const val DEFAULT_FORECAST_TTL_MS = 30L * 60 * 1000
        const val MAX_FORECAST_TTL_MS = 6L * 60 * 60 * 1000

        private val MAX_AGE_REGEX = Regex("""max-age\s*=\s*(\d+)""", RegexOption.IGNORE_CASE)

        fun parseMaxAgeSeconds(cacheControl: String?): Long? =
            cacheControl?.let { MAX_AGE_REGEX.find(it)?.groupValues?.getOrNull(1)?.toLongOrNull() }

        fun approxMeters(origin: GridPoint, cell: GridPoint): Double {
            val dx = (cell.gridX - origin.gridX).toDouble()
            val dy = (cell.gridY - origin.gridY).toDouble()
            return sqrt(dx * dx + dy * dy) * NOMINAL_CELL_METERS
        }
    }
}

private fun PointMetadataEntity.toDomain() = PointMetadata(
    queryLatitude = queryLatitude,
    queryLongitude = queryLongitude,
    gridId = gridId,
    gridX = gridX,
    gridY = gridY,
    city = city,
    state = state,
    timeZone = timeZone,
)

private fun PointMetadata.toEntity(key: String, sources: LocationSources?, retrievedAt: Long, expiresAt: Long) =
    PointMetadataEntity(
        cacheKey = key,
        queryLatitude = queryLatitude,
        queryLongitude = queryLongitude,
        gridId = gridId,
        gridX = gridX,
        gridY = gridY,
        city = city,
        state = state,
        timeZone = timeZone,
        retrievedAtEpochMs = retrievedAt,
        expiresAtEpochMs = expiresAt,
        sourcesJson = sources?.let { WeatherJson.encodeToString(LocationSources.serializer(), it) },
    )

private fun PointMetadataEntity.decodeSources(): LocationSources? = sourcesJson?.let { json ->
    attempt { WeatherJson.decodeFromString(LocationSources.serializer(), json) }.getOrNull()
}

private fun ForecastCacheEntity.decode(): Forecast? =
    attempt { WeatherJson.decodeFromString(Forecast.serializer(), payloadJson) }.getOrNull()
