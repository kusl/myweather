package com.kusl.myweather.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kusl.myweather.R
import com.kusl.myweather.core.DistanceUnit
import com.kusl.myweather.core.PressureUnit
import com.kusl.myweather.core.TemperatureUnit
import com.kusl.myweather.core.UnitPreferences
import com.kusl.myweather.core.WindUnit
import com.kusl.myweather.data.local.entity.CacheStats
import com.kusl.myweather.data.remote.UserAgentProvider
import com.kusl.myweather.data.remote.UserAgentRules
import com.kusl.myweather.data.settings.AppSettings
import com.kusl.myweather.data.settings.SettingsRepository
import com.kusl.myweather.data.settings.ThemeMode
import com.kusl.myweather.ui.backup.BackupLaunchers
import com.kusl.myweather.ui.backup.BackupViewModel
import com.kusl.myweather.ui.backup.rememberBackupLaunchers
import com.kusl.myweather.ui.components.GlassCard
import com.kusl.myweather.ui.components.ReadinessChips
import com.kusl.myweather.ui.components.WeatherToastHost
import com.kusl.myweather.ui.components.showToast
import com.kusl.myweather.ui.feedback.FeedbackCue
import com.kusl.myweather.ui.feedback.LocalWeatherFeedback
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: SettingsViewModel, backupViewModel: BackupViewModel, bottomPadding: PaddingValues) {
    val settings by viewModel.appSettings.collectAsStateWithLifecycle()
    val radius by viewModel.neighborhoodRadius.collectAsStateWithLifecycle()
    val userAgent by viewModel.userAgent.collectAsStateWithLifecycle()
    val cache by viewModel.cacheStats.collectAsStateWithLifecycle()
    val network by viewModel.networkStatus.collectAsStateWithLifecycle()
    val location by viewModel.locationReadiness.collectAsStateWithLifecycle()
    val toasts = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val backup = rememberBackupLaunchers(backupViewModel, toasts)

    LifecycleResumeEffect(viewModel) {
        viewModel.recheckReadiness()
        onPauseOrDispose { }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
            LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = bottomPadding.calculateBottomPadding() + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item(key = "readiness") {
                    SettingsCard("Status") { ReadinessChips(location, network) }
                }
                item(key = "units") { UnitsCard(settings.units) { viewModel.update { app -> app.copy(units = it) } } }
                item(key = "look") { AppearanceCard(settings, viewModel::update) }
                item(key = "feedback") { FeedbackCard(settings, viewModel::update) }
                item(key = "radius") { NeighborhoodCard(radius, viewModel::setNeighborhoodRadius) }
                item(key = "data") {
                    DataCard(
                        stats = cache,
                        backup = backup,
                        onClear = {
                            viewModel.clearCache()
                            scope.launch { toasts.showToast("Saved forecasts cleared.") }
                        },
                    )
                }
                item(key = "agent") {
                    UserAgentCard(userAgent) {
                        viewModel.setUserAgent(it)
                        scope.launch { toasts.showToast("User-Agent saved.") }
                    }
                }
                item(key = "diagnostics") { DiagnosticsCard() }
                item(key = "about") {
                    Text(
                        text = stringResource(R.string.about_privacy),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
        }
        WeatherToastHost(
            state = toasts,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = bottomPadding.calculateBottomPadding()),
        )
    }
}

@Composable
internal fun SettingsCard(title: String, content: @Composable () -> Unit) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}

@Composable
private fun UnitsCard(units: UnitPreferences, onChange: (UnitPreferences) -> Unit) {
    SettingsCard("Units") {
        Choice("Temperature", TemperatureUnit.entries, units.temperature, { it.symbol }) {
            onChange(units.copy(temperature = it))
        }
        Choice("Wind", WindUnit.entries, units.wind, { it.symbol }) { onChange(units.copy(wind = it)) }
        Choice("Pressure", PressureUnit.entries, units.pressure, { it.symbol }) { onChange(units.copy(pressure = it)) }
        Choice("Distance", DistanceUnit.entries, units.distance, { it.symbol }) { onChange(units.copy(distance = it)) }
    }
}

