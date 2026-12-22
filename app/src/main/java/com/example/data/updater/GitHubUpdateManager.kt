package com.example.data.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class AppReleaseInfo(
    val tagName: String,
    val version: String,
    val name: String,
    val releaseNotes: String,
    val publishedAt: String,
    val htmlUrl: String,
    val apkName: String?,
    val apkDownloadUrl: String?,
    val apkSizeBytes: Long,
    val expectedSha256: String?
)

enum class DownloadStatus {
    IDLE,
    DOWNLOADING,
    PAUSED,
    VERIFYING,
    READY_TO_INSTALL,
    FAILED
}

data class UpdateDownloadState(
    val status: DownloadStatus = DownloadStatus.IDLE,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val progress: Float = 0f,
    val verifiedSha256: String? = null,
    val apkFile: File? = null,
    val errorMessage: String? = null
)

class GitHubUpdateManager(
    private val context: Context,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()
) {
    private val _downloadState = MutableStateFlow(UpdateDownloadState())
    val downloadState: StateFlow<UpdateDownloadState> = _downloadState.asStateFlow()

    @Volatile
    private var pauseRequested = false

    suspend fun fetchLatestRelease(owner: String, repo: String): Result<AppReleaseInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = "https://api.github.com/repos/${owner.trim()}/${repo.trim()}/releases/latest"
                val request = Request.Builder()
                    .url(url)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "ScribeStudio-Android/${com.example.BuildConfig.VERSION_NAME}")
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        val hint = when (response.code) {
                            404 -> "No published GitHub release found for $owner/$repo."
                            403 -> "GitHub API rate limit reached. Try again later."
                            else -> "GitHub API returned HTTP ${response.code}."
                        }
                        error(hint)
                    }
                    val body = response.body?.string().orEmpty()
                    parseReleaseJson(JSONObject(body))
                }
            }
        }

    suspend fun fetchReleaseHistory(owner: String, repo: String): Result<List<AppReleaseInfo>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = "https://api.github.com/repos/${owner.trim()}/${repo.trim()}/releases?per_page=10"
                val request = Request.Builder()
                    .url(url)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "ScribeStudio-Android/${com.example.BuildConfig.VERSION_NAME}")
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("Unable to fetch release history (HTTP ${response.code}).")
                    }
                    val arr = JSONArray(response.body?.string().orEmpty())
                    (0 until arr.length()).map { parseReleaseJson(arr.getJSONObject(it)) }
                }
            }
        }

    suspend fun downloadAndVerifyApk(release: AppReleaseInfo) = withContext(Dispatchers.IO) {
        val downloadUrl = release.apkDownloadUrl ?: run {
            _downloadState.value = UpdateDownloadState(
                status = DownloadStatus.FAILED,
                errorMessage = "Release has no downloadable .apk asset."
            )
            return@withContext
        }

        pauseRequested = false
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val fileName = release.apkName ?: "ScribeStudio-v${release.version}.apk"
        val targetFile = File(updatesDir, fileName)
        val existingBytes = if (targetFile.exists()) targetFile.length() else 0L

        _downloadState.value = UpdateDownloadState(
            status = DownloadStatus.DOWNLOADING,
            bytesDownloaded = existingBytes,
            totalBytes = release.apkSizeBytes,
            progress = if (release.apkSizeBytes > 0) (existingBytes.toFloat() / release.apkSizeBytes).coerceIn(0f, 1f) else 0f,
            apkFile = targetFile
        )

        try {
            val reqBuilder = Request.Builder()
                .url(downloadUrl)
                .header("User-Agent", "ScribeStudio-Android/${com.example.BuildConfig.VERSION_NAME}")
            if (existingBytes > 0L && (release.apkSizeBytes <= 0L || existingBytes < release.apkSizeBytes)) {
                reqBuilder.header("Range", "bytes=$existingBytes-")
            } else if (existingBytes > 0L && existingBytes == release.apkSizeBytes) {
                verifyAndFinish(targetFile, release.expectedSha256)
                return@withContext
            }

            client.newCall(reqBuilder.build()).execute().use { response ->
                if (!response.isSuccessful && response.code != 206) {
                    error("Download failed with HTTP ${response.code}")
                }
                val isPartial = response.code == 206
                val contentLength = response.body?.contentLength() ?: -1L
                val total = when {
                    isPartial && contentLength > 0 -> existingBytes + contentLength
                    contentLength > 0 -> contentLength
                    else -> release.apkSizeBytes
                }

                if (!isPartial && targetFile.exists()) {
                    targetFile.delete()
                }

                val raf = RandomAccessFile(targetFile, "rw")
                raf.use { fileWriter ->
                    if (isPartial) fileWriter.seek(existingBytes) else fileWriter.setLength(0L)
                    var downloaded = if (isPartial) existingBytes else 0L
                    val buffer = ByteArray(16 * 1024)
                    val stream = response.body?.byteStream() ?: error("Empty response stream")
                    stream.use { input ->
                        while (isActive) {
                            if (pauseRequested) {
                                _downloadState.value = _downloadState.value.copy(
                                    status = DownloadStatus.PAUSED,
                                    bytesDownloaded = downloaded,
                                    totalBytes = total,
                                    progress = if (total > 0) (downloaded.toFloat() / total).coerceIn(0f, 1f) else 0f,
                                    apkFile = targetFile
                                )
                                return@withContext
                            }
                            val read = input.read(buffer)
                            if (read <= 0) break
                            fileWriter.write(buffer, 0, read)
                            downloaded += read
                            _downloadState.value = _downloadState.value.copy(
                                status = DownloadStatus.DOWNLOADING,
                                bytesDownloaded = downloaded,
                                totalBytes = total,
                                progress = if (total > 0) (downloaded.toFloat() / total).coerceIn(0f, 1f) else 0f,
                                apkFile = targetFile
                            )
                        }
                    }
                }
            }
            verifyAndFinish(targetFile, release.expectedSha256)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _downloadState.value = _downloadState.value.copy(
                status = DownloadStatus.FAILED,
                errorMessage = e.localizedMessage ?: "Download interrupted."
            )
        }
    }

    fun pauseDownload() {
        pauseRequested = true
    }

    fun resetDownload() {
        pauseRequested = true
        _downloadState.value = UpdateDownloadState()
    }

    private fun verifyAndFinish(file: File, expectedSha256: String?) {
        _downloadState.value = _downloadState.value.copy(status = DownloadStatus.VERIFYING)
        val actualHash = computeSha256(file)
        if (!expectedSha256.isNullOrBlank() && !actualHash.equals(expectedSha256.trim(), ignoreCase = true)) {
            file.delete()
            _downloadState.value = UpdateDownloadState(
                status = DownloadStatus.FAILED,
                errorMessage = "SHA-256 verification failed. Expected ${expectedSha256.take(12)}..., got ${actualHash.take(12)}..."
            )
            return
        }
        _downloadState.value = UpdateDownloadState(
            status = DownloadStatus.READY_TO_INSTALL,
            bytesDownloaded = file.length(),
            totalBytes = file.length(),
            progress = 1f,
            verifiedSha256 = actualHash,
            apkFile = file
        )
    }

    fun launchApkInstaller(apkFile: File): Intent? {
        if (!apkFile.exists()) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            return Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun parseReleaseJson(json: JSONObject): AppReleaseInfo {
        val tagName = json.optString("tag_name", "v1.0.0")
        val normalizedVersion = tagName.removePrefix("v").removePrefix("V").trim()
        val body = json.optString("body", "")
        val assets = json.optJSONArray("assets") ?: JSONArray()

        var apkName: String? = null
        var apkUrl: String? = null
        var apkSize = 0L

        for (i in 0 until assets.length()) {
            val asset = assets.getJSONObject(i)
            val name = asset.optString("name", "")
            if (name.endsWith(".apk", ignoreCase = true)) {
                apkName = name
                apkUrl = asset.optString("browser_download_url")
                apkSize = asset.optLong("size", 0L)
                break
            }
        }

        val shaMatch = Regex("(?i)sha-?256[:\\s]+([a-f0-9]{64})").find(body)
        return AppReleaseInfo(
            tagName = tagName,
            version = normalizedVersion,
            name = json.optString("name", tagName),
            releaseNotes = body.ifBlank { "No release notes provided." },
            publishedAt = json.optString("published_at", "").take(10),
            htmlUrl = json.optString("html_url", ""),
            apkName = apkName,
            apkDownloadUrl = apkUrl,
            apkSizeBytes = apkSize,
            expectedSha256 = shaMatch?.groupValues?.getOrNull(1)
        )
    }

    companion object {
        fun isNewerVersion(installed: String, candidate: String): Boolean {
            val a = installed.removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
            val b = candidate.removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
            val maxLen = maxOf(a.size, b.size)
            for (i in 0 until maxLen) {
                val va = a.getOrElse(i) { 0 }
                val vb = b.getOrElse(i) { 0 }
                if (vb > va) return true
                if (vb < va) return false
            }
            return false
        }
    }
}
