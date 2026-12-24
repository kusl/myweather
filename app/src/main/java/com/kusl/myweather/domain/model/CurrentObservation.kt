package com.kusl.myweather.domain.model

import com.kusl.myweather.core.UtcTimestamp
import kotlinx.serialization.Serializable

enum class FeelsLikeSource { WindChill, HeatIndex }

data class FeelsLike(val temperatureF: Double, val source: FeelsLikeSource)

@Serializable
data class CurrentObservation(
    val timestamp: String?,
    val textDescription: String?,
    val temperatureF: Double?,
    val dewpointF: Double?,
    val relativeHumidityPct: Int?,
    val windSpeedMph: Double?,
    val windDirectionDeg: Int?,
    val windGustMph: Double?,
    val pressureInHg: Double?,
    val visibilityMiles: Double?,
    val stationId: String?,
    val windChillF: Double? = null,
    val heatIndexF: Double? = null,
) {
    val observedAtMs: Long? get() = UtcTimestamp.parse(timestamp)

    val feelsLike: FeelsLike?
        get() = heatIndexF?.let { FeelsLike(it, FeelsLikeSource.HeatIndex) }
            ?: windChillF?.let { FeelsLike(it, FeelsLikeSource.WindChill) }

    val isEmpty: Boolean
        get() = textDescription == null && temperatureF == null && dewpointF == null &&
            relativeHumidityPct == null && windSpeedMph == null && windGustMph == null &&
            pressureInHg == null && visibilityMiles == null && windChillF == null && heatIndexF == null

    fun isRecent(nowMs: Long): Boolean = observedAtMs?.let { nowMs - it < RECENT_MS } ?: false

    private companion object {
        const val RECENT_MS = 90L * 60 * 1000
    }
}
