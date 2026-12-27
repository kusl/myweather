package com.kusl.myweather.data.map

import com.kusl.myweather.core.GeoBounds
import com.kusl.myweather.core.MapIndex
import com.kusl.myweather.core.MapPack
import com.kusl.myweather.core.MapTile
import com.kusl.myweather.core.Telemetry
import com.kusl.myweather.core.attempt
import com.kusl.myweather.domain.Basemap
import com.kusl.myweather.domain.MapSlice
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.InputStream
import kotlin.time.measureTimedValue

class BundledBasemap(
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val open: () -> InputStream,
) : Basemap {

    private val lock = Mutex()
    private var index: MapIndex? = null
    private var isUnusable = false
    private val recent = LinkedHashMap<Int, MapTile>()

    override suspend fun around(bounds: GeoBounds): MapSlice? = withContext(io) {
        lock.withLock {
            val index = index ?: openIndex() ?: return@withLock null
            attempt { slice(index, bounds) }
                .onFailure { Telemetry.e(TAG, "couldn't read the map", it) }
                .getOrNull()
        }
    }

    private fun openIndex(): MapIndex? {
        if (isUnusable) return null
        return attempt { open().buffered().use(MapPack::readIndex) }
            .onSuccess {
                index = it
                Telemetry.i(TAG, "opened \"${it.title}\" with ${it.size} tiles")
            }
            .onFailure {
                isUnusable = true
                if (it is FileNotFoundException) {
                    Telemetry.w(TAG, "this build has no map, so squares are drawn on a plain background")
                } else {
                    Telemetry.e(TAG, "the map can't be used", it)
                }
            }
            .getOrNull()
    }

    private fun slice(index: MapIndex, bounds: GeoBounds): MapSlice? {
        val keys = index.keysIn(bounds)
        if (keys.isEmpty()) {
            Telemetry.i(TAG, "no map here")
            return null
        }
        val missing = keys.filterNot(recent::containsKey)
        if (missing.isNotEmpty()) {
            val (tiles, elapsed) = measureTimedValue {
                open().use { MapPack.readTiles(it, index, missing) }
            }
            recent += tiles
            Telemetry.i(
                TAG,
                "read ${tiles.size} tiles in ${elapsed.inWholeMilliseconds} ms: " +
                    "water=${tiles.values.sumOf { it.water.size }} " +
                    "roads=${tiles.values.sumOf { it.primaryRoads.size + it.secondaryRoads.size }} " +
                    "labels=${tiles.values.sumOf { it.labels.size }}",
            )
        }
        val tiles = keys.map(recent::getValue)
        (recent.keys - keys.toSet()).take((recent.size - TILES_KEPT).coerceAtLeast(0)).forEach(recent::remove)
        return MapSlice(index.title, tiles)
    }

    companion object {
        const val FILE = "basemap.mwmap"
        private const val TAG = "Map"
        private const val TILES_KEPT = 12
    }
}
