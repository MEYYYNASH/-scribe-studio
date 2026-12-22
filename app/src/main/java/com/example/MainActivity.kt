package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.components.AppUpdateDialog
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.NewTranscriptionScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.theme.ScribeStudioTheme
import com.example.ui.viewmodel.DashboardViewModel
import com.example.ui.viewmodel.SettingsUpdaterViewModel
import com.example.ui.viewmodel.StudioViewModel
import com.example.ui.viewmodel.TranscribeViewModel
import com.example.ui.viewmodel.UpdateCheckStatus

const val ROUTE_DASHBOARD = "dashboard"
const val ROUTE_CREATE = "create"
const val ROUTE_STUDIO = "studio"
const val ROUTE_SETTINGS = "settings"

private data class NavDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val DESTINATIONS = listOf(
    NavDestination(ROUTE_DASHBOARD, "Dashboard", Icons.Filled.Dashboard, Icons.Outlined.Dashboard, "nav_dashboard"),
    NavDestination(ROUTE_CREATE, "New", Icons.Filled.AddCircle, Icons.Outlined.AddCircleOutline, "nav_create"),
    NavDestination(ROUTE_STUDIO, "Studio", Icons.Filled.GraphicEq, Icons.Outlined.GraphicEq, "nav_studio"),
    NavDestination(ROUTE_SETTINGS, "Settings", Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settingsViewModel: SettingsUpdaterViewModel = viewModel()
            val settings by settingsViewModel.settings.collectAsStateWithLifecycle()

            ScribeStudioTheme(darkTheme = settings.isDarkMode) {
                ScribeStudioApp(settingsViewModel = settingsViewModel)
            }
        }
    }
}

@Composable
fun ScribeStudioApp(
    settingsViewModel: SettingsUpdaterViewModel
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_DASHBOARD

    val dashboardViewModel: DashboardViewModel = viewModel()
    val transcribeViewModel: TranscribeViewModel = viewModel()
    val studioViewModel: StudioViewModel = viewModel()

    val updaterState by settingsViewModel.updaterState.collectAsStateWithLifecycle()
    val downloadState by settingsViewModel.downloadState.collectAsStateWithLifecycle()

    var activeSessionId by rememberSaveable { mutableStateOf<String?>(null) }

    val navigateToSession: (String) -> Unit = { sessionId ->
        activeSessionId = sessionId
        navController.navigate(ROUTE_STUDIO) {
            launchSingleTop = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        DESTINATIONS.forEach { dest ->
                            val selected = currentRoute == dest.route
                            val hasUpdateBadge = dest.route == ROUTE_SETTINGS &&
                                updaterState.checkStatus == UpdateCheckStatus.UPDATE_AVAILABLE
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(dest.route) {
                                        popUpTo(ROUTE_DASHBOARD) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (hasUpdateBadge) Badge()
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label
                                        )
                                    }
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        DESTINATIONS.forEach { dest ->
                            val selected = currentRoute == dest.route
                            val hasUpdateBadge = dest.route == ROUTE_SETTINGS &&
                                updaterState.checkStatus == UpdateCheckStatus.UPDATE_AVAILABLE
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(dest.route) {
                                        popUpTo(ROUTE_DASHBOARD) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (hasUpdateBadge) Badge()
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label
                                        )
                                    }
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_DASHBOARD,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(ROUTE_DASHBOARD) {
                        DashboardScreen(
                            viewModel = dashboardViewModel,
                            onOpenNewTranscription = {
                                navController.navigate(ROUTE_CREATE) { launchSingleTop = true }
                            },
                            onOpenSession = navigateToSession
                        )
                    }
                    composable(ROUTE_CREATE) {
                        NewTranscriptionScreen(
                            viewModel = transcribeViewModel,
                            onSessionCreated = { sessionId ->
                                dashboardViewModel.refreshStorageUsage()
                                navigateToSession(sessionId)
                            }
                        )
                    }
                    composable(ROUTE_STUDIO) {
                        StudioScreen(
                            sessionId = activeSessionId,
                            viewModel = studioViewModel,
                            onGoToCreate = {
                                navController.navigate(ROUTE_CREATE) { launchSingleTop = true }
                            }
                        )
                    }
                    composable(ROUTE_SETTINGS) {
                        SettingsScreen(viewModel = settingsViewModel)
                    }
                }
            }
        }
    }

    val latestRelease = updaterState.latestRelease
    if (updaterState.showUpdateDialog && latestRelease != null) {
        AppUpdateDialog(
            release = latestRelease,
            downloadState = downloadState,
            onUpdateNow = settingsViewModel::startOrResumeDownload,
            onPause = settingsViewModel::pauseDownload,
            onInstall = {
                settingsViewModel.buildInstallIntent()?.let { intent ->
                    context.startActivity(intent)
                }
            },
            onSkipVersion = settingsViewModel::skipLatestVersion,
            onUpdateLater = settingsViewModel::dismissUpdateDialog
        )
    }
}
