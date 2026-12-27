package com.kusl.myweather.ui.dashboard

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kusl.myweather.core.TimeSource
import com.kusl.myweather.core.WeatherTimeFormatter
import com.kusl.myweather.domain.model.ForecastPeriod
import com.kusl.myweather.domain.model.WeatherAlert
import com.kusl.myweather.ui.components.PeriodDetailSheet
import com.kusl.myweather.ui.components.SceneState
import com.kusl.myweather.ui.components.WeatherToastHost
import com.kusl.myweather.ui.components.rememberNow
import com.kusl.myweather.ui.components.showToast
import com.kusl.myweather.ui.feedback.LocalWeatherFeedback
import com.kusl.myweather.ui.theme.LocalMotion
import java.time.ZoneId
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

private val HeaderHeight = 72.dp

@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    fallbackDaytime: Boolean,
    bottomPadding: PaddingValues,
    onSceneChange: (SceneState) -> Unit,
    onManageLocations: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val now = rememberNow()
    val zoneId = state.area?.metadata?.timeZone
    val zone = remember(zoneId) { WeatherTimeFormatter.zoneOrDefault(zoneId, ZoneId.systemDefault()) }
    val times = remember(zone, now) { WeatherTimeFormatter(zone, TimeSource { now }) }
    val toasts = remember { SnackbarHostState() }
    var selectedPeriod by remember { mutableStateOf<ForecastPeriod?>(null) }
    var searching by remember { mutableStateOf(false) }
    val location = rememberLocationRequests(viewModel)
    val context = LocalContext.current
    val padding = PaddingValues(
        top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + HeaderHeight,
        bottom = bottomPadding.calculateBottomPadding(),
    )

    DashboardEvents(viewModel, toasts)
    LifecycleResumeEffect(viewModel) {
        viewModel.ensureFresh()
        onPauseOrDispose { }
    }
    BackHandler(enabled = state.current.isRecentered) { viewModel.returnHome() }

    val sky = state.area?.reading(now)?.sky
    val reportScene by rememberUpdatedState(onSceneChange)
    LaunchedEffect(sky) { if (sky != null) reportScene(SceneState(sky.condition.scene, sky.isDaytime)) }

    val actions = remember(viewModel, context, location) {
        DashboardActions(
            onRefresh = viewModel::refresh,
            onSearch = { searching = true },
            onPeriodSelected = { selectedPeriod = it },
            onTileSelected = { viewModel.recenterOnGrid(it.grid) },
            onReturnHome = viewModel::returnHome,
            onUsePreciseLocation = location.askForPrecise,
            onCopyAlert = { context.copyAlert(it) },
            onShareAlert = { context.shareAlert(it) },
        )
    }

    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Box(Modifier.fillMaxSize()) {
            var isScrolled by remember { mutableStateOf(false) }
            if (state.pages.isEmpty()) {
                if (!state.isStarting) {
                    WelcomeHero(
                        isLocating = state.isRequestingLocation,
                        isDaytime = fallbackDaytime,
                        padding = PaddingValues(
                            top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
                            bottom = padding.calculateBottomPadding(),
                        ),
                        onUseLocation = location.locate,
                        onEnterCoordinates = { searching = true },
                    )
                }
            } else {
                ForecastPager(
                    state = state,
                    now = now,
                    padding = padding,
                    actions = actions,
                    onSelect = viewModel::select,
                    onScrolled = { isScrolled = it },
                )
                DashboardTopBar(
                    state = state,
                    title = headline(state),
                    times = times,
                    isScrolled = isScrolled,
                    onUseLocation = location.locate,
                    onSearch = { searching = true },
                    onRefresh = viewModel::refresh,
                    onSelectPage = viewModel::select,
                    onManageLocations = onManageLocations,
                )
            }
            WeatherToastHost(
                state = toasts,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = padding.calculateBottomPadding()),
            )
        }
    }

    selectedPeriod?.let { period -> PeriodDetailSheet(period, times, onDismiss = { selectedPeriod = null }) }
    if (searching) {
        CoordinateSheet(
            onDismiss = { searching = false },
            onPicked = { point ->
                searching = false
                viewModel.load(point)
            },
        )
    }
}

private fun headline(state: DashboardUiState): String {
    if (state.current.isRecentered) return state.area?.metadata?.displayName.orEmpty()
    return state.selectedPage?.let(state::titleOf).orEmpty()
}

