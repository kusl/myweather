package com.kusl.myweather.di

import android.content.Context
import android.content.res.AssetManager
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.room.Room
import com.kusl.myweather.data.SavedLocationRepository
import com.kusl.myweather.data.WeatherRepositoryImpl
import com.kusl.myweather.data.backup.BackupFileGateway
import com.kusl.myweather.data.backup.SavedLocationBackupService
import com.kusl.myweather.data.cache.CacheManager
import com.kusl.myweather.data.local.Migrations
import com.kusl.myweather.data.local.WeatherDatabase
import com.kusl.myweather.data.location.LocationProvider
import com.kusl.myweather.data.map.BundledBasemap
import com.kusl.myweather.data.network.ConnectivityObserver
import com.kusl.myweather.data.remote.NetworkModule
import com.kusl.myweather.data.remote.UserAgentProvider
import com.kusl.myweather.data.settings.AppSettings
import com.kusl.myweather.data.settings.SettingsRepository
import com.kusl.myweather.data.settings.SettingsRepositoryImpl
import com.kusl.myweather.domain.Basemap
import com.kusl.myweather.domain.WeatherRepository
import com.kusl.myweather.ui.backup.BackupViewModel
import com.kusl.myweather.ui.dashboard.DashboardViewModel
import com.kusl.myweather.ui.feedback.WeatherFeedback
import com.kusl.myweather.ui.feedback.WeatherFeedbackController
import com.kusl.myweather.ui.locations.LocationsViewModel
import com.kusl.myweather.ui.settings.SettingsViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AppContainer(context: Context) {

    private val appContext = context.applicationContext
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val database: WeatherDatabase =
        Room.databaseBuilder(appContext, WeatherDatabase::class.java, WeatherDatabase.NAME)
            .addMigrations(*Migrations.ALL)
            .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
            .build()

    private val settingsRepository: SettingsRepository = SettingsRepositoryImpl(appContext)
    private val locationProvider = LocationProvider(appContext)
    private val connectivity = ConnectivityObserver(appContext)
    private val userAgentProvider = UserAgentProvider()

    private val weatherRepository: WeatherRepository = WeatherRepositoryImpl(
        api = NetworkModule.nwsApi(NetworkModule.okHttpClient(userAgentProvider, database.httpCacheDao())),
        pointDao = database.pointMetadataDao(),
        forecastDao = database.forecastCacheDao(),
    )
    private val savedLocationRepository = SavedLocationRepository(database.savedLocationDao())
    private val cacheManager = CacheManager(database.cacheMaintenanceDao())
    private val backupFiles =
        BackupFileGateway(appContext.contentResolver, SavedLocationBackupService(savedLocationRepository))

    val appSettings: StateFlow<AppSettings?> =
        settingsRepository.appSettings.stateIn(appScope, SharingStarted.Eagerly, null)

    val basemap: Basemap = BundledBasemap { appContext.assets.open(BundledBasemap.FILE, AssetManager.ACCESS_RANDOM) }

    val feedback: WeatherFeedback = WeatherFeedbackController(appContext, settingsRepository, appScope)

    init {
        appScope.launch { settingsRepository.userAgent.collect(userAgentProvider::update) }
    }

    val viewModelFactory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            DashboardViewModel(weatherRepository, locationProvider, settingsRepository, savedLocationRepository)
        }
        initializer {
            LocationsViewModel(savedLocationRepository, settingsRepository, weatherRepository, locationProvider)
        }
        initializer { SettingsViewModel(settingsRepository, cacheManager, locationProvider, connectivity.status) }
        initializer { BackupViewModel(backupFiles) }
    }
}
