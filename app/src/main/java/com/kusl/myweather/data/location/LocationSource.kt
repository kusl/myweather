package com.kusl.myweather.data.location

interface LocationSource {
    fun hasPermission(): Boolean
    suspend fun currentLocation(): LocationResult
    fun readiness(hasAskedBefore: Boolean): LocationReadiness = when {
        hasPermission() -> LocationReadiness.Ready
        hasAskedBefore -> LocationReadiness.Denied
        else -> LocationReadiness.NotAsked
    }
}
