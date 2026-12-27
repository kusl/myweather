package com.kusl.myweather.data.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.location.LocationRequest
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.core.SystemTimeSource
import com.kusl.myweather.core.Telemetry
import com.kusl.myweather.core.TimeSource
import com.kusl.myweather.core.attempt
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.roundToInt

class LocationProvider(
    private val context: Context,
    private val clock: TimeSource = SystemTimeSource,
) : LocationSource {

    private val manager: LocationManager?
        get() = context.getSystemService(LocationManager::class.java)

    override fun access(): LocationAccess = when {
        isGranted(Manifest.permission.ACCESS_FINE_LOCATION) -> LocationAccess.Precise
        isGranted(Manifest.permission.ACCESS_COARSE_LOCATION) -> LocationAccess.Approximate
        else -> LocationAccess.None
    }

    override fun readiness(hasAskedBefore: Boolean): LocationReadiness {
        val manager = manager ?: return LocationReadiness.Unavailable
        return when {
            !hasPermission() -> super.readiness(hasAskedBefore)
            !manager.isLocationEnabled -> LocationReadiness.ServicesOff
            enabledProviders(manager).isEmpty() -> LocationReadiness.Unavailable
            else -> super.readiness(hasAskedBefore)
        }
    }

    override suspend fun currentLocation(): LocationResult {
        val result = capture()
        when (result) {
            is LocationResult.Available -> Telemetry.i(
                TAG,
                "fix ${result.point.toApiString()} via ${result.provider} accuracy=${describe(result.accuracyMeters)} " +
                    "precise=${result.isPrecise} lastKnown=${result.isLastKnown}",
            )
            else -> Telemetry.w(TAG, "no fix: $result")
        }
        return result
    }

    private suspend fun capture(): LocationResult {
        val access = access()
        if (access == LocationAccess.None) return LocationResult.PermissionDenied
        val manager = manager ?: return LocationResult.Unavailable
        if (!manager.isLocationEnabled) return LocationResult.ServicesDisabled
        val providers = enabledProviders(manager)
        if (providers.isEmpty()) return LocationResult.Unavailable
        val isPrecise = access == LocationAccess.Precise
        Telemetry.i(TAG, "racing $providers with $access access")
        return attempt {
            val race = raceProviders(
                providers = providers,
                timeoutMs = if (isPrecise) PRECISE_TIMEOUT_MS else APPROXIMATE_TIMEOUT_MS,
                graceMs = GRACE_MS,
                isUsable = { !isPrecise || it.radius <= USABLE_METERS },
                isGoodEnough = { !isPrecise || it.radius <= SHARP_METERS },
                isBetter = { challenger, leader -> challenger.radius < leader.radius },
            ) { requestFix(manager, it, isPrecise) }
            when (race) {
                is RaceResult.Won -> race.value
                RaceResult.NobodyFinished ->
                    recentLastKnown(manager, providers, isPrecise) ?: LocationResult.Unavailable
                RaceResult.TimedOut -> recentLastKnown(manager, providers, isPrecise) ?: LocationResult.Timeout
            }
        }.getOrElse { failure ->
            if (failure is SecurityException) LocationResult.PermissionDenied
            else LocationResult.Error(failure.message ?: failure.javaClass.simpleName)
        }
    }

    private fun enabledProviders(manager: LocationManager): List<String> =
        PROVIDERS.filter { provider -> attempt { manager.isProviderEnabled(provider) }.getOrDefault(false) }

    @Suppress("MissingPermission")
    private suspend fun requestFix(
        manager: LocationManager,
        provider: String,
        isPrecise: Boolean,
    ): LocationResult.Available? {
        val startedAt = clock.nowMs()
        val request = LocationRequest.Builder(0L)
            .setQuality(
                if (isPrecise) LocationRequest.QUALITY_HIGH_ACCURACY else LocationRequest.QUALITY_BALANCED_POWER_ACCURACY,
            )
            .build()
        return suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            attempt {
                manager.getCurrentLocation(provider, request, signal, context.mainExecutor) { location ->
                    val result = location?.toResult(isLastKnown = false, isPrecise = isPrecise)
                    Telemetry.i(
                        TAG,
                        "$provider answered in ${clock.nowMs() - startedAt} ms, " +
                            if (result == null) "no position" else "accuracy=${describe(result.accuracyMeters)}",
                    )
                    if (continuation.isActive) continuation.resume(result)
                }
            }.onFailure {
                Telemetry.w(TAG, "$provider refused: ${it.message}")
                if (continuation.isActive) continuation.resume(null)
            }
        }
    }

    @Suppress("MissingPermission")
    private fun recentLastKnown(
        manager: LocationManager,
        providers: List<String>,
        isPrecise: Boolean,
    ): LocationResult.Available? =
        providers
            .mapNotNull { provider -> attempt { manager.getLastKnownLocation(provider) }.getOrNull() }
            .filter { it.elapsedRealtimeAgeMillis < LAST_KNOWN_MAX_AGE_MS }
            .minByOrNull { it.elapsedRealtimeAgeMillis }
            ?.toResult(isLastKnown = true, isPrecise = isPrecise)

    private fun isGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private val LocationResult.Available.radius: Float get() = accuracyMeters ?: Float.MAX_VALUE

    private fun describe(accuracyMeters: Float?): String =
        if (accuracyMeters == null) "unknown" else "${accuracyMeters.roundToInt()} m"

    private fun Location.toResult(isLastKnown: Boolean, isPrecise: Boolean): LocationResult.Available? {
        if (!GeoPoint.isValid(latitude, longitude)) return null
        return LocationResult.Available(
            point = GeoPoint(latitude, longitude),
            accuracyMeters = if (hasAccuracy()) accuracy else null,
            fixTimeMs = clock.nowMs() - elapsedRealtimeAgeMillis,
            provider = provider,
            isLastKnown = isLastKnown,
            isPrecise = isPrecise,
        )
    }

    private companion object {
        const val TAG = "Location"
        const val APPROXIMATE_TIMEOUT_MS = 10_000L
        const val PRECISE_TIMEOUT_MS = 20_000L
        const val GRACE_MS = 5_000L
        const val USABLE_METERS = 250f
        const val SHARP_METERS = 50f
        const val LAST_KNOWN_MAX_AGE_MS = 10L * 60 * 1000
        val PROVIDERS = listOf(
            LocationManager.FUSED_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.GPS_PROVIDER,
        )
    }
}
