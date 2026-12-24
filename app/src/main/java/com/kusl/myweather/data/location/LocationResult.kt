package com.kusl.myweather.data.location

import com.kusl.myweather.core.GeoPoint

sealed interface LocationResult {
    data class Available(
        val point: GeoPoint,
        val accuracyMeters: Float? = null,
        val fixTimeMs: Long? = null,
        val provider: String? = null,
        val isLastKnown: Boolean = false,
    ) : LocationResult

    data object PermissionDenied : LocationResult
    data object ServicesDisabled : LocationResult
    data object Timeout : LocationResult
    data object Unavailable : LocationResult
    data class Error(val reason: String) : LocationResult
}

enum class LocationReadiness { Ready, NotAsked, Denied, ServicesOff, Unavailable }
