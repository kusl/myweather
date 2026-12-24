package com.kusl.myweather.data.backup

import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.data.SavedLocationRepository
import com.kusl.myweather.domain.model.ImportOutcome
import com.kusl.myweather.testing.FakeSavedLocationDao
import com.kusl.myweather.testing.MutableTimeSource
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.util.Locale

class SavedLocationBackupServiceTest {

    private val clock = MutableTimeSource(1_781_889_300_045L)
    private val source = SavedLocationRepository(FakeSavedLocationDao(), clock)
    private val target = SavedLocationRepository(FakeSavedLocationDao(), clock)
    private val exporter = SavedLocationBackupService(source, clock)
    private val importer = SavedLocationBackupService(target, clock)

    private suspend fun fillSource() {
        source.add("Home \u2013 \u201Cquoted\u201D \u5BB6", GeoPoint(36.85, -76.28))
        clock.advanceBy(1_000)
        source.add("Cabin", GeoPoint(-44.123456, 170.5))
    }

    private fun entry(uid: String = UID, lat: String = "36.85", created: String = "\"2026-06-19T17:15:00.045Z\"") =
        """{"uid":"$uid","label":"Home","latitude":$lat,"longitude":-76.28,"createdAtUtc":$created}"""

    private fun document(vararg entries: String, format: String = "myweather-locations", version: String = "1") =
        """{"format":"$format","version":$version,"locations":[${entries.joinToString(",")}]}"""

    @Test
    fun `export then import reproduces every field`() = runTest {
        fillSource()
        val snapshot = exporter.snapshot()
        assertEquals(2, snapshot.count)
        assertEquals(ImportOutcome.Imported(added = 2, alreadyPresent = 0, skipped = 0), importer.import(snapshot.json))
        assertEquals(source.getAllOnce().map { it.copy(id = 0) }, target.getAllOnce().map { it.copy(id = 0) })
    }

    @Test
    fun `importing twice changes nothing`() = runTest {
        fillSource()
        val json = exporter.snapshot().json
        importer.import(json)
        val before = target.getAllOnce()
        assertEquals(ImportOutcome.Imported(added = 0, alreadyPresent = 2, skipped = 0), importer.import(json))
        assertEquals(before, target.getAllOnce())
    }

    @Test
    fun `import only appends and never edits what is there`() = runTest {
        val home = source.add("Home", GeoPoint(36.85, -76.28))
        target.appendMissing(listOf(home.copy(label = "My renamed home")))
        clock.advanceBy(1_000)
        source.add("Cabin", GeoPoint(44.1, -70.2))
        assertEquals(ImportOutcome.Imported(added = 1, alreadyPresent = 1, skipped = 0), importer.import(exporter.snapshot().json))
        assertEquals(listOf("My renamed home", "Cabin"), target.getAllOnce().map { it.label })
    }

    @Test
    fun `duplicate ids inside one file are added once`() = runTest {
        assertEquals(ImportOutcome.Imported(added = 1, alreadyPresent = 1, skipped = 0), importer.import(document(entry(), entry())))
        assertEquals(1, target.getAllOnce().size)
    }

    @Test
    fun `broken entries are skipped and the rest are kept`() = runTest {
        val outcome = importer.import(
            document(
                entry(),
                entry(uid = "123e4567-e89b-42d3-a456-426614174000"),
                entry(uid = "not-a-uuid"),
                entry(lat = "400"),
                entry(lat = "\"north\""),
                entry(created = "null"),
                "42",
            ),
        )
        assertEquals(ImportOutcome.Imported(added = 1, alreadyPresent = 0, skipped = 6), outcome)
    }

    @Test
    fun `files that are not a backup are rejected and change nothing`() = runTest {
        listOf(
            "",
            "not json",
            "[]",
            "{}",
            document(entry(), format = "something-else"),
            document(entry(), version = "2"),
            document(entry(), version = "\"x\""),
            """{"format":"myweather-locations","version":1}""",
        ).forEach { text -> assertTrue(text, importer.import(text) is ImportOutcome.Rejected) }
        assertEquals(0, target.getAllOnce().size)
    }

    @Test
    fun `a byte order mark is tolerated`() = runTest {
        assertEquals(ImportOutcome.Imported(1, 0, 0), importer.import("\uFEFF" + document(entry())))
    }

    @Test
    fun `an empty list exports as a valid file`() = runTest {
        val snapshot = exporter.snapshot()
        assertEquals(0, snapshot.count)
        assertEquals(ImportOutcome.Imported(0, 0, 0), importer.import(snapshot.json))
    }

    @Test
    fun `the file name has a timestamp and exactly one extension`() {
        val name = exporter.fileName(ZoneId.of("America/New_York"))
        assertEquals("myweather-locations-2026-06-19-13-15-00.json", name)
        assertTrue(Regex("""myweather-locations-\d{4}(-\d{2}){5}\.json""").matches(name))
        assertEquals(1, name.count { it == '.' })
    }

    @Test
    fun `exports use dot decimals and UTC whatever the locale`() = runTest {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            source.add("", GeoPoint(36.85, -76.28))
            val json = exporter.snapshot().json
            assertTrue(json.contains("\"latitude\": 36.85"))
            assertTrue(json.contains("\"label\": \"36.8500, -76.2800\""))
            assertTrue(json.contains("\"createdAtUtc\": \"2026-06-19T17:15:00.045Z\""))
        } finally {
            Locale.setDefault(previous)
        }
    }

    private companion object {
        const val UID = "019ee120-4d2d-7abc-8def-0123456789ab"
    }
}
