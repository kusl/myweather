package com.kusl.myweather.ui.dashboard

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kusl.myweather.core.WeatherTimeFormatter
import com.kusl.myweather.domain.model.DataOrigin
import com.kusl.myweather.domain.model.Freshness
import com.kusl.myweather.ui.AppIcons
import com.kusl.myweather.ui.theme.LocalDarkSky
import com.kusl.myweather.ui.theme.LocalMotion

private const val MAX_DOTS = 8

@Composable
fun DashboardTopBar(
    state: DashboardUiState,
    title: String,
    times: WeatherTimeFormatter,
    isScrolled: Boolean,
    onUseLocation: () -> Unit,
    onSearch: () -> Unit,
    onRefresh: () -> Unit,
    onSelectPage: (String) -> Unit,
    onManageLocations: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val veil by animateFloatAsState(if (isScrolled) 1f else 0f, tween(220), label = "header veil")
    val surface = MaterialTheme.colorScheme.surface
    Row(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                drawRect(
                    Brush.verticalGradient(
                        listOf(surface.copy(alpha = 0.78f * veil), surface.copy(alpha = 0.55f * veil), Color.Transparent),
                    ),
                )
            }
            .statusBarsPadding()
            .padding(start = 12.dp, end = 4.dp, bottom = 6.dp)
            .heightIn(min = 60.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            PlaceMenu(state, title, onSelectPage, onManageLocations)
            Row(
                modifier = Modifier.padding(start = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                state.area?.freshness?.takeIf { it.retrievedAtMs > 0 }?.let { FreshnessLabel(it, times) }
                PageDots(state)
            }
        }
        IconButton(onClick = onUseLocation, enabled = !state.isRequestingLocation) {
            BusyIcon(state.isRequestingLocation) {
                Icon(AppIcons.MyLocation, contentDescription = "Use my location")
            }
        }
        IconButton(onClick = onSearch) { Icon(AppIcons.Search, contentDescription = "Enter coordinates") }
        IconButton(onClick = onRefresh, enabled = state.selectedKey != null && !state.isLoading) {
            BusyIcon(state.isLoading) {
                Icon(AppIcons.Refresh, contentDescription = if (state.isLoading) "Refreshing" else "Refresh")
            }
        }
    }
}

@Composable
private fun PlaceMenu(
    state: DashboardUiState,
    title: String,
    onSelectPage: (String) -> Unit,
    onManageLocations: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .clip(MaterialTheme.shapes.small)
                .clickable(onClickLabel = "Choose a location", role = Role.Button, onClick = { open = true })
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(AppIcons.ExpandMore, contentDescription = null)
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            state.pages.forEach { page ->
                DropdownMenuItem(
                    text = { Text(state.titleOf(page)) },
                    leadingIcon = {
                        Icon(
                            imageVector = AppIcons.LocationOn,
                            contentDescription = if (page.key == state.selectedKey) "Showing now" else null,
                            tint = if (page.key == state.selectedKey) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outline
                            },
                        )
                    },
                    onClick = {
                        open = false
                        onSelectPage(page.key)
                    },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Manage locations") },
                leadingIcon = { Icon(AppIcons.ListView, contentDescription = null) },
                onClick = {
                    open = false
                    onManageLocations()
                },
            )
        }
    }
}

@Composable
private fun FreshnessLabel(freshness: Freshness, times: WeatherTimeFormatter) {
    val dark = LocalDarkSky.current
    val (word, color) = when (freshness.origin) {
        DataOrigin.Network -> "Live" to if (dark) Color(0xFF6FDC9C) else Color(0xFF0F6B3C)
        DataOrigin.Cache -> "Cached" to if (dark) Color(0xFF9BD1F7) else Color(0xFF0B5C94)
        DataOrigin.Stale -> "Offline" to if (dark) Color(0xFFFFB454) else Color(0xFF8F4600)
    }
    val spoken = when (freshness.origin) {
        DataOrigin.Network -> "Live forecast, updated ${times.age(freshness.retrievedAtMs)}"
        DataOrigin.Cache -> "Saved forecast, updated ${times.age(freshness.retrievedAtMs)}"
        DataOrigin.Stale -> "Offline. Forecast is from ${times.age(freshness.retrievedAtMs)} and may be out of date"
    }
    Row(
        modifier = Modifier.clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(
            text = "$word \u00B7 ${times.compactAge(freshness.retrievedAtMs)}",
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
        )
    }
}

@Composable
private fun PageDots(state: DashboardUiState) {
    val count = state.pages.size
    if (count < 2) return
    val selected = state.pages.indexOfFirst { it.key == state.selectedKey }
    val ink = MaterialTheme.colorScheme.onSurface
    val spoken = "Location ${selected + 1} of $count"
    if (count > MAX_DOTS) {
        Text(
            text = "${selected + 1}/$count",
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.clearAndSetSemantics { contentDescription = spoken },
        )
        return
    }
    Row(
        modifier = Modifier.clearAndSetSemantics { contentDescription = spoken },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { index ->
            val active = index == selected
            Box(
                Modifier
                    .size(if (active) 7.dp else 5.dp)
                    .clip(CircleShape)
                    .background(ink.copy(alpha = if (active) 1f else 0.38f)),
            )
        }
    }
}

@Composable
private fun BusyIcon(busy: Boolean, icon: @Composable () -> Unit) {
    val angle = spin(busy && !LocalMotion.current.reduced)
    Box(Modifier.graphicsLayer { rotationZ = angle.value }) { icon() }
}

@Composable
private fun spin(active: Boolean): State<Float> {
    if (!active) return rememberUpdatedState(0f)
    return rememberInfiniteTransition(label = "busy").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1_100, easing = LinearEasing)),
        label = "busy angle",
    )
}

internal fun DashboardUiState.titleOf(page: DashboardPage): String {
    if (page.savedUid != null) return page.title
    val content = contents[page.key]
    return (content?.home ?: content?.area)?.metadata?.displayName ?: page.title
}
