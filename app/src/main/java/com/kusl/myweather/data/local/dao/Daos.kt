package com.kusl.myweather.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.kusl.myweather.data.local.entity.CacheStats
import com.kusl.myweather.data.local.entity.ForecastCacheEntity
import com.kusl.myweather.data.local.entity.HttpCacheEntity
import com.kusl.myweather.data.local.entity.PointMetadataEntity
import com.kusl.myweather.data.local.entity.SavedLocationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PointMetadataDao {
    @Query("SELECT * FROM point_metadata WHERE cacheKey = :key LIMIT 1")
    suspend fun getByKey(key: String): PointMetadataEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PointMetadataEntity)

    @Query("DELETE FROM point_metadata WHERE expiresAtEpochMs < :cutoffEpochMs")
    suspend fun deleteExpiredBefore(cutoffEpochMs: Long)
}

@Dao
interface ForecastCacheDao {
    @Query("SELECT * FROM forecast_cache WHERE gridKey = :key LIMIT 1")
    suspend fun getByKey(key: String): ForecastCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ForecastCacheEntity)

    @Query("DELETE FROM forecast_cache WHERE expiresAtEpochMs < :cutoffEpochMs")
    suspend fun deleteExpiredBefore(cutoffEpochMs: Long)
}

@Dao
interface HttpCacheDao {
    @Query("SELECT * FROM http_cache WHERE cacheKey = :key LIMIT 1")
    fun getByKey(key: String): HttpCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsert(entity: HttpCacheEntity)

    @Query("DELETE FROM http_cache WHERE expiresAtEpochMs < :cutoffEpochMs")
    fun deleteExpiredBefore(cutoffEpochMs: Long)

    @Query("DELETE FROM http_cache")
    fun clear()
}

@Dao
interface CacheMaintenanceDao {
    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM point_metadata) +
            (SELECT COUNT(*) FROM forecast_cache) +
            (SELECT COUNT(*) FROM http_cache) AS entries,
            (SELECT COALESCE(SUM(LENGTH(payloadJson)), 0) FROM forecast_cache) +
            (SELECT COALESCE(SUM(LENGTH(body)), 0) FROM http_cache) AS approxBytes
        """,
    )
    fun observeStats(): Flow<CacheStats>

    @Query("DELETE FROM point_metadata")
    suspend fun clearPointMetadata()

    @Query("DELETE FROM forecast_cache")
    suspend fun clearForecasts()

    @Query("DELETE FROM http_cache")
    suspend fun clearHttp()

    @Transaction
    suspend fun clearAll() {
        clearPointMetadata()
        clearForecasts()
        clearHttp()
    }
}

@Dao
interface SavedLocationDao {
    @Query("SELECT * FROM saved_location ORDER BY createdAtEpochMs ASC, id ASC")
    fun observeAll(): Flow<List<SavedLocationEntity>>

    @Query("SELECT * FROM saved_location ORDER BY createdAtEpochMs ASC, id ASC")
    suspend fun getAllOnce(): List<SavedLocationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SavedLocationEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIfAbsent(entities: List<SavedLocationEntity>): List<Long>

    @Query("DELETE FROM saved_location WHERE id = :id")
    suspend fun deleteById(id: Long)
}
