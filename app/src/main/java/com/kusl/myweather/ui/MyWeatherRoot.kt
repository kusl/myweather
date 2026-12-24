package com.kusl.myweather.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.kusl.myweather.R
import com.kusl.myweather.core.SkyScene
import com.kusl.myweather.ui.backup.BackupViewModel
import com.kusl.myweather.ui.components.SceneState
import com.kusl.myweather.ui.components.WeatherAtmosphere
import com.kusl.myweather.ui.dashboard.DashboardScreen
import com.kusl.myweather.ui.dashboard.DashboardViewModel
import com.kusl.myweather.ui.locations.LocationsScreen
import com.kusl.myweather.ui.locations.LocationsViewModel
import com.kusl.myweather.ui.settings.SettingsScreen
import com.kusl.myweather.ui.settings.SettingsViewModel
import java.time.LocalTime

private enum class Destination(val route: String, val labelRes: Int, val icon: ImageVector) {
    Dashboard("dashboard", R.string.nav_dashboard, AppIcons.LocationOn),
    Locations("locations", R.string.nav_locations, AppIcons.ListView),
    Settings("settings", R.string.nav_settings, AppIcons.Tune),
}

private const val SCREEN_FADE_MS = 180

@Composable
fun MyWeatherRoot(viewModelFactory: ViewModelProvider.Factory, skyBackdrop: Boolean) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Destination.Dashboard.route
    val dashboard = viewModel<DashboardViewModel>(factory = viewModelFactory)
    val fallbackDaytime = remember { LocalTime.now().hour in 6..18 }
    var scene by remember { mutableStateOf(SceneState(SkyScene.PartlyCloudy, fallbackDaytime)) }

    Box(Modifier.fillMaxSize()) {
        WeatherAtmosphere(scene, enabled = skyBackdrop, calm = currentRoute != Destination.Dashboard.route)
        Scaffold(
            containerColor = Color.Transparent,
            bottomBar = { BottomBar(currentRoute, navController) },
        ) { padding ->
            NavHost(
                navController = navController,
                startDestination = Destination.Dashboard.route,
                enterTransition = { fadeIn(tween(SCREEN_FADE_MS)) },
                exitTransition = { fadeOut(tween(SCREEN_FADE_MS)) },
            ) {
                composable(Destination.Dashboard.route) {
                    DashboardScreen(
                        viewModel = dashboard,
                        fallbackDaytime = fallbackDaytime,
                        bottomPadding = padding,
                        onSceneChange = { scene = it },
                        onManageLocations = { navController.switchTo(Destination.Locations) },
                    )
                }
                composable(Destination.Locations.route) {
                    LocationsScreen(
                        viewModel = viewModel<LocationsViewModel>(factory = viewModelFactory),
                        backupViewModel = viewModel<BackupViewModel>(factory = viewModelFactory),
                        bottomPadding = padding,
                        onShowOnDashboard = { location ->
                            dashboard.load(location.point)
                            navController.switchTo(Destination.Dashboard)
                        },
                    )
                }
                composable(Destination.Settings.route) {
                    SettingsScreen(
                        viewModel = viewModel<SettingsViewModel>(factory = viewModelFactory),
                        backupViewModel = viewModel<BackupViewModel>(factory = viewModelFactory),
                        bottomPadding = padding,
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomBar(currentRoute: String, navController: NavHostController) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Destination.entries.forEach { destination ->
            NavigationBarItem(
                selected = currentRoute == destination.route,
                onClick = { navController.switchTo(destination) },
                icon = { Icon(destination.icon, contentDescription = null) },
                label = { Text(stringResource(destination.labelRes)) },
            )
        }
    }
}

private fun NavHostController.switchTo(destination: Destination) = navigate(destination.route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}
