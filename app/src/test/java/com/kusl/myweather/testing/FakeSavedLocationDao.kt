package com.kusl.myweather.testing

import com.kusl.myweather.data.local.dao.SavedLocationDao
import com.kusl.myweather.data.local.entity.SavedLocationEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class FakeSavedLocationDao : SavedLocationDao {
    private val rows = MutableStateFlow<List<SavedLocationEntity>>(emptyList())
    private var nextId = 1L

    override fun observeAll(): Flow<List<SavedLocationEntity>> = rows

    override suspend fun getAllOnce(): List<SavedLocationEntity> = rows.value

    override suspend fun insert(entity: SavedLocationEntity): Long {
        val id = if (entity.id == 0L) nextId else entity.id
        nextId = maxOf(nextId, id + 1)
        store(rows.value.filterNot { it.id == id || it.uid == entity.uid } + entity.copy(id = id))
        return id
    }

    override suspend fun insertAllIfAbsent(entities: List<SavedLocationEntity>): List<Long> =
        entities.map { entity -> if (rows.value.any { it.uid == entity.uid }) -1L else insert(entity) }

    override suspend fun deleteById(id: Long) = store(rows.value.filterNot { it.id == id })

    private fun store(updated: List<SavedLocationEntity>) {
        rows.value = updated.sortedWith(compareBy({ it.createdAtEpochMs }, { it.id }))
    }
}
