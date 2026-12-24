package com.kusl.myweather.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.kusl.myweather.data.local.dao.CacheMaintenanceDao
import com.kusl.myweather.data.local.dao.ForecastCacheDao
import com.kusl.myweather.data.local.dao.HttpCacheDao
import com.kusl.myweather.data.local.dao.PointMetadataDao
import com.kusl.myweather.data.local.dao.SavedLocationDao
import com.kusl.myweather.data.local.entity.ForecastCacheEntity
import com.kusl.myweather.data.local.entity.HttpCacheEntity
import com.kusl.myweather.data.local.entity.PointMetadataEntity
import com.kusl.myweather.data.local.entity.SavedLocationEntity

@Database(
    entities = [
        PointMetadataEntity::class,
        ForecastCacheEntity::class,
        SavedLocationEntity::class,
        HttpCacheEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class WeatherDatabase : RoomDatabase() {
    abstract fun pointMetadataDao(): PointMetadataDao
    abstract fun forecastCacheDao(): ForecastCacheDao
    abstract fun savedLocationDao(): SavedLocationDao
    abstract fun httpCacheDao(): HttpCacheDao
    abstract fun cacheMaintenanceDao(): CacheMaintenanceDao

    companion object {
        const val NAME = "myweather.db"
    }
}
