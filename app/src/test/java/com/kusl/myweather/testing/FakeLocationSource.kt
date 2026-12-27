package com.kusl.myweather.testing

import com.kusl.myweather.data.location.LocationAccess
import com.kusl.myweather.data.location.LocationResult
import com.kusl.myweather.data.location.LocationSource

class FakeLocationSource(
    permission: Boolean = false,
    var result: LocationResult = LocationResult.Unavailable,
) : LocationSource {
    var granted = if (permission) LocationAccess.Precise else LocationAccess.None
    var requests = 0

    override fun access(): LocationAccess = granted

    override suspend fun currentLocation(): LocationResult {
        requests++
        return result
    }
}
