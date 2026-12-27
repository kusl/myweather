package com.kusl.myweather.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.kusl.myweather.data.location.LocationReadiness
import com.kusl.myweather.data.network.NetworkStatus
import com.kusl.myweather.ui.theme.LocalDarkSky

private enum class Signal { Good, Neutral, Attention }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReadinessChips(location: LocationReadiness, network: NetworkStatus, modifier: Modifier = Modifier) {
    val (locationText, locationSignal) = when (location) {
        LocationReadiness.Ready -> "Precise location ready" to Signal.Good
        LocationReadiness.Approximate -> "Approximate location ready" to Signal.Good
        LocationReadiness.NotAsked -> "Location not asked" to Signal.Neutral
        LocationReadiness.Denied -> "Location denied" to Signal.Neutral
        LocationReadiness.ServicesOff -> "Location services off" to Signal.Attention
        LocationReadiness.Unavailable -> "Location unavailable" to Signal.Attention
    }
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StatusPill(locationText, locationSignal)
        StatusPill(network.label, if (network == NetworkStatus.Offline) Signal.Attention else Signal.Good)
        StatusPill("NWS only \u00B7 Zero tracking", Signal.Good)
    }
}

@Composable
private fun StatusPill(text: String, signal: Signal) {
    val dark = LocalDarkSky.current
    val color = when (signal) {
        Signal.Good -> if (dark) Color(0xFF6FDC9C) else Color(0xFF14804A)
        Signal.Neutral -> MaterialTheme.colorScheme.outline
        Signal.Attention -> if (dark) Color(0xFFFFB454) else Color(0xFFB35900)
    }
    Pill(text) { Box(Modifier.size(8.dp).clip(CircleShape).background(color)) }
}
