package com.kusl.myweather.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.kusl.myweather.core.Telemetry
import com.kusl.myweather.core.UnitPreferences
import com.kusl.myweather.data.remote.UserAgentRules
import com.kusl.myweather.data.settings.SettingsRepository.Companion.DEFAULT_RADIUS
import com.kusl.myweather.data.settings.SettingsRepository.Companion.MAX_RADIUS
import com.kusl.myweather.data.settings.SettingsRepository.Companion.MIN_RADIUS
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepositoryImpl(context: Context) : SettingsRepository {

    private val store = context.applicationContext.settingsDataStore

    private val preferences: Flow<Preferences> = store.data.catch { failure ->
        if (failure !is IOException) throw failure
        Telemetry.e("Settings", "settings unreadable; using defaults", failure)
        emit(emptyPreferences())
    }

    override val userAgent: Flow<String> =
        preferences.map { UserAgentRules.sanitize(it[USER_AGENT].orEmpty()) }.distinctUntilChanged()

    override val neighborhoodRadius: Flow<Int> =
        preferences.map { (it[RADIUS] ?: DEFAULT_RADIUS).coerceIn(MIN_RADIUS, MAX_RADIUS) }.distinctUntilChanged()

    override val appSettings: Flow<AppSettings> = preferences.map { it.toAppSettings() }.distinctUntilChanged()

    override suspend fun setUserAgent(value: String) {
        store.edit { it[USER_AGENT] = UserAgentRules.sanitize(value) }
    }

    override suspend fun setNeighborhoodRadius(value: Int) {
        store.edit { it[RADIUS] = value.coerceIn(MIN_RADIUS, MAX_RADIUS) }
    }

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.edit { it.write(transform(it.toAppSettings())) }
    }

    private fun Preferences.toAppSettings(): AppSettings {
        val defaults = AppSettings()
        return AppSettings(
            units = UnitPreferences(
                temperature = enumOr(TEMPERATURE, defaults.units.temperature),
                wind = enumOr(WIND, defaults.units.wind),
                pressure = enumOr(PRESSURE, defaults.units.pressure),
                distance = enumOr(DISTANCE, defaults.units.distance),
            ),
            themeMode = enumOr(THEME, defaults.themeMode),
            dynamicColor = this[DYNAMIC_COLOR] ?: defaults.dynamicColor,
            reduceMotion = this[REDUCE_MOTION] ?: defaults.reduceMotion,
            skyBackdrop = this[SKY_BACKDROP] ?: defaults.skyBackdrop,
            haptics = this[HAPTICS] ?: defaults.haptics,
            sound = this[SOUND] ?: defaults.sound,
            defaultLocationUid = this[DEFAULT_LOCATION],
            hasAskedForLocation = this[ASKED_FOR_LOCATION] ?: defaults.hasAskedForLocation,
            hasAskedForPreciseLocation = this[ASKED_FOR_PRECISE_LOCATION] ?: defaults.hasAskedForPreciseLocation,
        )
    }

    private fun MutablePreferences.write(settings: AppSettings) {
        this[TEMPERATURE] = settings.units.temperature.name
        this[WIND] = settings.units.wind.name
        this[PRESSURE] = settings.units.pressure.name
        this[DISTANCE] = settings.units.distance.name
        this[THEME] = settings.themeMode.name
        this[DYNAMIC_COLOR] = settings.dynamicColor
        this[REDUCE_MOTION] = settings.reduceMotion
        this[SKY_BACKDROP] = settings.skyBackdrop
        this[HAPTICS] = settings.haptics
        this[SOUND] = settings.sound
        this[ASKED_FOR_LOCATION] = settings.hasAskedForLocation
        this[ASKED_FOR_PRECISE_LOCATION] = settings.hasAskedForPreciseLocation
        val uid = settings.defaultLocationUid
        if (uid == null) remove(DEFAULT_LOCATION) else this[DEFAULT_LOCATION] = uid
    }

    private inline fun <reified T : Enum<T>> Preferences.enumOr(key: Preferences.Key<String>, default: T): T {
        val stored = this[key] ?: return default
        return enumValues<T>().firstOrNull { it.name == stored } ?: default
    }

    private companion object {
        val USER_AGENT = stringPreferencesKey("nws_user_agent")
        val RADIUS = intPreferencesKey("neighborhood_radius")
        val TEMPERATURE = stringPreferencesKey("unit_temperature")
        val WIND = stringPreferencesKey("unit_wind")
        val PRESSURE = stringPreferencesKey("unit_pressure")
        val DISTANCE = stringPreferencesKey("unit_distance")
        val THEME = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val REDUCE_MOTION = booleanPreferencesKey("reduce_motion")
        val SKY_BACKDROP = booleanPreferencesKey("sky_backdrop")
        val HAPTICS = booleanPreferencesKey("haptics")
        val SOUND = booleanPreferencesKey("sound")
        val DEFAULT_LOCATION = stringPreferencesKey("default_location_uid")
        val ASKED_FOR_LOCATION = booleanPreferencesKey("asked_for_location")
        val ASKED_FOR_PRECISE_LOCATION = booleanPreferencesKey("asked_for_precise_location")
    }
}