@Composable
private fun ForecastPager(
    state: DashboardUiState,
    now: Long,
    padding: PaddingValues,
    actions: DashboardActions,
    onSelect: (String) -> Unit,
    onScrolled: (Boolean) -> Unit,
) {
    val pages = state.pages
    val pagerState = rememberPagerState(
        initialPage = pages.indexOfFirst { it.key == state.selectedKey }.coerceAtLeast(0),
    ) { pages.size }
    FollowSelection(state, pagerState, onSelect)

    HorizontalPager(
        state = pagerState,
        key = { index -> pages.getOrNull(index)?.key ?: index },
        beyondViewportPageCount = 0,
        modifier = Modifier.fillMaxSize(),
    ) { index ->
        val page = pages.getOrNull(index) ?: return@HorizontalPager
        val content = state.contents[page.key] ?: PageContent()
        val zoneId = content.area?.metadata?.timeZone
        val times = remember(zoneId, now) {
            WeatherTimeFormatter(WeatherTimeFormatter.zoneOrDefault(zoneId), TimeSource { now })
        }
        val listState = rememberLazyListState()
        val scrolled by rememberScrolled(listState)
        val report by rememberUpdatedState(onScrolled)
        if (page.key == state.selectedKey) LaunchedEffect(scrolled) { report(scrolled) }
        DashboardPageBody(content, state.fix, times, now, listState, scrolled, padding, actions)
    }
}

@Composable
private fun rememberScrolled(listState: LazyListState) = remember(listState) {
    derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 }
}

@Composable
private fun FollowSelection(state: DashboardUiState, pagerState: PagerState, onSelect: (String) -> Unit) {
    val still = LocalMotion.current.reduced
    val pages by rememberUpdatedState(state.pages)
    val select by rememberUpdatedState(onSelect)
    LaunchedEffect(state.selectedKey, state.pages) {
        val target = state.pages.indexOfFirst { it.key == state.selectedKey }
        if (target < 0 || target == pagerState.currentPage) return@LaunchedEffect
        if (still) pagerState.scrollToPage(target) else pagerState.animateScrollToPage(target)
    }
    LaunchedEffect(pagerState) {
        var settledKey: String? = pages.getOrNull(pagerState.currentPage)?.key
        snapshotFlow { if (pagerState.isScrollInProgress) null else pagerState.settledPage }
            .filterNotNull()
            .collect { index ->
                val key = pages.getOrNull(index)?.key
                if (key != null && key != settledKey) {
                    settledKey = key
                    select(key)
                }
            }
    }
}

@Composable
private fun DashboardEvents(viewModel: DashboardViewModel, toasts: SnackbarHostState) {
    val feedback = LocalWeatherFeedback.current
    LaunchedEffect(viewModel, toasts, feedback) {
        viewModel.events.collect { event ->
            when (event) {
                is DashboardEvent.Cue -> feedback.perform(event.cue)
                is DashboardEvent.Message -> launch { toasts.showToast(event.text) }
            }
        }
    }
}

private data class LocationRequests(val locate: () -> Unit, val askForPrecise: () -> Unit)

private val LocationPermissions =
    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

@Composable
private fun rememberLocationRequests(viewModel: DashboardViewModel): LocationRequests {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        viewModel.onLocationPermissionAnswered()
    }
    return remember(viewModel, launcher) {
        LocationRequests(
            locate = {
                if (viewModel.shouldAskForLocation()) {
                    viewModel.onLocationPermissionRequested()
                    launcher.launch(LocationPermissions)
                } else {
                    viewModel.requestDeviceLocation()
                }
            },
            askForPrecise = {
                viewModel.onLocationPermissionRequested(isUpgrade = true)
                launcher.launch(LocationPermissions)
            },
        )
    }
}

private fun Context.copyAlert(alert: WeatherAlert) {
    getSystemService(ClipboardManager::class.java)
        ?.setPrimaryClip(ClipData.newPlainText(alert.event, alert.verbatimText()))
}

private fun Context.shareAlert(alert: WeatherAlert) {
    val intent = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, alert.event)
        .putExtra(Intent.EXTRA_TEXT, alert.verbatimText())
    try {
        startActivity(Intent.createChooser(intent, alert.event))
    } catch (_: ActivityNotFoundException) {
        copyAlert(alert)
    }
}
