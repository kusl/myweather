package com.kusl.myweather.ui.components

import com.kusl.myweather.core.UnitFormatter
import com.kusl.myweather.core.WeatherTimeFormatter
import com.kusl.myweather.data.location.LocationResult
import com.kusl.myweather.domain.model.TilePosition
import com.kusl.myweather.domain.model.temperatureF

private const val FIX_SHOWN_MS = 10L * 60 * 1000
private const val FIX_AGES_AFTER_MS = 2L * 60 * 1000

internal fun LocationResult.Available.isCurrent(nowMs: Long): Boolean =
    fixTimeMs?.let { nowMs - it < FIX_SHOWN_MS } ?: false

internal fun describePosition(
    position: TilePosition,
    fix: LocationResult.Available?,
    units: UnitFormatter,
    times: WeatherTimeFormatter,
    nowMs: Long,
): String {
    val side = position.side.name.lowercase()
    val distance = units.roughly(position.edgeMeters)
    val margin = fix?.accuracyMeters?.let { units.roughly(it.toDouble()) }
    val isGuess = fix?.isPrecise == false
    val choices = if (position.squaresInReach == 2) "either square" else "any of ${position.squaresInReach} squares"
    val where = when {
        fix == null -> "The pin is $distance from the $side edge of its square."
        isGuess ->
            "Your location is approximate${margin?.let { ", good to $it" }.orEmpty()}, so this square is a best guess."
        position.squaresInReach > 1 ->
            "You're near the $side edge. Your position is good to $margin, so you could be in $choices."
        else -> "You're $distance from the $side edge of your square."
    }
    val next = position.across?.forecast?.currentAt(nowMs)?.takeUnless { isGuess }?.let {
        "Next square $side: ${units.degrees(it.temperatureF)}, ${it.shortForecast}."
    }
    val age = fix?.fixTimeMs?.takeIf { nowMs - it >= FIX_AGES_AFTER_MS }?.let { "Position from ${times.age(it)}." }
    return listOfNotNull(where, next, age).joinToString(" ")
}
