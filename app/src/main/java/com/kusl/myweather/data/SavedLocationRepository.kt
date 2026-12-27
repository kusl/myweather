package com.kusl.myweather.data

import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.core.GeoPolygon
import com.kusl.myweather.core.SystemTimeSource
import com.kusl.myweather.core.TimeSource
import com.kusl.myweather.core.Uuid7Generator
import com.kusl.myweather.data.local.dao.SavedLocationDao
import com.kusl.myweather.data.local.entity.SavedLocationEntity
import com.kusl.myweather.domain.model.SavedLocation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class SavedLocationRepository(
    private val dao: SavedLocationDao,
    private val clock: TimeSource = SystemTimeSource,
    private val ids: Uuid7Generator = Uuid7Generator(clock),
) {
    fun observeAll(): Flow<List<SavedLocation>> = dao.observeAll().map { rows -> rows.mapNotNull { it.toDomain() } }

    suspend fun getAllOnce(): List<SavedLocation> = dao.getAllOnce().mapNotNull { it.toDomain() }

    suspend fun add(label: String, point: GeoPoint): SavedLocation {
        val entity = SavedLocationEntity(
            uid = ids.next().toString(),
            label = label.trim().ifBlank { point.toDisplayString() },
            latitude = point.latitude,
            longitude = point.longitude,
            createdAtEpochMs = clock.nowMs(),
        )
        val id = dao.insert(entity)
        return SavedLocation(id, entity.uid, entity.label, entity.latitude, entity.longitude, entity.createdAtEpochMs)
    }

    suspend fun nearest(point: GeoPoint): SavedLocation? =
        getAllOnce().minByOrNull { it.point.distanceMetersTo(point) }
            ?.takeIf { it.point.distanceMetersTo(point) <= SAME_SPOT_METERS }

    suspend fun addCurrentIfAbsent(point: GeoPoint, label: String, square: GeoPolygon? = null): SavedLocation? {
        if (nearest(point) != null) return null
        if (square != null && getAllOnce().any { it.point in square }) return null
        return add(label, point)
    }

    suspend fun restore(location: SavedLocation) {
        dao.insert(location.toEntity())
    }

    suspend fun appendMissing(locations: List<SavedLocation>): Int =
        dao.insertAllIfAbsent(locations.map { it.toEntity().copy(id = 0) }).count { it != REJECTED }

    suspend fun delete(id: Long) = dao.deleteById(id)

    private fun SavedLocation.toEntity() = SavedLocationEntity(
        id = id,
        uid = uid,
        label = label,
        latitude = latitude,
        longitude = longitude,
        createdAtEpochMs = createdAt,
    )

    private fun SavedLocationEntity.toDomain(): SavedLocation? =
        if (!GeoPoint.isValid(latitude, longitude)) null
        else SavedLocation(id, uid, label, latitude, longitude, createdAtEpochMs)

    private companion object {
        const val REJECTED = -1L
        const val SAME_SPOT_METERS = 75.0
    }
}
