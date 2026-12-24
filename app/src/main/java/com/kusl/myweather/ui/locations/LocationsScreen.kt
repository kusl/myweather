package com.kusl.myweather.ui.locations

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kusl.myweather.R
import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.core.TimeSource
import com.kusl.myweather.core.WeatherTimeFormatter
import com.kusl.myweather.domain.model.SavedLocation
import com.kusl.myweather.ui.AppIcons
import com.kusl.myweather.ui.backup.BackupLaunchers
import com.kusl.myweather.ui.backup.BackupViewModel
import com.kusl.myweather.ui.backup.rememberBackupLaunchers
import com.kusl.myweather.ui.components.CoordinateField
import com.kusl.myweather.ui.components.GlassCard
import com.kusl.myweather.ui.components.WeatherGlyph
import com.kusl.myweather.ui.components.WeatherToastHost
import com.kusl.myweather.ui.components.rememberNow
import com.kusl.myweather.ui.components.showToast
import com.kusl.myweather.ui.feedback.FeedbackCue
import com.kusl.myweather.ui.feedback.LocalWeatherFeedback
import com.kusl.myweather.ui.theme.LocalUnits
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocationsScreen(
    viewModel: LocationsViewModel,
    backupViewModel: BackupViewModel,
    bottomPadding: PaddingValues,
    onShowOnDashboard: (SavedLocation) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isLocating by viewModel.isLocating.collectAsStateWithLifecycle()
    val toasts = remember { SnackbarHostState() }
    val backup = rememberBackupLaunchers(backupViewModel, toasts)
    val restored = remember { mutableStateMapOf<String, Int>() }
    var adding by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(viewModel, toasts) {
        viewModel.events.collect { event ->
            when (event) {
                is LocationsEvent.Message -> launch { toasts.showToast(event.text) }
                is LocationsEvent.Deleted -> launch {
                    val undo = toasts.showToast("Deleted \u201C${event.location.label}\u201D.", action = "Undo")
                    if (undo) {
                        restored[event.location.uid] = (restored[event.location.uid] ?: 0) + 1
                        viewModel.restore(event.location)
                    }
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopAppBar(
                title = { Text(stringResource(R.string.locations_title)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    actionIconContentColor = MaterialTheme.colorScheme.onSurface,
                ),
                actions = {
                    IconButton(onClick = { adding = true }) {
                        Icon(AppIcons.Add, contentDescription = stringResource(R.string.add_location))
                    }
                    BackupMenu(backup, canExport = state.items.isNotEmpty())
                },
            )
            when {
                !state.isLoaded -> Unit
                state.items.isEmpty() -> EmptyLocations(onAdd = { adding = true }, onImport = backup.import)
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = bottomPadding.calculateBottomPadding() + 88.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(state.items, key = { "${it.location.uid}#${restored[it.location.uid] ?: 0}" }) { item ->
                        SwipeableLocation(
                            item = item,
                            onOpen = { onShowOnDashboard(item.location) },
                            onToggleDefault = { viewModel.toggleDefault(item) },
                            onDelete = { viewModel.delete(item.location) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
        WeatherToastHost(
            state = toasts,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = bottomPadding.calculateBottomPadding()),
        )
    }

    if (adding) {
        AddLocationDialog(
            canUseCurrent = viewModel.canUseCurrentLocation() && !isLocating,
            onDismiss = { adding = false },
            onUseCurrent = {
                adding = false
                viewModel.addCurrentLocation()
            },
            onConfirm = { label, point ->
                adding = false
                viewModel.add(label, point)
            },
        )
    }
}

@Composable
private fun BackupMenu(backup: BackupLaunchers, canExport: Boolean) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(AppIcons.FileDownload, contentDescription = "Import or export locations")
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            DropdownMenuItem(
                text = { Text("Export to a file") },
                leadingIcon = { Icon(AppIcons.FileDownload, contentDescription = null) },
                enabled = canExport,
                onClick = {
                    open = false
                    backup.export()
                },
            )
            DropdownMenuItem(
                text = { Text("Import from a file") },
                leadingIcon = { Icon(AppIcons.FileUpload, contentDescription = null) },
                onClick = {
                    open = false
                    backup.import()
                },
            )
        }
    }
}

@Composable
private fun EmptyLocations(onAdd: () -> Unit, onImport: () -> Unit) {
    GlassCard(Modifier.padding(16.dp).fillMaxWidth()) {
        Text("No saved locations yet", style = MaterialTheme.typography.titleLarge)
        Text(
            text = "Save the places you care about, then swipe between them on the Weather tab.",
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onAdd) { Text("Add a location") }
            TextButton(onClick = onImport) { Text("Import a file") }
        }
    }
}

@Composable
private fun SwipeableLocation(
    item: SavedLocationItem,
    onOpen: () -> Unit,
    onToggleDefault: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dismiss = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(
        state = dismiss,
        backgroundContent = { DeleteBackground(dismiss.dismissDirection) },
        modifier = modifier.semantics {
            customActions = listOf(
                CustomAccessibilityAction("Delete") {
                    onDelete()
                    true
                },
            )
        },
        onDismiss = { onDelete() },
    ) { LocationCard(item, onOpen, onToggleDefault) }
}

@Composable
private fun DeleteBackground(direction: SwipeToDismissBoxValue) {
    if (direction == SwipeToDismissBoxValue.Settled) return
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(horizontal = 24.dp),
        contentAlignment = if (direction == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd,
    ) {
        Icon(AppIcons.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
    }
}

@Composable
private fun LocationCard(item: SavedLocationItem, onOpen: () -> Unit, onToggleDefault: () -> Unit) {
    val units = LocalUnits.current
    val feedback = LocalWeatherFeedback.current
    val now = rememberNow()
    val times = remember(now) { WeatherTimeFormatter(WeatherTimeFormatter.zoneOrDefault(null), TimeSource { now }) }
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onOpen,
        onClickLabel = "Show weather",
        fill = MaterialTheme.colorScheme.surfaceContainer,
        contentPadding = PaddingValues(start = 18.dp, top = 14.dp, bottom = 14.dp, end = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(item.location.label, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = item.location.point.toDisplayString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                item.summary?.let {
                    Text(
                        text = "${it.summary} \u00B7 ${times.age(it.retrievedAtMs)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item.summary?.let {
                WeatherGlyph(it.sky, 34.dp)
                Text(units.degrees(it.temperatureF), style = MaterialTheme.typography.headlineSmall)
            }
            IconButton(
                onClick = {
                    feedback.perform(FeedbackCue.Toggle)
                    onToggleDefault()
                },
            ) {
                Icon(
                    imageVector = if (item.isDefault) AppIcons.Star else AppIcons.StarOutline,
                    contentDescription = if (item.isDefault) "Opens first. Tap to unset" else "Open this place first",
                    tint = if (item.isDefault) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AddLocationDialog(
    canUseCurrent: Boolean,
    onDismiss: () -> Unit,
    onUseCurrent: () -> Unit,
    onConfirm: (label: String, point: GeoPoint) -> Unit,
) {
    var label by rememberSaveable { mutableStateOf("") }
    var coordinates by rememberSaveable { mutableStateOf("") }
    val point = GeoPoint.parse(coordinates)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_location)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text(stringResource(R.string.location_label_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                CoordinateField(
                    text = coordinates,
                    onTextChange = { coordinates = it },
                    onDone = { onConfirm(label, it) },
                )
                if (canUseCurrent) {
                    TextButton(onClick = onUseCurrent) { Text("Add current location instead") }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = point != null, onClick = { point?.let { onConfirm(label, it) } }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
