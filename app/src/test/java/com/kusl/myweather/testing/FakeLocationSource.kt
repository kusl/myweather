package com.kusl.myweather.testing

import com.kusl.myweather.data.location.LocationResult
import com.kusl.myweather.data.location.LocationSource

class FakeLocationSource(
    private val permission: Boolean = false,
    private val result: LocationResult = LocationResult.Unavailable,
) : LocationSource {
    override fun hasPermission(): Boolean = permission
    override suspend fun currentLocation(): LocationResult = result
}
