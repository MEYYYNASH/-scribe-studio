package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "scribe_settings")

data class AppSettings(
    val isDarkMode: Boolean = true,
    val githubOwner: String = "MEYYYNASH",
    val githubRepo: String = "-scribe-studio",
    val githubToken: String = "",
    val autoCheckUpdates: Boolean = true,
    val lastUpdateCheckMs: Long = 0L,
    val skippedVersion: String = ""
)

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val IS_DARK_MODE = booleanPreferencesKey("is_dark_mode")
        val GITHUB_OWNER = stringPreferencesKey("github_owner")
        val GITHUB_REPO = stringPreferencesKey("github_repo")
        val GITHUB_TOKEN = stringPreferencesKey("github_token")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
        val SKIPPED_VERSION = stringPreferencesKey("skipped_version")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val savedOwner = prefs[Keys.GITHUB_OWNER]
        val savedRepo = prefs[Keys.GITHUB_REPO]
        val isLegacyDefault = savedOwner == "scribestudio" && savedRepo == "scribe-studio"
        AppSettings(
            isDarkMode = prefs[Keys.IS_DARK_MODE] ?: true,
            githubOwner = if (isLegacyDefault || savedOwner.isNullOrBlank()) "MEYYYNASH" else savedOwner,
            githubRepo = if (isLegacyDefault || savedRepo.isNullOrBlank()) "-scribe-studio" else savedRepo,
            githubToken = prefs[Keys.GITHUB_TOKEN] ?: "",
            autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true,
            lastUpdateCheckMs = prefs[Keys.LAST_UPDATE_CHECK_MS] ?: 0L,
            skippedVersion = prefs[Keys.SKIPPED_VERSION] ?: ""
        )
    }

    suspend fun setDarkMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.IS_DARK_MODE] = enabled }
    }

    suspend fun setGithubRepository(owner: String, repo: String, token: String? = null) {
        context.dataStore.edit {
            it[Keys.GITHUB_OWNER] = owner.trim().ifBlank { "MEYYYNASH" }
            it[Keys.GITHUB_REPO] = repo.trim().ifBlank { "-scribe-studio" }
            if (token != null) {
                it[Keys.GITHUB_TOKEN] = token.trim()
            }
        }
    }

    suspend fun setAutoCheckUpdates(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_CHECK_UPDATES] = enabled }
    }

    suspend fun setLastUpdateCheck(timestampMs: Long) {
        context.dataStore.edit { it[Keys.LAST_UPDATE_CHECK_MS] = timestampMs }
    }

    suspend fun setSkippedVersion(version: String) {
        context.dataStore.edit { it[Keys.SKIPPED_VERSION] = version.trim() }
    }
}