@Composable
private fun AppearanceCard(settings: AppSettings, onUpdate: ((AppSettings) -> AppSettings) -> Unit) {
    SettingsCard("Look and motion") {
        Choice("Theme", ThemeMode.entries, settings.themeMode, { it.label }) { mode ->
            onUpdate { it.copy(themeMode = mode) }
        }
        Toggle("Living sky", "Paint the background to match the weather.", settings.skyBackdrop) { on ->
            onUpdate { it.copy(skyBackdrop = on) }
        }
        Toggle("Wallpaper colors", "Take accent colors from your wallpaper.", settings.dynamicColor) { on ->
            onUpdate { it.copy(dynamicColor = on) }
        }
        Toggle(
            title = "Reduce motion",
            note = "Hold the sky still and swap springs for quick fades. Turns on by itself when Android animations are off.",
            checked = settings.reduceMotion,
        ) { on -> onUpdate { it.copy(reduceMotion = on) } }
    }
}

@Composable
private fun FeedbackCard(settings: AppSettings, onUpdate: ((AppSettings) -> AppSettings) -> Unit) {
    SettingsCard("Feedback") {
        Toggle("Haptics", "Small taps when you scrub, refresh and explore.", settings.haptics) { on ->
            onUpdate { it.copy(haptics = on) }
        }
        Toggle("Sound effects", "Soft chimes made on your phone. Off unless you want them.", settings.sound) { on ->
            onUpdate { it.copy(sound = on) }
        }
    }
}

@Composable
private fun NeighborhoodCard(radius: Int, onChange: (Int) -> Unit) {
    SettingsCard(stringResource(R.string.neighborhood_radius_label)) {
        Text(stringResource(R.string.neighborhood_radius_help), style = MaterialTheme.typography.bodyMedium)
        val sizes = (SettingsRepository.MIN_RADIUS..SettingsRepository.MAX_RADIUS).toList()
        Choice(null, sizes, radius, { "${2 * it + 1}\u00D7${2 * it + 1}" }, onChange)
    }
}

@Composable
private fun DataCard(stats: CacheStats, backup: BackupLaunchers, onClear: () -> Unit) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    SettingsCard("Data on this phone") {
        Text(
            text = "${stats.entries} saved weather responses, about ${size(stats.approxBytes)}.",
            style = MaterialTheme.typography.bodyMedium,
        )
        TextButton(onClick = { confirming = true }, enabled = stats.entries > 0) { Text("Clear saved weather") }
        Text(
            text = "Saved locations never leave this phone unless you export them.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = backup.export) { Text("Export locations") }
            TextButton(onClick = backup.import) { Text("Import locations") }
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Clear saved weather?") },
            text = {
                Text(
                    "Forecasts won't be available offline until you load them again. " +
                        "Your saved locations and settings stay.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirming = false
                        onClear()
                    },
                ) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun UserAgentCard(saved: String, onSave: (String) -> Unit) {
    var draft by rememberSaveable(saved) { mutableStateOf(saved) }
    val problem = UserAgentRules.problem(draft)
    SettingsCard(stringResource(R.string.user_agent_label)) {
        Text(stringResource(R.string.user_agent_help), style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            label = { Text(stringResource(R.string.user_agent_label)) },
            isError = problem != null,
            supportingText = {
                Text(
                    problem?.explanation
                        ?: if (UserAgentRules.hasContact(draft)) "Includes a contact." else "Tip: add an email or a web address.",
                )
            },
            minLines = 2,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onSave(draft) }, enabled = problem == null && draft.trim() != saved) {
                Text(stringResource(R.string.save))
            }
            TextButton(
                onClick = {
                    draft = UserAgentProvider.DEFAULT
                    onSave(UserAgentProvider.DEFAULT)
                },
                enabled = saved != UserAgentProvider.DEFAULT || draft != UserAgentProvider.DEFAULT,
            ) { Text("Reset to default") }
        }
    }
}

@Composable
private fun <T> Choice(
    title: String?,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    val feedback = LocalWeatherFeedback.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (title != null) Text(title, style = MaterialTheme.typography.titleSmall)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = option == selected,
                    onClick = {
                        feedback.perform(FeedbackCue.Toggle)
                        onSelect(option)
                    },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                ) { Text(label(option)) }
            }
        }
    }
}

@Composable
private fun Toggle(title: String, note: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val feedback = LocalWeatherFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch) {
                feedback.perform(FeedbackCue.Toggle)
                onChange(it)
            }
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

private fun size(bytes: Long): String = when {
    bytes < 1024 -> "$bytes bytes"
    bytes < 1024 * 1024 -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}
