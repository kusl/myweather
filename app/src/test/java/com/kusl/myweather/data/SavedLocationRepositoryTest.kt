package com.kusl.myweather.data

import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.core.Uuid7
import com.kusl.myweather.data.local.entity.SavedLocationEntity
import com.kusl.myweather.testing.FakeSavedLocationDao
import com.kusl.myweather.testing.MutableTimeSource
import com.kusl.myweather.testing.Samples
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class SavedLocationRepositoryTest {

    private val clock = MutableTimeSource(1_781_889_300_045L)
    private val dao = FakeSavedLocationDao()
    private val repo = SavedLocationRepository(dao, clock)

    @Test
    fun `addCurrentIfAbsent saves a new coordinate and dedupes by the 4dp NWS key`() = runTest {
        assertNotNull(repo.addCurrentIfAbsent(GeoPoint(36.85, -76.28), "Norfolk, VA"))
        assertEquals(1, repo.getAllOnce().size)

        assertNull(repo.addCurrentIfAbsent(GeoPoint(36.850049, -76.280049), "Norfolk again"))
        assertEquals(1, repo.getAllOnce().size)

        assertNotNull(repo.addCurrentIfAbsent(GeoPoint(40.7128, -74.0060), "New York, NY"))
        assertEquals(2, repo.getAllOnce().size)
    }

    @Test
    fun `a few steps from a saved place is still that place`() = runTest {
        repo.add("Home", GeoPoint(36.85, -76.28))
        assertEquals("Home", repo.nearest(GeoPoint(36.8505, -76.28))?.label)
        assertNull(repo.nearest(GeoPoint(36.8510, -76.28)))
        assertNull(repo.addCurrentIfAbsent(GeoPoint(36.8503, -76.2803), "Norfolk, VA"))
        assertNotNull(repo.addCurrentIfAbsent(GeoPoint(36.8510, -76.28), "Norfolk, VA"))
    }

    @Test
    fun `one saved place per square is enough`() = runTest {
        repo.add("Home", GeoPoint(36.85, -76.28))
        val acrossTown = GeoPoint(36.8580, -76.2700)
        val nextSquare = GeoPoint(36.8620, -76.2800)
        assertNull(repo.addCurrentIfAbsent(acrossTown, "Norfolk, VA", Samples.cell()))
        assertNotNull(repo.addCurrentIfAbsent(nextSquare, "Norfolk, VA", Samples.cell(Samples.grid.copy(gridY = 62))))
    }

    @Test
    fun `saved locations get a version 7 id and a UTC timestamp`() = runTest {
        val added = repo.add("  Home  ", GeoPoint(36.85, -76.28))
        assertEquals("Home", added.label)
        assertEquals(clock.now, Uuid7.parse(added.uid)!!.epochMs)
        assertEquals("2026-06-19T17:15:00.045Z", added.createdAtUtc)
        assertEquals(added, repo.getAllOnce().single())
    }

    @Test
    fun `a blank label becomes coordinates with dot decimals in every locale`() = runTest {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertEquals("36.8500, -76.2800", repo.add(" ", GeoPoint(36.85, -76.28)).label)
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun `restore brings back the same row after a delete`() = runTest {
        val home = repo.add("Home", GeoPoint(36.85, -76.28))
        clock.advanceBy(1_000)
        repo.add("Cabin", GeoPoint(44.1, -70.2))
        repo.delete(home.id)
        assertEquals(listOf("Cabin"), repo.getAllOnce().map { it.label })

        repo.restore(home)
        assertEquals(home, repo.getAllOnce().first())
        assertEquals(listOf("Home", "Cabin"), repo.observeAll().first().map { it.label })
    }

    @Test
    fun `rows with impossible coordinates are ignored instead of crashing`() = runTest {
        dao.insert(SavedLocationEntity(uid = "x", label = "Nowhere", latitude = 400.0, longitude = 0.0, createdAtEpochMs = 1))
        assertEquals(emptyList<String>(), repo.getAllOnce().map { it.label })
    }
}
