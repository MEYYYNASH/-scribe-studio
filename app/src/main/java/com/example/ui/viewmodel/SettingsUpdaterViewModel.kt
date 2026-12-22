package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.local.AppSettings
import com.example.data.local.SettingsDataStore
import com.example.data.updater.AppReleaseInfo
import com.example.data.updater.GitHubUpdateManager
import com.example.data.updater.UpdateDownloadState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class UpdateCheckStatus {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    UPDATE_AVAILABLE,
    ERROR
}

data class UpdaterUiState(
    val currentVersion: String = BuildConfig.VERSION_NAME,
    val checkStatus: UpdateCheckStatus = UpdateCheckStatus.IDLE,
    val latestRelease: AppReleaseInfo? = null,
    val releaseHistory: List<AppReleaseInfo> = emptyList(),
    val showUpdateDialog: Boolean = false,
    val statusMessage: String = "Tap Check for Updates to query GitHub Releases."
)

class SettingsUpdaterViewModel @JvmOverloads constructor(
    application: Application
) : AndroidViewModel(application) {

    private val settingsStore = SettingsDataStore(application)
    private val updateManager = GitHubUpdateManager(application)
    private var downloadJob: Job? = null

    val settings: StateFlow<AppSettings> = settingsStore.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppSettings()
    )

    val downloadState: StateFlow<UpdateDownloadState> = updateManager.downloadState

    private val _updaterState = MutableStateFlow(UpdaterUiState())
    val updaterState: StateFlow<UpdaterUiState> = _updaterState.asStateFlow()

    init {
        viewModelScope.launch {
            val currentSettings = settingsStore.settingsFlow.first()
            if (currentSettings.autoCheckUpdates) {
                checkForUpdates(manual = false)
            }
        }
    }

    fun setDarkMode(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setDarkMode(enabled) }
    }

    fun setAutoCheckUpdates(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setAutoCheckUpdates(enabled) }
    }

    fun saveGithubRepository(owner: String, repo: String, token: String = "") {
        viewModelScope.launch {
            settingsStore.setGithubRepository(owner, repo, token)
        }
    }

    fun checkForUpdates(manual: Boolean = true) {
        viewModelScope.launch {
            val cfg = settingsStore.settingsFlow.first()
            _updaterState.value = _updaterState.value.copy(
                checkStatus = UpdateCheckStatus.CHECKING,
                statusMessage = "Checking github.com/${cfg.githubOwner}/${cfg.githubRepo}..."
            )
            updateManager.fetchLatestRelease(cfg.githubOwner, cfg.githubRepo, cfg.githubToken)
                .onSuccess { release ->
                    settingsStore.setLastUpdateCheck(System.currentTimeMillis())
                    val hasNewer = GitHubUpdateManager.isNewerVersion(BuildConfig.VERSION_NAME, release.version)
                    val isSkipped = !manual && cfg.skippedVersion == release.version
                    _updaterState.value = _updaterState.value.copy(
                        checkStatus = if (hasNewer) UpdateCheckStatus.UPDATE_AVAILABLE else UpdateCheckStatus.UP_TO_DATE,
                        latestRelease = release,
                        showUpdateDialog = hasNewer && !isSkipped,
                        statusMessage = if (hasNewer) {
                            "New version v${release.version} is available."
                        } else {
                            "You are on the latest version (v${BuildConfig.VERSION_NAME})."
                        }
                    )
                }
                .onFailure { err ->
                    settingsStore.setLastUpdateCheck(System.currentTimeMillis())
                    _updaterState.value = _updaterState.value.copy(
                        checkStatus = UpdateCheckStatus.ERROR,
                        statusMessage = err.localizedMessage ?: "Failed to check GitHub Releases."
                    )
                }
            loadReleaseHistory(cfg.githubOwner, cfg.githubRepo, force = true)
        }
    }

    fun loadReleaseHistory(
        ownerOverride: String? = null,
        repoOverride: String? = null,
        force: Boolean = false
    ) {
        if (!force && _updaterState.value.releaseHistory.isNotEmpty()) return
        viewModelScope.launch {
            val cfg = settingsStore.settingsFlow.first()
            val owner = ownerOverride ?: cfg.githubOwner
            val repo = repoOverride ?: cfg.githubRepo
            updateManager.fetchReleaseHistory(owner, repo, cfg.githubToken).onSuccess { list ->
                _updaterState.value = _updaterState.value.copy(releaseHistory = list)
            }
        }
    }

    fun startOrResumeDownload() {
        val release = _updaterState.value.latestRelease ?: return
        downloadJob?.cancel()
        downloadJob = viewModelScope.launch {
            updateManager.downloadAndVerifyApk(release)
        }
    }

    fun pauseDownload() {
        updateManager.pauseDownload()
    }

    fun resetDownload() {
        downloadJob?.cancel()
        updateManager.resetDownload()
    }

    fun buildInstallIntent(): Intent? {
        val file = downloadState.value.apkFile ?: return null
        return updateManager.launchApkInstaller(file)
    }

    fun skipLatestVersion() {
        val version = _updaterState.value.latestRelease?.version ?: return
        viewModelScope.launch {
            settingsStore.setSkippedVersion(version)
            _updaterState.value = _updaterState.value.copy(showUpdateDialog = false)
        }
    }

    fun showUpdateDialog() {
        if (_updaterState.value.latestRelease != null) {
            _updaterState.value = _updaterState.value.copy(showUpdateDialog = true)
        }
    }

    fun dismissUpdateDialog() {
        _updaterState.value = _updaterState.value.copy(showUpdateDialog = false)
    }
}
