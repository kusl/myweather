package com.kusl.myweather.data.remote

import com.kusl.myweather.domain.model.DataOrigin
import com.kusl.myweather.domain.model.Freshness
import retrofit2.Response

internal data class CacheMetadata(val freshness: Freshness, val expiresAtMs: Long?)

internal fun Response<*>.cacheMetadata(nowMs: Long): CacheMetadata {
    val headers = headers()
    val origin = when (headers[HttpCacheInterceptor.CACHE_HEADER]) {
        HttpCacheInterceptor.CACHE_STALE -> DataOrigin.Stale
        HttpCacheInterceptor.CACHE_HIT -> DataOrigin.Cache
        else -> DataOrigin.Network
    }
    return CacheMetadata(
        freshness = Freshness(origin, headers[HttpCacheInterceptor.RETRIEVED_AT_HEADER]?.toLongOrNull() ?: nowMs),
        expiresAtMs = headers[HttpCacheInterceptor.EXPIRES_AT_HEADER]?.toLongOrNull(),
    )
}
