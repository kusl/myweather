package com.kusl.myweather.domain.model

import com.kusl.myweather.core.Cardinal
import com.kusl.myweather.core.Compass
import com.kusl.myweather.core.GeoPoint

data class TilePosition(
    val tile: WeatherTile,
    val edgeMeters: Double,
    val side: Cardinal,
    val across: WeatherTile?,
    val squaresInReach: Int,
)

fun List<WeatherTile>.locate(point: GeoPoint, accuracyMeters: Float? = null): TilePosition? {
    val tile = firstOrNull { it.forecast?.cell?.contains(point) == true } ?: return null
    val edge = tile.forecast?.cell?.nearestEdge(point) ?: return null
    val reach = accuracyMeters?.toDouble() ?: 0.0
    return TilePosition(
        tile = tile,
        edgeMeters = edge.distanceMeters,
        side = Compass.nearest(edge.bearingDegrees),
        across = firstOrNull { it.grid != tile.grid && it.forecast?.cell?.contains(edge.beyond) == true },
        squaresInReach = count { other -> other.forecast?.cell?.let { it.distanceMetersTo(point) <= reach } == true },
    )
}
