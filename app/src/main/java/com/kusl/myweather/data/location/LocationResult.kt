package com.kusl.myweather.data.location

import com.kusl.myweather.core.GeoPoint

sealed interface LocationResult {
    data class Available(
        val point: GeoPoint,
        val accuracyMeters: Float? = null,
        val fixTimeMs: Long? = null,
        val provider: String? = null,
        val isLastKnown: Boolean = false,
        val isPrecise: Boolean = true,
    ) : LocationResult

    data object PermissionDenied : LocationResult
    data object ServicesDisabled : LocationResult
    data object Timeout : LocationResult
    data object Unavailable : LocationResult
    data class Error(val reason: String) : LocationResult
}

enum class LocationAccess { None, Approximate, Precise }

enum class LocationReadiness { Ready, Approximate, NotAsked, Denied, ServicesOff, Unavailable }
