package com.kusl.myweather.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.blur.BlurRadiusSpec
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.kusl.myweather.core.WeatherTimeFormatter
import com.kusl.myweather.data.location.LocationResult
import com.kusl.myweather.domain.model.AlertCheck
import com.kusl.myweather.domain.model.AreaWeather
import com.kusl.myweather.domain.model.ForecastPeriod
import com.kusl.myweather.domain.model.WeatherAlert
import com.kusl.myweather.domain.model.WeatherTile
import com.kusl.myweather.ui.components.AlertsBanner
import com.kusl.myweather.ui.components.ConditionsGrid
import com.kusl.myweather.ui.components.ForecastCard
import com.kusl.myweather.ui.components.ForecastSkeleton
import com.kusl.myweather.ui.components.GlassCard
import com.kusl.myweather.ui.components.HourlyChart
import com.kusl.myweather.ui.components.LocationSourcesCard
import com.kusl.myweather.ui.components.TileGrid
import com.kusl.myweather.ui.components.UpcomingPeriods

data class DashboardActions(
    val onRefresh: () -> Unit,
    val onSearch: () -> Unit,
    val onPeriodSelected: (ForecastPeriod) -> Unit,
    val onTileSelected: (WeatherTile) -> Unit,
    val onReturnHome: () -> Unit,
    val onUsePreciseLocation: () -> Unit,
    val onCopyAlert: (WeatherAlert) -> Unit,
    val onShareAlert: (WeatherAlert) -> Unit,
)

@Composable
fun DashboardPageBody(
    content: PageContent,
    fix: LocationResult.Available?,
    times: WeatherTimeFormatter,
    nowMs: Long,
    listState: LazyListState,
    isScrolled: Boolean,
    padding: PaddingValues,
    actions: DashboardActions,
    modifier: Modifier = Modifier,
) {
    val pullState = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = content.isLoading && content.area != null,
        onRefresh = actions.onRefresh,
        state = pullState,
        modifier = modifier.fillMaxSize(),
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = pullState,
                isRefreshing = content.isLoading && content.area != null,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = padding.calculateTopPadding()),
            )
        },
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().blurUnderHeader(isScrolled, padding.calculateTopPadding()),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val area = content.area
            when {
                area != null -> forecastItems(area, content, fix, times, nowMs, actions)
                content.message != null -> item(key = "message") { ProblemCard(content.message, actions) }
                else -> item(key = "skeleton") { ForecastSkeleton() }
            }
        }
    }
}

private fun LazyListScope.forecastItems(
    area: AreaWeather,
    content: PageContent,
    fix: LocationResult.Available?,
    times: WeatherTimeFormatter,
    nowMs: Long,
    actions: DashboardActions,
) {
    if (area.alerts.isNotEmpty() || area.alertCheck.needsAttention()) {
        item(key = "alerts") {
            AlertsBanner(
                alerts = area.alerts,
                check = area.alertCheck,
                times = times,
                nowMs = nowMs,
                onCopy = actions.onCopyAlert,
                onShare = actions.onShareAlert,
                onRetry = actions.onRefresh,
                modifier = Modifier.animateItem(),
            )
        }
    }
    area.reading(nowMs)?.let { reading ->
        item(key = "hero") {
            ForecastCard(
                reading = reading,
                range = area.range(nowMs),
                observation = area.observation,
                times = times,
                onOpenDetails = { actions.onPeriodSelected(reading.period) },
            )
        }
    }
    val hours = area.hourlyFrom(nowMs)
    if (hours.size > 1) {
        item(key = "hourly") { HourlyChart(hours, times, actions.onPeriodSelected, Modifier.animateItem()) }
    }
    area.observation?.let { observation ->
        item(key = "conditions") { ConditionsGrid(observation, times, Modifier.animateItem()) }
    }
    item(key = "neighborhood") {
        TileGrid(
            tiles = area.tiles,
            place = (content.home ?: area).query,
            fix = fix,
            times = times,
            nowMs = nowMs,
            isRecentered = content.isRecentered,
            onTileSelected = actions.onTileSelected,
            onReturn = actions.onReturnHome,
            onUsePreciseLocation = actions.onUsePreciseLocation,
        )
    }
    item(key = "upcoming") {
        UpcomingPeriods(area.primary.upcomingAfter(nowMs), actions.onPeriodSelected)
    }
    item(key = "sources") { LocationSourcesCard(area, times) }
}

private fun AlertCheck.needsAttention(): Boolean = when (this) {
    AlertCheck.NotChecked -> false
    AlertCheck.Failed -> true
    is AlertCheck.Checked -> freshness.isStale
}

@Composable
private fun ProblemCard(message: String, actions: DashboardActions) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(message, style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = actions.onRefresh) { Text("Try again") }
                TextButton(onClick = actions.onSearch) { Text("Enter coordinates") }
            }
        }
    }
}

private fun Modifier.blurUnderHeader(active: Boolean, headerHeight: Dp): Modifier {
    if (!active) return this
    val spec = BlurRadiusSpec.linearGradient(
        start = DpOffset(0.dp, headerHeight * 0.6f),
        end = DpOffset(0.dp, headerHeight * 1.05f),
        startRadius = 20.dp,
        endRadius = 0.dp,
    )
    return blur { blurRadiusSpec = spec }
}
