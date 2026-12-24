package com.kusl.myweather.data.backup

import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.core.SystemTimeSource
import com.kusl.myweather.core.TimeSource
import com.kusl.myweather.core.UtcTimestamp
import com.kusl.myweather.core.Uuid7
import com.kusl.myweather.core.attempt
import com.kusl.myweather.data.SavedLocationRepository
import com.kusl.myweather.domain.model.ImportOutcome
import com.kusl.myweather.domain.model.SavedLocation
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.time.ZoneId

object SavedLocationBackupCodec {
    const val FORMAT = "myweather-locations"
    const val VERSION = 1
    const val MIME_TYPE = "application/json"
    private const val MAX_LABEL_LENGTH = 200
    private val json = Json { prettyPrint = true }

    sealed interface Decoded {
        data class Valid(val locations: List<SavedLocation>, val skipped: Int) : Decoded
        data class Invalid(val reason: String) : Decoded
    }

    fun fileName(epochMs: Long, zone: ZoneId): String = "$FORMAT-${UtcTimestamp.fileStamp(epochMs, zone)}.json"

    fun encode(locations: List<SavedLocation>, exportedAtMs: Long): String {
        val document = buildJsonObject {
            put("format", FORMAT)
            put("version", VERSION)
            put("exportedAtUtc", UtcTimestamp.format(exportedAtMs))
            put(
                "locations",
                buildJsonArray {
                    locations.forEach { location ->
                        add(
                            buildJsonObject {
                                put("uid", location.uid)
                                put("label", location.label)
                                put("latitude", location.latitude)
                                put("longitude", location.longitude)
                                put("createdAtUtc", location.createdAtUtc)
                            },
                        )
                    }
                },
            )
        }
        return json.encodeToString(JsonElement.serializer(), document)
    }

    fun decode(text: String): Decoded {
        val root = attempt { json.parseToJsonElement(text.removePrefix("\uFEFF")) }.getOrNull() as? JsonObject
            ?: return Decoded.Invalid("That file isn't valid JSON.")
        if (root.text("format") != FORMAT) return Decoded.Invalid("That isn't a MyWeather locations file.")
        val version = (root["version"] as? JsonPrimitive)?.intOrNull
            ?: return Decoded.Invalid("The file doesn't say which version it is.")
        if (version > VERSION) return Decoded.Invalid("That file came from a newer version of MyWeather.")
        val items = root["locations"] as? JsonArray
            ?: return Decoded.Invalid("The file has no list of locations.")
        val locations = items.mapNotNull { (it as? JsonObject)?.toLocation() }
        return Decoded.Valid(locations, items.size - locations.size)
    }

    private fun JsonObject.toLocation(): SavedLocation? {
        val uid = text("uid")?.let(Uuid7::parse) ?: return null
        val latitude = (this["latitude"] as? JsonPrimitive)?.doubleOrNull ?: return null
        val longitude = (this["longitude"] as? JsonPrimitive)?.doubleOrNull ?: return null
        val createdAt = UtcTimestamp.parse(text("createdAtUtc")) ?: return null
        if (!GeoPoint.isValid(latitude, longitude)) return null
        val label = text("label")?.trim()?.take(MAX_LABEL_LENGTH).orEmpty()
        return SavedLocation(
            id = 0,
            uid = uid.toString(),
            label = label.ifBlank { GeoPoint(latitude, longitude).toDisplayString() },
            latitude = latitude,
            longitude = longitude,
            createdAt = createdAt,
        )
    }

    private fun JsonObject.text(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
}

class SavedLocationBackupService(
    private val repository: SavedLocationRepository,
    private val clock: TimeSource = SystemTimeSource,
) {
    data class Snapshot(val json: String, val count: Int)

    fun fileName(zone: ZoneId = ZoneId.systemDefault()): String = SavedLocationBackupCodec.fileName(clock.nowMs(), zone)

    suspend fun snapshot(): Snapshot {
        val locations = repository.getAllOnce()
        return Snapshot(SavedLocationBackupCodec.encode(locations, clock.nowMs()), locations.size)
    }

    suspend fun import(text: String): ImportOutcome = when (val decoded = SavedLocationBackupCodec.decode(text)) {
        is SavedLocationBackupCodec.Decoded.Invalid -> ImportOutcome.Rejected(decoded.reason)
        is SavedLocationBackupCodec.Decoded.Valid -> {
            val added = repository.appendMissing(decoded.locations)
            ImportOutcome.Imported(
                added = added,
                alreadyPresent = decoded.locations.size - added,
                skipped = decoded.skipped,
            )
        }
    }
}
