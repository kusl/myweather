package com.kusl.myweather.data.remote

import com.kusl.myweather.core.SystemTimeSource
import com.kusl.myweather.core.Telemetry
import com.kusl.myweather.core.TimeSource
import com.kusl.myweather.data.local.dao.HttpCacheDao
import com.kusl.myweather.data.local.entity.HttpCacheEntity
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class HttpCacheInterceptor(
    private val cacheDao: HttpCacheDao,
    private val time: TimeSource = SystemTimeSource,
) : Interceptor {

    private val callsSincePrune = AtomicInteger(0)
    private val backoffUntil = ConcurrentHashMap<String, Long>()

    override fun intercept(chain: Interceptor.Chain): Response {
        val incoming = chain.request()
        val forced = incoming.header(REFRESH_HEADER) != null
        val request = if (forced) incoming.newBuilder().removeHeader(REFRESH_HEADER).build() else incoming
        if (!request.method.equals("GET", ignoreCase = true)) return chain.proceed(request)

        maybePrune()

        val key = cacheKey(request.method, request.url.toString())
        val now = time.nowMs()
        val cached = runCatching { cacheDao.getByKey(key) }.getOrNull()

        if (cached != null && canReplay(cached, forced, now)) {
            Telemetry.d(TAG, "HIT ${request.url} (code=${cached.statusCode})")
            return cached.toResponse(request, CACHE_HIT)
        }
        if (cached != null && cached.isGood && now < (backoffUntil[key] ?: 0L)) {
            Telemetry.d(TAG, "backing off; STALE ${request.url}")
            return cached.toResponse(request, CACHE_STALE)
        }

        val callerIsConditional = request.header(IF_NONE_MATCH) != null
        val etag = cached?.takeIf { it.isGood }?.etag
        val outbound = if (etag != null && !callerIsConditional) {
            request.newBuilder().header(IF_NONE_MATCH, etag).build()
        } else {
            request
        }

        val response = try {
            chain.proceed(outbound)
        } catch (offline: IOException) {
            if (cached == null || !cached.isGood) throw offline
            Telemetry.w(TAG, "network failed; STALE ${request.url}")
            return cached.toResponse(request, CACHE_STALE)
        }

        return when {
            response.code == 304 && cached != null && cached.isGood ->
                renew(cached, response, request, callerIsConditional, now)
            response.code == 304 -> response
            !response.isSuccessful && cached != null && cached.isGood -> keepGood(cached, response, request, key, now)
            else -> store(response, request, key, now)
        }
    }

    private fun canReplay(cached: HttpCacheEntity, forced: Boolean, now: Long): Boolean {
        val fresh = now >= cached.retrievedAtEpochMs && now < cached.expiresAtEpochMs
        if (!fresh) return false
        return !forced || !cached.isGood || now - cached.retrievedAtEpochMs < FORCE_FLOOR_MS
    }

    private fun renew(
        cached: HttpCacheEntity,
        response: Response,
        request: Request,
        callerIsConditional: Boolean,
        now: Long,
    ): Response {
        backoffUntil.remove(cached.cacheKey)
        val renewed = cached.copy(
            etag = response.header("ETag") ?: cached.etag,
            retrievedAtEpochMs = now,
            expiresAtEpochMs = now + ttlMsFor(request, response),
        )
        bestEffort { cacheDao.upsert(renewed) }
        if (callerIsConditional) {
            return response.newBuilder()
                .header(CACHE_HEADER, CACHE_REVALIDATED)
                .header(RETRIEVED_AT_HEADER, now.toString())
                .header(EXPIRES_AT_HEADER, renewed.expiresAtEpochMs.toString())
                .build()
        }
        response.close()
        return renewed.toResponse(request, CACHE_REVALIDATED)
    }

    private fun keepGood(
        cached: HttpCacheEntity,
        response: Response,
        request: Request,
        key: String,
        now: Long,
    ): Response {
        backoffUntil[key] = now + ttlMsFor(request, response).coerceAtMost(TRANSIENT_MAX_MS)
        Telemetry.w(TAG, "HTTP ${response.code}; keeping last good copy of ${request.url}")
        response.close()
        return cached.toResponse(request, CACHE_STALE)
    }

    private fun store(response: Response, request: Request, key: String, now: Long): Response {
        val bytes = response.body.bytes()
        val contentType = response.body.contentType()
        val expiresAt = now + ttlMsFor(request, response)
        if (response.isSuccessful) backoffUntil.remove(key)
        if (bytes.size <= MAX_BODY_BYTES) {
            val entity = HttpCacheEntity(
                cacheKey = key,
                url = request.url.toString(),
                method = request.method,
                statusCode = response.code,
                statusMessage = response.message,
                contentType = contentType?.toString(),
                body = bytes.toString(Charsets.UTF_8),
                etag = response.header("ETag"),
                retrievedAtEpochMs = now,
                expiresAtEpochMs = expiresAt,
            )
            bestEffort { cacheDao.upsert(entity) }
        }
        Telemetry.d(TAG, "NETWORK ${request.url} -> ${response.code}")
        return response.newBuilder()
            .header(CACHE_HEADER, CACHE_NETWORK)
            .header(RETRIEVED_AT_HEADER, now.toString())
            .header(EXPIRES_AT_HEADER, expiresAt.toString())
            .body(bytes.toResponseBody(contentType))
            .build()
    }

    private fun HttpCacheEntity.toResponse(request: Request, cacheState: String): Response {
        val builder = Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(statusCode)
            .message(statusMessage)
            .body(body.toByteArray(Charsets.UTF_8).toResponseBody(contentType?.toMediaTypeOrNull()))
            .header(CACHE_HEADER, cacheState)
            .header(RETRIEVED_AT_HEADER, retrievedAtEpochMs.toString())
            .header(EXPIRES_AT_HEADER, expiresAtEpochMs.toString())
        contentType?.let { builder.header("Content-Type", it) }
        etag?.let { builder.header("ETag", it) }
        return builder.build()
    }

    private val HttpCacheEntity.isGood: Boolean get() = statusCode in 200..299

    private fun maybePrune() {
        if (callsSincePrune.incrementAndGet() < PRUNE_EVERY) return
        callsSincePrune.set(0)
        bestEffort { cacheDao.deleteExpiredBefore(time.nowMs() - STALE_RETENTION_MS) }
    }

    private inline fun bestEffort(write: () -> Unit) {
        try {
            write()
        } catch (failure: Exception) {
            Telemetry.w(TAG, "cache write failed: ${failure.javaClass.simpleName}")
        }
    }

    private fun ttlMsFor(request: Request, response: Response): Long {
        val ttl = ttlMsForStatus(response.code, response.header("Cache-Control"), response.header("Retry-After"))
        val isAlerts = ALERTS_PATH in request.url.toString()
        return if (isAlerts) ttl.coerceAtMost(ALERTS_CEILING_MS) else ttl
    }

    companion object {
        const val CACHE_HEADER = "X-MyWeather-Cache"
        const val RETRIEVED_AT_HEADER = "X-MyWeather-Retrieved-At"
        const val EXPIRES_AT_HEADER = "X-MyWeather-Expires-At"
        const val REFRESH_HEADER = "X-MyWeather-Refresh"
        const val CACHE_HIT = "HIT"
        const val CACHE_REVALIDATED = "REVALIDATED"
        const val CACHE_STALE = "STALE"
        const val CACHE_NETWORK = "NETWORK"

        const val MAX_BODY_BYTES = 2 * 1024 * 1024
        const val ALERTS_CEILING_MS = 2L * 60 * 1000
        const val FORCE_FLOOR_MS = 15L * 1000

        private const val TAG = "HttpCache"
        private const val IF_NONE_MATCH = "If-None-Match"
        private const val ALERTS_PATH = "/alerts/"
        private const val PRUNE_EVERY = 50
        private const val STALE_RETENTION_MS = 7L * 24 * 60 * 60 * 1000

        private const val POSITIVE_FLOOR_MS = 15L * 1000
        private const val POSITIVE_CEIL_MS = 6L * 60 * 60 * 1000
        private const val DEFAULT_POSITIVE_MS = 30L * 60 * 1000
        private const val NEGATIVE_404_TTL_MS = 24L * 60 * 60 * 1000
        private const val TRANSIENT_DEFAULT_MS = 60L * 1000
        private const val TRANSIENT_MAX_MS = 10L * 60 * 1000
        private const val CLIENT_ERROR_TTL_MS = 60L * 60 * 1000

        private val MAX_AGE_REGEX = Regex("""max-age\s*=\s*(\d+)""", RegexOption.IGNORE_CASE)

        internal fun cacheKey(method: String, url: String): String = "${method.uppercase()} $url"

        internal fun parseMaxAgeSeconds(cacheControl: String?): Long? =
            cacheControl?.let { MAX_AGE_REGEX.find(it)?.groupValues?.getOrNull(1)?.toLongOrNull() }

        internal fun parseRetryAfterSeconds(retryAfter: String?): Long? =
            retryAfter?.trim()?.toLongOrNull()?.takeIf { it >= 0 }

        internal fun ttlMsForStatus(code: Int, cacheControl: String?, retryAfter: String?): Long = when {
            code == 304 || code in 200..299 ->
                parseMaxAgeSeconds(cacheControl)
                    ?.let { (it.coerceAtMost(POSITIVE_CEIL_MS) * 1000L).coerceIn(POSITIVE_FLOOR_MS, POSITIVE_CEIL_MS) }
                    ?: DEFAULT_POSITIVE_MS

            code == 404 || code == 410 -> NEGATIVE_404_TTL_MS

            code == 408 || code == 425 || code == 429 || code in 500..599 ->
                (parseRetryAfterSeconds(retryAfter)?.takeIf { it > 0 }?.coerceAtMost(TRANSIENT_MAX_MS)?.times(1000L)
                    ?: TRANSIENT_DEFAULT_MS)
                    .coerceIn(POSITIVE_FLOOR_MS, TRANSIENT_MAX_MS)

            else -> CLIENT_ERROR_TTL_MS
        }
    }
}
