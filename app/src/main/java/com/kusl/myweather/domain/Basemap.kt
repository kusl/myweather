package com.kusl.myweather.domain

import com.kusl.myweather.core.GeoBounds
import com.kusl.myweather.core.MapFrame
import com.kusl.myweather.core.MapLabel
import com.kusl.myweather.core.MapTile

data class MapSlice(val title: String, val tiles: List<MapTile>) {
    fun labelsIn(frame: MapFrame): List<MapLabel> = tiles
        .flatMap { it.labels }
        .filter { it.point in frame }
        .sortedWith(compareBy({ it.kind }, { -it.weight }, { frame.offCenter(it.point) }))
        .distinctBy { it.text }
}

fun interface Basemap {
    suspend fun around(bounds: GeoBounds): MapSlice?
}
