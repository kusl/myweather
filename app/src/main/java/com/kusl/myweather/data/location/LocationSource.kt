package com.kusl.myweather.data.location

interface LocationSource {
    fun access(): LocationAccess
    suspend fun currentLocation(): LocationResult

    fun hasPermission(): Boolean = access() != LocationAccess.None

    fun readiness(hasAskedBefore: Boolean): LocationReadiness = when (access()) {
        LocationAccess.Precise -> LocationReadiness.Ready
        LocationAccess.Approximate -> LocationReadiness.Approximate
        LocationAccess.None -> if (hasAskedBefore) LocationReadiness.Denied else LocationReadiness.NotAsked
    }
}
