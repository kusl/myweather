package com.kusl.myweather.ui.dashboard

import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.data.location.LocationResult
import com.kusl.myweather.domain.model.AreaWeather
import com.kusl.myweather.ui.feedback.FeedbackCue

enum class LocationStatus { Idle, Requesting, PermissionDenied, ServicesDisabled, TimedOut, Unavailable }

data class DashboardPage(val key: String, val title: String, val point: GeoPoint, val savedUid: String?)

data class PageContent(
    val isLoading: Boolean = false,
    val area: AreaWeather? = null,
    val home: AreaWeather? = null,
    val message: String? = null,
) {
    val isRecentered: Boolean get() = home != null
}

data class DashboardUiState(
    val pages: List<DashboardPage> = emptyList(),
    val selectedKey: String? = null,
    val contents: Map<String, PageContent> = emptyMap(),
    val locationStatus: LocationStatus = LocationStatus.Idle,
    val fix: LocationResult.Available? = null,
    val isStarting: Boolean = true,
) {
    val current: PageContent get() = contents[selectedKey] ?: PageContent()
    val selectedPage: DashboardPage? get() = pages.firstOrNull { it.key == selectedKey }
    val isLoading: Boolean get() = current.isLoading
    val area: AreaWeather? get() = current.area
    val message: String? get() = current.message
    val offline: Boolean get() = area?.freshness?.isStale == true
    val isRequestingLocation: Boolean get() = locationStatus == LocationStatus.Requesting
}

sealed interface DashboardEvent {
    data class Message(val text: String) : DashboardEvent
    data class Cue(val cue: FeedbackCue) : DashboardEvent
}
