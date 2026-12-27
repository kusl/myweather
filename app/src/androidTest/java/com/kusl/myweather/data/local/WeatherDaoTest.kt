package com.kusl.myweather.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kusl.myweather.data.local.entity.CacheStats
import com.kusl.myweather.data.local.entity.ForecastCacheEntity
import com.kusl.myweather.data.local.entity.HttpCacheEntity
import com.kusl.myweather.data.local.entity.PointMetadataEntity
import com.kusl.myweather.data.local.entity.SavedLocationEntity
import com.kusl.myweather.data.remote.WeatherJson
import com.kusl.myweather.domain.model.LocationSources
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WeatherDaoTest {

    private lateinit var db: WeatherDatabase

    @Before
    fun create() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            WeatherDatabase::class.java,
        ).allowMainThreadQueries().build()
    }

    @After
    fun close() = db.close()

    private val forecast = ForecastCacheEntity(
        gridKey = "AKQ/83,61",
        gridId = "AKQ",
        gridX = 83,
        gridY = 61,
        payloadJson = "{}",
        etag = "v1",
        retrievedAtEpochMs = 0,
        expiresAtEpochMs = 100,
    )

    private val point = PointMetadataEntity(
        cacheKey = "36.8500,-76.2800",
        queryLatitude = 36.85,
        queryLongitude = -76.28,
        gridId = "AKQ",
        gridX = 83,
        gridY = 61,
        city = "Norfolk",
        state = "VA",
        timeZone = "America/New_York",
        retrievedAtEpochMs = 0,
        expiresAtEpochMs = 1,
    )

    private val response = HttpCacheEntity(
        cacheKey = "GET https://api.weather.gov/points/36.85,-76.28",
        url = "https://api.weather.gov/points/36.85,-76.28",
        method = "GET",
        statusCode = 200,
        statusMessage = "",
        contentType = "application/geo+json",
        body = "{\"a\":1}",
        etag = "\"v1\"",
        retrievedAtEpochMs = 0,
        expiresAtEpochMs = 100,
    )

    private fun saved(uid: String, label: String, createdAt: Long) = SavedLocationEntity(
        uid = uid,
        label = label,
        latitude = 36.85,
        longitude = -76.28,
        createdAtEpochMs = createdAt,
    )

    @Test
    fun forecastUpsertReplacesAndDeleteExpiredWorks() = runBlocking {
        val dao = db.forecastCacheDao()
        dao.upsert(forecast)
        dao.upsert(forecast.copy(etag = "v2", expiresAtEpochMs = 5_000))
        assertEquals("v2", dao.getByKey("AKQ/83,61")!!.etag)

        dao.deleteExpiredBefore(1_000)
        assertEquals("v2", dao.getByKey("AKQ/83,61")!!.etag)
        dao.deleteExpiredBefore(10_000)
        assertNull(dao.getByKey("AKQ/83,61"))
    }

    @Test
    fun pointMetadataRoundTrips() = runBlocking {
        val dao = db.pointMetadataDao()
        dao.upsert(point)
        assertEquals(point, dao.getByKey(point.cacheKey))
        assertNull(dao.getByKey("nope"))
    }

    @Test
    fun oldPointsArePruned() = runBlocking {
        val dao = db.pointMetadataDao()
        dao.upsert(point)
        dao.upsert(point.copy(cacheKey = "42.3600,-71.0600", expiresAtEpochMs = 5_000))
        dao.deleteExpiredBefore(1_000)
        assertNull(dao.getByKey(point.cacheKey))
        assertEquals("42.3600,-71.0600", dao.getByKey("42.3600,-71.0600")!!.cacheKey)
    }

    @Test
    fun locationSourcesPersistWithTheirPoint() = runBlocking {
        val dao = db.pointMetadataDao()
        val sources = LocationSources(forecastOffice = "https://api.weather.gov/offices/AKQ", radarStation = "KAKQ")
        dao.upsert(point.copy(sourcesJson = WeatherJson.encodeToString(LocationSources.serializer(), sources)))
        val stored = dao.getByKey(point.cacheKey)!!.sourcesJson!!
        assertEquals(sources, WeatherJson.decodeFromString(LocationSources.serializer(), stored))
    }

    @Test
    fun httpCacheReplacesPrunesAndClears() {
        val dao = db.httpCacheDao()
        dao.upsert(response)
        assertEquals(response, dao.getByKey(response.cacheKey))

        dao.upsert(response.copy(body = "{\"a\":2}", etag = null, contentType = null, expiresAtEpochMs = 5_000))
        assertEquals("{\"a\":2}", dao.getByKey(response.cacheKey)!!.body)
        assertNull(dao.getByKey(response.cacheKey)!!.etag)

        dao.deleteExpiredBefore(1_000)
        assertEquals(200, dao.getByKey(response.cacheKey)!!.statusCode)
        dao.deleteExpiredBefore(10_000)
        assertNull(dao.getByKey(response.cacheKey))

        dao.upsert(response)
        dao.clear()
        assertNull(dao.getByKey(response.cacheKey))
    }

    @Test
    fun savedLocationsObserveInsertAndDeleteInOrder() = runBlocking {
        val dao = db.savedLocationDao()
        val second = dao.insert(saved("b", "Cabin", createdAt = 2))
        dao.insert(saved("a", "Home", createdAt = 1))
        assertEquals(listOf("Home", "Cabin"), dao.observeAll().first().map { it.label })
        dao.deleteById(second)
        assertEquals(listOf("Home"), dao.getAllOnce().map { it.label })
    }

    @Test
    fun insertingAKnownUidIsIgnoredAndLeavesTheRowAlone() = runBlocking {
        val dao = db.savedLocationDao()
        dao.insert(saved("a", "Home", createdAt = 1))
        val ids = dao.insertAllIfAbsent(listOf(saved("a", "Renamed", 1), saved("b", "Cabin", 2), saved("b", "Again", 3)))
        assertEquals(listOf(true, false, true), ids.map { it == -1L })
        assertEquals(listOf("Home", "Cabin"), dao.getAllOnce().map { it.label })
    }

    @Test
    fun clearingTheCacheKeepsSavedLocations() = runBlocking {
        val maintenance = db.cacheMaintenanceDao()
        assertEquals(CacheStats(0, 0), maintenance.observeStats().first())

        db.pointMetadataDao().upsert(point)
        db.forecastCacheDao().upsert(forecast)
        db.httpCacheDao().upsert(response)
        db.savedLocationDao().insert(saved("a", "Home", createdAt = 1))
        assertEquals(CacheStats(3, 9), maintenance.observeStats().first())

        maintenance.clearAll()
        assertEquals(CacheStats(0, 0), maintenance.observeStats().first())
        assertEquals(1, db.savedLocationDao().getAllOnce().size)
    }
}
