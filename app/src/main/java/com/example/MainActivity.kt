package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.TranscriptionLanguageMode
import com.example.ui.components.AppUpdateDialog
import com.example.ui.components.CaptureDockState
import com.example.ui.components.DynamicIslandHost
import com.example.ui.components.DynamicIslandSideRail
import com.example.ui.components.HistoryDockState
import com.example.ui.components.HistoryFilter
import com.example.ui.components.PrimaryTab
import com.example.ui.components.StudioAmbientBackdrop
import com.example.ui.components.StudioDockState
import com.example.ui.components.isSystemReducedMotion
import com.example.ui.components.rememberDynamicIslandScrollConnection
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.NewTranscriptionScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.theme.ScribeStudioTheme
import com.example.ui.viewmodel.DashboardViewModel
import com.example.ui.viewmodel.SettingsUpdaterViewModel
import com.example.ui.viewmodel.StudioViewModel
import com.example.ui.viewmodel.TranscribeViewModel
import com.example.ui.viewmodel.UpdateCheckStatus
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.math.abs

private sealed interface RootDestination {
    data class Tab(val tab: PrimaryTab) : RootDestination
    data object SettingsOverlay : RootDestination
}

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
    val reducedMotion = remember { isSystemReducedMotion(context) }

    val dashboardViewModel: DashboardViewModel = viewModel()
    val transcribeViewModel: TranscribeViewModel = viewModel()
    val studioViewModel: StudioViewModel = viewModel()

    val updaterState by settingsViewModel.updaterState.collectAsStateWithLifecycle()
    val downloadState by settingsViewModel.downloadState.collectAsStateWithLifecycle()
    val transcribeUiState by transcribeViewModel.uiState.collectAsStateWithLifecycle()
    val captureRecState by transcribeViewModel.recordingState.collectAsStateWithLifecycle()
    val studioUiState by studioViewModel.uiState.collectAsStateWithLifecycle()
    val studioPlayback by studioViewModel.playbackState.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(PrimaryTab.HOME) }
    var isSettingsOverlayOpen by rememberSaveable { mutableStateOf(false) }
    var activeSessionId by rememberSaveable { mutableStateOf<String?>(null) }

    var isCaptureUploadMode by rememberSaveable { mutableStateOf(false) }
    var historyFilter by rememberSaveable { mutableStateOf(HistoryFilter.ALL) }
    var studioModalOpen by remember { mutableStateOf(false) }

    var isToolRowVisible by rememberSaveable { mutableStateOf(true) }
    var isIslandVisible by rememberSaveable { mutableStateOf(true) }
    var scrollDownAccumulator by remember { mutableFloatStateOf(0f) }
    var scrollUpAccumulator by remember { mutableFloatStateOf(0f) }

    val capturePrimaryActionFlow = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }

    val destination: RootDestination = if (isSettingsOverlayOpen) {
        RootDestination.SettingsOverlay
    } else {
        RootDestination.Tab(currentTab)
    }

    LaunchedEffect(currentTab) {
        isToolRowVisible = true
        isIslandVisible = true
        scrollDownAccumulator = 0f
        scrollUpAccumulator = 0f
    }

    BackHandler(enabled = !isSettingsOverlayOpen && currentTab != PrimaryTab.HOME && !studioModalOpen) {
        currentTab = PrimaryTab.HOME
    }

    val scrollConnection = rememberDynamicIslandScrollConnection(
        enabled = !isSettingsOverlayOpen && currentTab != PrimaryTab.CAPTURE
    ) { dy ->
        if (dy < -1f) {
            scrollUpAccumulator = 0f
            scrollDownAccumulator += -dy
            if (scrollDownAccumulator > 20f && currentTab != PrimaryTab.HOME) {
                isToolRowVisible = false
            }
            if (scrollDownAccumulator > 92f) {
                isIslandVisible = false
            }
        } else if (dy > 1f) {
            scrollDownAccumulator = 0f
            scrollUpAccumulator += dy
            if (scrollUpAccumulator > 14f) {
                isIslandVisible = true
                isToolRowVisible = true
            }
        }
    }

    val navigateToSession: (String) -> Unit = { sessionId ->
        activeSessionId = sessionId
        isSettingsOverlayOpen = false
        currentTab = PrimaryTab.STUDIO
    }

    val openCapture: (Boolean) -> Unit = { uploadMode ->
        isCaptureUploadMode = uploadMode
        isSettingsOverlayOpen = false
        currentTab = PrimaryTab.CAPTURE
    }

    val onSelectTab: (PrimaryTab) -> Unit = { tab ->
        isSettingsOverlayOpen = false
        currentTab = tab
    }

    val hasUpdateBadge = updaterState.checkStatus == UpdateCheckStatus.UPDATE_AVAILABLE

    val shortLanguageLabel = when (transcribeUiState.selectedLanguage) {
        TranscriptionLanguageMode.AUTO -> "Auto"
        TranscriptionLanguageMode.ENGLISH -> "English"
        TranscriptionLanguageMode.KHMER -> "Khmer"
        TranscriptionLanguageMode.KHMER_ENGLISH -> "KM+EN"
        TranscriptionLanguageMode.MULTILINGUAL -> "Multi"
    }

    val captureDock = CaptureDockState(
        isUploadMode = isCaptureUploadMode,
        languageLabel = shortLanguageLabel,
        isRecording = captureRecState.isRecording,
        onCycleMode = { isCaptureUploadMode = !isCaptureUploadMode },
        onCycleLanguage = {
            val modes = TranscriptionLanguageMode.entries
            val nextIdx = (modes.indexOf(transcribeUiState.selectedLanguage) + 1) % modes.size
            transcribeViewModel.setLanguageMode(modes[nextIdx])
        },
        onPrimaryAction = {
            capturePrimaryActionFlow.tryEmit(Unit)
        }
    )

    val studioDock = StudioDockState(
        hasActiveSession = studioUiState.session != null,
        isPlaying = studioPlayback.isPlaying,
        speed = studioPlayback.speed,
        onTogglePlayPause = studioViewModel::togglePlayPause,
        onSkipBack = { studioViewModel.skipBy(-10_000L) },
        onSkipForward = { studioViewModel.skipBy(10_000L) },
        onCycleSpeed = {
            val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
            val currentIdx = speeds.indexOfFirst { abs(it - studioPlayback.speed) < 0.05f }
            val nextSpeed = speeds[(currentIdx + 1) % speeds.size]
            studioViewModel.setSpeed(nextSpeed)
        }
    )

    val historyDock = HistoryDockState(
        activeFilter = historyFilter,
        onSelectFilter = { historyFilter = it }
    )

    val effectiveIslandVisible =
        !isSettingsOverlayOpen &&
            !studioModalOpen &&
            !updaterState.showUpdateDialog &&
            (currentTab == PrimaryTab.CAPTURE || isIslandVisible)

    val enterMs = if (reducedMotion) 0 else 220
    val exitMs = if (reducedMotion) 0 else 160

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
                        if (useNavRail && !isSettingsOverlayOpen) {
                            DynamicIslandSideRail(
                                currentTab = currentTab,
                                isDark = isDarkMode,
                                onSelectTab = onSelectTab
                            )
                        }

                        AnimatedContent(
                            targetState = destination,
                            modifier = Modifier.weight(1f),
                            transitionSpec = {
                                if (reducedMotion) {
                                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                                } else {
                                    when {
                                        targetState == RootDestination.SettingsOverlay -> {
                                            (slideInVertically(tween(enterMs, easing = FastOutSlowInEasing)) { it / 14 } +
                                                fadeIn(tween(enterMs))) togetherWith
                                                fadeOut(tween(exitMs))
                                        }
                                        initialState == RootDestination.SettingsOverlay -> {
                                            fadeIn(tween(enterMs)) togetherWith
                                                (slideOutVertically(tween(exitMs, easing = FastOutSlowInEasing)) { it / 14 } +
                                                    fadeOut(tween(exitMs)))
                                        }
                                        targetState is RootDestination.Tab && initialState is RootDestination.Tab -> {
                                            val toRight = (targetState as RootDestination.Tab).tab.ordinal >
                                                (initialState as RootDestination.Tab).tab.ordinal
                                            val slideSpec = tween<androidx.compose.ui.unit.IntOffset>(
                                                durationMillis = enterMs,
                                                easing = FastOutSlowInEasing
                                            )
                                            (slideInHorizontally(slideSpec) { full ->
                                                if (toRight) full / 10 else -full / 10
                                            } + fadeIn(tween(enterMs))) togetherWith
                                                (slideOutHorizontally(tween(exitMs, easing = FastOutSlowInEasing)) { full ->
                                                    if (toRight) -full / 12 else full / 12
                                                } + fadeOut(tween(exitMs)))
                                        }
                                        else -> fadeIn(tween(enterMs)) togetherWith fadeOut(tween(exitMs))
                                    }
                                }
                            },
                            label = "rootDestinationTransition"
                        ) { dest ->
                            when (dest) {
                                RootDestination.SettingsOverlay -> {
                                    SettingsScreen(
                                        viewModel = settingsViewModel,
                                        onBack = { isSettingsOverlayOpen = false }
                                    )
                                }
                                is RootDestination.Tab -> when (dest.tab) {
                                    PrimaryTab.HOME -> {
                                        DashboardScreen(
                                            viewModel = dashboardViewModel,
                                            hasUpdateBadge = hasUpdateBadge,
                                            nestedScrollConnection = scrollConnection,
                                            onOpenSettings = { isSettingsOverlayOpen = true },
                                            onOpenNewTranscription = openCapture,
                                            onOpenHistory = { onSelectTab(PrimaryTab.HISTORY) },
                                            onOpenSession = navigateToSession
                                        )
                                    }
                                    PrimaryTab.CAPTURE -> {
                                        NewTranscriptionScreen(
                                            viewModel = transcribeViewModel,
                                            isUploadMode = isCaptureUploadMode,
                                            onUploadModeChange = { isCaptureUploadMode = it },
                                            primaryActionEvents = capturePrimaryActionFlow,
                                            onSessionCreated = { sessionId ->
                                                dashboardViewModel.refreshStorageUsage()
                                                navigateToSession(sessionId)
                                            }
                                        )
                                    }
                                    PrimaryTab.STUDIO -> {
                                        StudioScreen(
                                            sessionId = activeSessionId,
                                            viewModel = studioViewModel,
                                            nestedScrollConnection = scrollConnection,
                                            onModalVisibilityChange = { studioModalOpen = it },
                                            onGoToCreate = { openCapture(false) }
                                        )
                                    }
                                    PrimaryTab.HISTORY -> {
                                        HistoryScreen(
                                            viewModel = dashboardViewModel,
                                            activeFilter = historyFilter,
                                            hasUpdateBadge = hasUpdateBadge,
                                            nestedScrollConnection = scrollConnection,
                                            onOpenSettings = { isSettingsOverlayOpen = true },
                                            onOpenNewTranscription = { openCapture(false) },
                                            onOpenSession = navigateToSession
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (!useNavRail) {
                        DynamicIslandHost(
                            currentTab = currentTab,
                            isDark = isDarkMode,
                            isIslandVisible = effectiveIslandVisible,
                            isToolRowVisible = isToolRowVisible,
                            captureDock = captureDock,
                            studioDock = studioDock,
                            historyDock = historyDock,
                            onSelectTab = onSelectTab,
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
