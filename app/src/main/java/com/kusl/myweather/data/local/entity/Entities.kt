package com.kusl.myweather.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "point_metadata")
data class PointMetadataEntity(
    @PrimaryKey val cacheKey: String,
    val queryLatitude: Double,
    val queryLongitude: Double,
    val gridId: String,
    val gridX: Int,
    val gridY: Int,
    val city: String?,
    val state: String?,
    val timeZone: String?,
    val retrievedAtEpochMs: Long,
    val expiresAtEpochMs: Long,
    val sourcesJson: String? = null,
)

@Entity(tableName = "forecast_cache")
data class ForecastCacheEntity(
    @PrimaryKey val gridKey: String,
    val gridId: String,
    val gridX: Int,
    val gridY: Int,
    val payloadJson: String,
    val etag: String?,
    val retrievedAtEpochMs: Long,
    val expiresAtEpochMs: Long,
)

@Entity(tableName = "saved_location", indices = [Index(value = ["uid"], unique = true)])
data class SavedLocationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uid: String,
    val label: String,
    val latitude: Double,
    val longitude: Double,
    val createdAtEpochMs: Long,
)

@Entity(tableName = "http_cache")
data class HttpCacheEntity(
    @PrimaryKey val cacheKey: String,
    val url: String,
    val method: String,
    val statusCode: Int,
    val statusMessage: String,
    val contentType: String?,
    val body: String,
    val etag: String?,
    val retrievedAtEpochMs: Long,
    val expiresAtEpochMs: Long,
)

data class CacheStats(val entries: Int = 0, val approxBytes: Long = 0L)
