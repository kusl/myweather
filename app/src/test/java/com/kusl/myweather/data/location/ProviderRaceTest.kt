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

    @Test
    fun `silence times out on schedule`() = runTest {
        val result = raceProviders(listOf("fused", "network"), timeoutMs = 10_000) { awaitCancellation() }
        assertEquals(RaceResult.TimedOut, result)
        assertEquals(10_000, currentTime)
    }
}
