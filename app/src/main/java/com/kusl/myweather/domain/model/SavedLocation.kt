package com.kusl.myweather.domain.model

import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.core.UtcTimestamp

data class SavedLocation(
    val id: Long,
    val uid: String,
    val label: String,
    val latitude: Double,
    val longitude: Double,
    val createdAt: Long,
) {
    val point: GeoPoint get() = GeoPoint(latitude, longitude)
    val createdAtUtc: String get() = UtcTimestamp.format(createdAt)
}
