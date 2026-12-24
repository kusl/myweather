package com.kusl.myweather.data.cache

import com.kusl.myweather.core.Telemetry
import com.kusl.myweather.data.local.dao.CacheMaintenanceDao
import com.kusl.myweather.data.local.entity.CacheStats
import kotlinx.coroutines.flow.Flow

class CacheManager(private val dao: CacheMaintenanceDao) {
    val stats: Flow<CacheStats> = dao.observeStats()

    suspend fun clear() {
        dao.clearAll()
        Telemetry.i("Cache", "cleared by user")
    }
}
