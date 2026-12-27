package com.kusl.myweather.data.location

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProviderRaceTest {

    @Test
    fun `the first real answer wins and the rest are cancelled`() = runTest {
        val cancelled = mutableListOf<String>()
        val result = raceProviders(listOf("gps", "network", "fused"), timeoutMs = 10_000) { provider ->
            when (provider) {
                "network" -> {
                    delay(300)
                    "network fix"
                }
                else -> try {
                    awaitCancellation()
                } finally {
                    cancelled += provider
                }
            }
        }
        assertEquals(RaceResult.Won("network fix"), result)
        assertEquals(setOf("gps", "fused"), cancelled.toSet())
        assertEquals(300, currentTime)
    }

    @Test
    fun `an empty answer does not end the race`() = runTest {
        val result = raceProviders(listOf("fused", "network"), timeoutMs = 10_000) { provider ->
            if (provider == "fused") {
                null
            } else {
                delay(2_000)
                "network fix"
            }
        }
        assertEquals(RaceResult.Won("network fix"), result)
    }

    @Test
    fun `everyone coming back empty is not a timeout`() = runTest {
        val result = raceProviders(listOf("fused", "network"), timeoutMs = 10_000) { null as String? }
        assertEquals(RaceResult.NobodyFinished, result)
        assertTrue(currentTime < 10_000)
    }

    private suspend fun raceForAccuracy(answers: Map<String, Pair<Long, Int>>) = raceProviders(
        providers = answers.keys.toList(),
        timeoutMs = 20_000,
        graceMs = 5_000,
        isUsable = { meters: Int -> meters <= 250 },
        isGoodEnough = { it <= 50 },
        isBetter = { challenger, leader -> challenger < leader },
    ) { provider ->
        val (after, meters) = answers.getValue(provider)
        delay(after)
        meters
    }

    @Test
    fun `a sharp fix ends the race at once`() = runTest {
        assertEquals(RaceResult.Won(12), raceForAccuracy(mapOf("network" to (900L to 12), "gps" to (9_000L to 4))))
        assertEquals(900, currentTime)
    }

    @Test
    fun `a fair fix waits a little for a better one`() = runTest {
        assertEquals(RaceResult.Won(8), raceForAccuracy(mapOf("network" to (1_000L to 120), "gps" to (4_000L to 8))))
        assertEquals(4_000, currentTime)
    }

    @Test
    fun `a fair fix is kept when nothing better comes in time`() = runTest {
        assertEquals(RaceResult.Won(120), raceForAccuracy(mapOf("network" to (1_000L to 120), "gps" to (9_000L to 8))))
        assertEquals(6_000, currentTime)
    }

    @Test
    fun `a cell tower fix does not beat a satellite that needs more time`() = runTest {
        assertEquals(RaceResult.Won(6), raceForAccuracy(mapOf("network" to (500L to 1_500), "gps" to (14_000L to 6))))
        assertEquals(14_000, currentTime)
    }

    @Test
    fun `a rough fix is better than none when time runs out`() = runTest {
        assertEquals(RaceResult.Won(1_500), raceForAccuracy(mapOf("network" to (500L to 1_500), "gps" to (60_000L to 6))))
        assertEquals(20_000, currentTime)
    }

    @Test
    fun `a worse answer never replaces a better one`() = runTest {
        assertEquals(RaceResult.Won(60), raceForAccuracy(mapOf("fused" to (1_000L to 60), "network" to (2_000L to 200))))
    }

    @Test
    fun `silence times out on schedule`() = runTest {
        val result = raceProviders(listOf("fused", "network"), timeoutMs = 10_000) { awaitCancellation() }
        assertEquals(RaceResult.TimedOut, result)
        assertEquals(10_000, currentTime)
    }
}
