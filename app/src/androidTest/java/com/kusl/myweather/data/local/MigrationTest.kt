package com.kusl.myweather.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kusl.myweather.core.Uuid7
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun removeLeftovers() {
        context.deleteDatabase(NAME)
    }

    @After
    fun tidy() {
        context.deleteDatabase(NAME)
    }

    private fun existing(version: Int, fill: SQLiteDatabase.() -> Unit) {
        context.openOrCreateDatabase(NAME, Context.MODE_PRIVATE, null).use { db ->
            VERSION_1_TABLES.forEach(db::execSQL)
            if (version >= 2) db.execSQL(MigrationSql.CREATE_HTTP_CACHE)
            db.fill()
            db.version = version
        }
    }

    private fun SQLiteDatabase.saveLocation(id: Long, label: String, createdAt: Long) = execSQL(
        "INSERT INTO saved_location (id, label, latitude, longitude, createdAtEpochMs) VALUES (?, ?, ?, ?, ?)",
        arrayOf<Any>(id, label, 36.85, -76.28, createdAt),
    )

    private fun open(): WeatherDatabase =
        Room.databaseBuilder(context, WeatherDatabase::class.java, NAME).addMigrations(*Migrations.ALL).build()

    @Test
    fun savedLocationsSurviveAndGainOrderedIds() = runBlocking {
        existing(version = 2) {
            saveLocation(id = 7, label = "Home", createdAt = 2_000)
            saveLocation(id = 3, label = "Cabin", createdAt = 1_000)
            saveLocation(id = 9, label = "Beach", createdAt = 2_000)
        }
        val db = open()
        val rows = db.savedLocationDao().getAllOnce()
        db.close()

        assertEquals(listOf("Cabin", "Home", "Beach"), rows.map { it.label })
        assertEquals(listOf(3L, 7L, 9L), rows.map { it.id })
        assertEquals(listOf(1_000L, 2_000L, 2_000L), rows.map { it.createdAtEpochMs })
        val ids = rows.map { Uuid7.parse(it.uid)!! }
        assertEquals(ids.sorted(), ids)
        assertEquals(listOf(1_000L, 2_000L, 2_000L), ids.map { it.epochMs })
    }

    @Test
    fun oldWeatherIsDroppedSoItIsFetchedAgain() = runBlocking {
        existing(version = 2) {
            execSQL("INSERT INTO forecast_cache VALUES ('AKQ/83,61', 'AKQ', 83, 61, '{}', NULL, 1, 9999999999999)")
            execSQL(
                "INSERT INTO point_metadata VALUES " +
                    "('36.8500,-76.2800', 36.85, -76.28, 'AKQ', 83, 61, 'Norfolk', 'VA', 'America/New_York', 1, 9999999999999)",
            )
        }
        val db = open()
        val point = db.pointMetadataDao().getByKey("36.8500,-76.2800")!!
        val forecast = db.forecastCacheDao().getByKey("AKQ/83,61")
        db.close()

        assertNull(forecast)
        assertEquals("Norfolk", point.city)
        assertEquals(0L, point.expiresAtEpochMs)
        assertNull(point.sourcesJson)
    }

    @Test
    fun theFirstReleaseUpgradesToo() = runBlocking {
        existing(version = 1) { saveLocation(id = 1, label = "Home", createdAt = 1_000) }
        val db = open()
        val labels = db.savedLocationDao().getAllOnce().map { it.label }
        db.close()
        assertEquals(listOf("Home"), labels)
    }

    private companion object {
        const val NAME = "migration-test.db"
        val VERSION_1_TABLES = listOf(
            "CREATE TABLE IF NOT EXISTS `point_metadata` (`cacheKey` TEXT NOT NULL, `queryLatitude` REAL NOT NULL, " +
                "`queryLongitude` REAL NOT NULL, `gridId` TEXT NOT NULL, `gridX` INTEGER NOT NULL, " +
                "`gridY` INTEGER NOT NULL, `city` TEXT, `state` TEXT, `timeZone` TEXT, " +
                "`retrievedAtEpochMs` INTEGER NOT NULL, `expiresAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`cacheKey`))",
            "CREATE TABLE IF NOT EXISTS `forecast_cache` (`gridKey` TEXT NOT NULL, `gridId` TEXT NOT NULL, " +
                "`gridX` INTEGER NOT NULL, `gridY` INTEGER NOT NULL, `payloadJson` TEXT NOT NULL, `etag` TEXT, " +
                "`retrievedAtEpochMs` INTEGER NOT NULL, `expiresAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`gridKey`))",
            "CREATE TABLE IF NOT EXISTS `saved_location` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`label` TEXT NOT NULL, `latitude` REAL NOT NULL, `longitude` REAL NOT NULL, " +
                "`createdAtEpochMs` INTEGER NOT NULL)",
        )
    }
}
