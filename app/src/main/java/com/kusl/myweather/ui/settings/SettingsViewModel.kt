package com.kusl.myweather.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kusl.myweather.data.cache.CacheManager
import com.kusl.myweather.data.local.entity.CacheStats
import com.kusl.myweather.data.location.LocationReadiness
import com.kusl.myweather.data.location.LocationSource
import com.kusl.myweather.data.network.NetworkStatus
import com.kusl.myweather.data.remote.UserAgentProvider
import com.kusl.myweather.data.settings.AppSettings
import com.kusl.myweather.data.settings.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val settings: SettingsRepository,
    private val cache: CacheManager,
    private val locationSource: LocationSource,
    network: Flow<NetworkStatus>,
) : ViewModel() {

    private val checks = MutableStateFlow(0)

    val appSettings: StateFlow<AppSettings> = settings.appSettings.held(AppSettings())
    val userAgent: StateFlow<String> = settings.userAgent.held(UserAgentProvider.DEFAULT)
    val neighborhoodRadius: StateFlow<Int> = settings.neighborhoodRadius.held(SettingsRepository.DEFAULT_RADIUS)
    val cacheStats: StateFlow<CacheStats> = cache.stats.held(CacheStats())
    val networkStatus: StateFlow<NetworkStatus> = network.held(NetworkStatus.Offline)
    val locationReadiness: StateFlow<LocationReadiness> =
        combine(settings.appSettings.map { it.hasAskedForLocation }, checks) { asked, _ ->
            locationSource.readiness(asked)
        }.held(LocationReadiness.NotAsked)

    fun recheckReadiness() {
        checks.value++
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { settings.update(transform) }
    }

    fun setUserAgent(value: String) {
        viewModelScope.launch { settings.setUserAgent(value) }
    }

    fun setNeighborhoodRadius(value: Int) {
        viewModelScope.launch { settings.setNeighborhoodRadius(value) }
    }

    fun clearCache() {
        viewModelScope.launch { cache.clear() }
    }

    private fun <T> Flow<T>.held(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)
}
