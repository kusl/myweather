package com.kusl.myweather.data.remote

import com.kusl.myweather.data.local.dao.HttpCacheDao
import com.kusl.myweather.data.local.entity.HttpCacheEntity
import com.kusl.myweather.testing.MutableTimeSource
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class HttpCacheInterceptorTest {

    private data class Reply(val code: Int, val body: String = "", val headers: Map<String, String> = emptyMap())
    private data class Seen(val code: Int, val body: String, val origin: String?, val retrievedAt: Long?)

    private val clock = MutableTimeSource(1_781_889_300_000L)
    private val dao = FakeHttpCacheDao()
    private val sent = mutableListOf<Request>()
    private var server: (Request) -> Reply = { Reply(200, "one") }

    private val client = OkHttpClient.Builder()
        .addInterceptor(HttpCacheInterceptor(dao, clock))
        .addInterceptor { chain ->
            val request = chain.request()
            sent += request
            val reply = server(request)
            val builder = Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(reply.code)
                .message("")
                .body(reply.body.toResponseBody(null))
            reply.headers.forEach { (name, value) -> builder.header(name, value) }
            builder.build()
        }
        .build()

    private fun get(url: String = FORECAST, refresh: Boolean = false, etag: String? = null): Seen {
        val request = Request.Builder().url(url)
        if (refresh) request.header(HttpCacheInterceptor.REFRESH_HEADER, "1")
        if (etag != null) request.header("If-None-Match", etag)
        return client.newCall(request.build()).execute().use { response ->
            Seen(
                response.code,
                response.body.string(),
                response.header(HttpCacheInterceptor.CACHE_HEADER),
                response.header(HttpCacheInterceptor.RETRIEVED_AT_HEADER)?.toLong(),
            )
        }
    }

    private fun offline() {
        server = { throw IOException("offline") }
    }

    @Test
    fun `a fresh copy is replayed without touching the network`() {
        val firstAt = clock.now
        assertEquals(Seen(200, "one", HttpCacheInterceptor.CACHE_NETWORK, firstAt), get())
        clock.advanceBy(60_000)
        assertEquals(Seen(200, "one", HttpCacheInterceptor.CACHE_HIT, firstAt), get())
        assertEquals(1, sent.size)
    }

    @Test
    fun `a failed network serves the old copy with its real age`() {
        val firstAt = clock.now
        get()
        clock.advanceBy(3 * HOUR)
        offline()
        assertEquals(Seen(200, "one", HttpCacheInterceptor.CACHE_STALE, firstAt), get())
        assertEquals(firstAt, dao.rows.values.single().retrievedAtEpochMs)
    }

    @Test
    fun `offline with nothing saved is an error, not an empty answer`() {
        offline()
        assertThrows(IOException::class.java) { get() }
    }

    @Test
    fun `an expired copy is revalidated with its etag`() {
        server = { Reply(200, "one", mapOf("ETag" to "\"v1\"", "Cache-Control" to "max-age=60")) }
        get()
        clock.advanceBy(HOUR)
        server = { Reply(304, headers = mapOf("Cache-Control" to "max-age=60")) }
        assertEquals(Seen(200, "one", HttpCacheInterceptor.CACHE_REVALIDATED, clock.now), get())
        assertEquals("\"v1\"", sent.last().header("If-None-Match"))
        get()
        assertEquals(2, sent.size)
    }

    @Test
    fun `a caller doing its own revalidation gets the 304`() {
        server = { Reply(200, "one", mapOf("ETag" to "\"v1\"")) }
        get()
        clock.advanceBy(HOUR)
        server = { Reply(304) }
        assertEquals(304, get(etag = "\"v1\"").code)
        assertEquals(clock.now, dao.rows.values.single().retrievedAtEpochMs)
        assertEquals(200, dao.rows.values.single().statusCode)
    }

    @Test
    fun `an unexpected 304 is never saved`() {
        server = { Reply(304) }
        assertEquals(304, get(etag = "\"v1\"").code)
        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun `a forced refresh skips a fresh copy and is not sent upstream`() {
        get()
        clock.advanceBy(60_000)
        server = { Reply(200, "two") }
        assertEquals(Seen(200, "two", HttpCacheInterceptor.CACHE_NETWORK, clock.now), get(refresh = true))
        assertNull(sent.last().header(HttpCacheInterceptor.REFRESH_HEADER))
    }

    @Test
    fun `hammering refresh does not hammer the service`() {
        get()
        clock.advanceBy(5_000)
        assertEquals(HttpCacheInterceptor.CACHE_HIT, get(refresh = true).origin)
        assertEquals(1, sent.size)
    }

    @Test
    fun `a server error keeps the last good copy and backs off`() {
        val firstAt = clock.now
        get(ALERTS)
        clock.advanceBy(5 * 60_000)
        server = { Reply(503, "down", mapOf("Retry-After" to "120")) }
        assertEquals(Seen(200, "one", HttpCacheInterceptor.CACHE_STALE, firstAt), get(ALERTS))
        assertEquals("one", dao.rows.values.single().body)

        clock.advanceBy(60_000)
        assertEquals(HttpCacheInterceptor.CACHE_STALE, get(ALERTS).origin)
        assertEquals(2, sent.size)

        clock.advanceBy(61_000)
        server = { Reply(200, "two") }
        assertEquals("two", get(ALERTS).body)
    }

    @Test
    fun `a server error with nothing saved is passed on and remembered briefly`() {
        server = { Reply(500, "down") }
        assertEquals(500, get().code)
        clock.advanceBy(30_000)
        assertEquals(500, get().code)
        assertEquals(1, sent.size)
        clock.advanceBy(31_000)
        server = { Reply(200, "one") }
        assertEquals(200, get().code)
    }

    @Test
    fun `alerts are never held longer than two minutes`() {
        server = { Reply(200, "one", mapOf("Cache-Control" to "max-age=3600")) }
        get(ALERTS)
        get(FORECAST)
        val ttl = dao.rows.values.associate { it.url to it.expiresAtEpochMs - it.retrievedAtEpochMs }
        assertEquals(HttpCacheInterceptor.ALERTS_CEILING_MS, ttl.getValue(ALERTS))
        assertEquals(HOUR, ttl.getValue(FORECAST))
    }

    @Test
    fun `a clock that jumped back does not freeze the cache`() {
        get()
        clock.advanceBy(-2 * HOUR)
        server = { Reply(200, "two") }
        assertEquals("two", get().body)
    }

    @Test
    fun `a broken cache never breaks the request`() {
        dao.isBroken = true
        assertEquals("one", get().body)
        assertEquals("one", get().body)
        assertEquals(2, sent.size)
    }

    @Test
    fun `time to live follows status and headers`() {
        fun ttl(code: Int, cacheControl: String? = null, retryAfter: String? = null) =
            HttpCacheInterceptor.ttlMsForStatus(code, cacheControl, retryAfter)
        assertEquals(90_000, ttl(200, "public, max-age=90"))
        assertEquals(15_000, ttl(200, "max-age=0"))
        assertEquals(6 * HOUR, ttl(200, "max-age=99999999"))
        assertEquals(HOUR / 2, ttl(200))
        assertEquals(24 * HOUR, ttl(404))
        assertEquals(60_000, ttl(500))
        assertEquals(30_000, ttl(429, retryAfter = "30"))
        assertEquals(10 * 60_000, ttl(503, retryAfter = "86400"))
        assertEquals(HOUR, ttl(400))
    }

    private companion object {
        const val HOUR = 3_600_000L
        const val FORECAST = "https://api.weather.gov/gridpoints/AKQ/83,61/forecast"
        const val ALERTS = "https://api.weather.gov/alerts/active?point=36.8500,-76.2800"
    }
}

private class FakeHttpCacheDao : HttpCacheDao {
    val rows = linkedMapOf<String, HttpCacheEntity>()
    var isBroken = false

    override fun getByKey(key: String): HttpCacheEntity? {
        check(!isBroken) { "disk trouble" }
        return rows[key]
    }

    override fun upsert(entity: HttpCacheEntity) {
        check(!isBroken) { "disk trouble" }
        rows[entity.cacheKey] = entity
    }

    override fun deleteExpiredBefore(cutoffEpochMs: Long) {
        rows.values.removeAll { it.expiresAtEpochMs < cutoffEpochMs }
    }

    override fun clear() = rows.clear()
}
