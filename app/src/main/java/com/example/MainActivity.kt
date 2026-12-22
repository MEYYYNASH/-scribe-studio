package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.components.AppUpdateDialog
import com.example.ui.components.FloatingIslandNavBar
import com.example.ui.components.FloatingIslandNavRail
import com.example.ui.components.IslandNavItem
import com.example.ui.components.StudioAmbientBackdrop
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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settingsViewModel: SettingsUpdaterViewModel = viewModel()
            val settings by settingsViewModel.settings.collectAsStateWithLifecycle()

            ScribeStudioTheme(darkTheme = settings.isDarkMode) {
                ScribeStudioApp(
                    isDarkMode = settings.isDarkMode,
                    settingsViewModel = settingsViewModel
                )
            }
        }
    }
}

@Composable
fun ScribeStudioApp(
    isDarkMode: Boolean,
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

    val onSelectRoute: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(ROUTE_DASHBOARD) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val hasUpdateBadge = updaterState.checkStatus == UpdateCheckStatus.UPDATE_AVAILABLE
    val navItems = listOf(
        IslandNavItem(ROUTE_DASHBOARD, "Dashboard", Icons.Filled.Dashboard, Icons.Outlined.Dashboard, "nav_dashboard"),
        IslandNavItem(ROUTE_CREATE, "New", Icons.Filled.AddCircle, Icons.Outlined.AddCircleOutline, "nav_create"),
        IslandNavItem(ROUTE_STUDIO, "Studio", Icons.Filled.GraphicEq, Icons.Outlined.GraphicEq, "nav_studio"),
        IslandNavItem(ROUTE_SETTINGS, "Settings", Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings", hasBadge = hasUpdateBadge)
    )

    StudioAmbientBackdrop(isDark = isDarkMode) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 600.dp

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                contentWindowInsets = WindowInsets.safeDrawing,
                containerColor = Color.Transparent
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        if (useNavRail) {
                            FloatingIslandNavRail(
                                items = navItems,
                                currentRoute = currentRoute,
                                onSelect = onSelectRoute
                            )
                        }

                        NavHost(
                            navController = navController,
                            startDestination = ROUTE_DASHBOARD,
                            modifier = Modifier.weight(1f)
                        ) {
                            composable(ROUTE_DASHBOARD) {
                                DashboardScreen(
                                    viewModel = dashboardViewModel,
                                    onOpenNewTranscription = { onSelectRoute(ROUTE_CREATE) },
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
                                    onGoToCreate = { onSelectRoute(ROUTE_CREATE) }
                                )
                            }
                            composable(ROUTE_SETTINGS) {
                                SettingsScreen(viewModel = settingsViewModel)
                            }
                        }
                    }

                    if (!useNavRail) {
                        FloatingIslandNavBar(
                            items = navItems,
                            currentRoute = currentRoute,
                            onSelect = onSelectRoute,
                            isDark = isDarkMode,
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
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
