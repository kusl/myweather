package com.kusl.myweather.data.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.core.Telemetry
import com.kusl.myweather.core.attempt
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class LocationProvider(private val context: Context) : LocationSource {

    private val manager: LocationManager?
        get() = context.getSystemService(LocationManager::class.java)

    override fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    override fun readiness(hasAskedBefore: Boolean): LocationReadiness {
        val manager = manager ?: return LocationReadiness.Unavailable
        return when {
            !hasPermission() -> if (hasAskedBefore) LocationReadiness.Denied else LocationReadiness.NotAsked
            !manager.isLocationEnabled -> LocationReadiness.ServicesOff
            enabledProviders(manager).isEmpty() -> LocationReadiness.Unavailable
            else -> LocationReadiness.Ready
        }
    }

    override suspend fun currentLocation(): LocationResult {
        val result = capture()
        when (result) {
            is LocationResult.Available -> Telemetry.i(
                TAG,
                "fix ${result.point.toApiString()} via ${result.provider} lastKnown=${result.isLastKnown}",
            )
            else -> Telemetry.w(TAG, "no fix: $result")
        }
        return result
    }

    private suspend fun capture(): LocationResult {
        if (!hasPermission()) return LocationResult.PermissionDenied
        val manager = manager ?: return LocationResult.Unavailable
        if (!manager.isLocationEnabled) return LocationResult.ServicesDisabled
        val providers = enabledProviders(manager)
        if (providers.isEmpty()) return LocationResult.Unavailable
        Telemetry.i(TAG, "racing $providers")
        return attempt {
            when (val race = raceProviders(providers, FIX_TIMEOUT_MS) { requestFix(manager, it) }) {
                is RaceResult.Won -> race.value
                RaceResult.NobodyFinished -> recentLastKnown(manager, providers) ?: LocationResult.Unavailable
                RaceResult.TimedOut -> recentLastKnown(manager, providers) ?: LocationResult.Timeout
            }
        }.getOrElse { failure ->
            if (failure is SecurityException) LocationResult.PermissionDenied
            else LocationResult.Error(failure.message ?: failure.javaClass.simpleName)
        }
    }

    private fun enabledProviders(manager: LocationManager): List<String> =
        PROVIDERS.filter { provider -> attempt { manager.isProviderEnabled(provider) }.getOrDefault(false) }

    @Suppress("MissingPermission")
    private suspend fun requestFix(manager: LocationManager, provider: String): LocationResult.Available? =
        suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            attempt {
                manager.getCurrentLocation(provider, signal, context.mainExecutor) { location ->
                    if (continuation.isActive) continuation.resume(location?.toResult(isLastKnown = false))
                }
            }.onFailure {
                Telemetry.w(TAG, "$provider refused: ${it.message}")
                if (continuation.isActive) continuation.resume(null)
            }
        }

    @Suppress("MissingPermission")
    private fun recentLastKnown(manager: LocationManager, providers: List<String>): LocationResult.Available? =
        providers
            .mapNotNull { provider -> attempt { manager.getLastKnownLocation(provider) }.getOrNull() }
            .filter { it.elapsedRealtimeAgeMillis < LAST_KNOWN_MAX_AGE_MS }
            .minByOrNull { it.elapsedRealtimeAgeMillis }
            ?.toResult(isLastKnown = true)

    private fun Location.toResult(isLastKnown: Boolean): LocationResult.Available? {
        if (!GeoPoint.isValid(latitude, longitude)) return null
        return LocationResult.Available(
            point = GeoPoint(latitude, longitude),
            accuracyMeters = if (hasAccuracy()) accuracy else null,
            fixTimeMs = time,
            provider = provider,
            isLastKnown = isLastKnown,
        )
    }

    private companion object {
        const val TAG = "Location"
        const val FIX_TIMEOUT_MS = 10_000L
        const val LAST_KNOWN_MAX_AGE_MS = 10L * 60 * 1000
        val PROVIDERS = listOf(
            LocationManager.FUSED_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.GPS_PROVIDER,
        )
    }
}
