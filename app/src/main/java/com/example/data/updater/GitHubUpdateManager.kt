package com.example.data.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.Html
import android.util.Xml
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.RandomAccessFile
import java.io.StringReader
import java.net.URLEncoder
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
    baseClient: OkHttpClient? = null
) {
    private val httpCache = Cache(File(context.cacheDir, "github_http_cache"), 5L * 1024L * 1024L)

    private val client: OkHttpClient = (baseClient ?: OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build())
        .newBuilder()
        .cache(httpCache)
        .build()

    private val noRedirectClient: OkHttpClient = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val _downloadState = MutableStateFlow(UpdateDownloadState())
    val downloadState: StateFlow<UpdateDownloadState> = _downloadState.asStateFlow()

    @Volatile
    private var pauseRequested = false

    @Volatile
    private var apiRateLimitedUntilMs: Long = 0L

    private fun userAgent(): String = "ScribeStudio-Android/${com.example.BuildConfig.VERSION_NAME}"

    private fun isApiRateLimitedNow(token: String): Boolean =
        token.isBlank() && System.currentTimeMillis() < apiRateLimitedUntilMs

    private fun recordRateLimitIfNeeded(code: Int, resetHeader: String?) {
        if (code == 403 || code == 429) {
            val resetSec = resetHeader?.toLongOrNull()
            val resetMs = if (resetSec != null) {
                resetSec * 1000L
            } else {
                System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(15)
            }
            apiRateLimitedUntilMs = maxOf(apiRateLimitedUntilMs, resetMs)
        }
    }

    suspend fun fetchLatestRelease(
        owner: String,
        repo: String,
        token: String = ""
    ): Result<AppReleaseInfo> = withContext(Dispatchers.IO) {
        val cleanOwner = owner.trim()
        val cleanRepo = repo.trim()
        val cleanToken = token.trim()

        // 1. Try GitHub REST API with ETag cache (and optional token) unless currently rate-limited
        if (!isApiRateLimitedNow(cleanToken)) {
            val apiAttempt = runCatching {
                val url = "https://api.github.com/repos/$cleanOwner/$cleanRepo/releases/latest"
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", userAgent())
                if (cleanToken.isNotBlank()) {
                    reqBuilder.header("Authorization", "Bearer $cleanToken")
                }

                client.newCall(reqBuilder.build()).execute().use { response ->
                    if (response.code == 403 || response.code == 429) {
                        recordRateLimitIfNeeded(response.code, response.header("X-RateLimit-Reset"))
                        throw RateLimitedException("GitHub API rate limit reached (HTTP ${response.code}).")
                    }
                    if (!response.isSuccessful) {
                        val hint = when (response.code) {
                            404 -> "No published GitHub release found for $cleanOwner/$cleanRepo."
                            401 -> "GitHub token is invalid or expired."
                            else -> "GitHub API returned HTTP ${response.code}."
                        }
                        error(hint)
                    }
                    val body = response.body?.string().orEmpty()
                    parseReleaseJson(JSONObject(body))
                }
            }
            if (apiAttempt.isSuccess) return@withContext apiAttempt
            val err = apiAttempt.exceptionOrNull()
            // If explicitly 404 or 401 with token, still allow web fallback on 403/429 or transient errors
            if (err !is RateLimitedException && cleanToken.isNotBlank() && err?.message?.contains("token", ignoreCase = true) == true) {
                return@withContext apiAttempt
            }
        }

        // 2. Rate-limit-free fallback via github.com redirect + expanded_assets + releases.atom
        runCatching {
            fetchLatestReleaseViaWeb(cleanOwner, cleanRepo)
        }
    }

    suspend fun fetchReleaseHistory(
        owner: String,
        repo: String,
        token: String = ""
    ): Result<List<AppReleaseInfo>> = withContext(Dispatchers.IO) {
        val cleanOwner = owner.trim()
        val cleanRepo = repo.trim()
        val cleanToken = token.trim()

        if (!isApiRateLimitedNow(cleanToken)) {
            val apiAttempt = runCatching {
                val url = "https://api.github.com/repos/$cleanOwner/$cleanRepo/releases?per_page=10"
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", userAgent())
                if (cleanToken.isNotBlank()) {
                    reqBuilder.header("Authorization", "Bearer $cleanToken")
                }

                client.newCall(reqBuilder.build()).execute().use { response ->
                    if (response.code == 403 || response.code == 429) {
                        recordRateLimitIfNeeded(response.code, response.header("X-RateLimit-Reset"))
                        throw RateLimitedException("GitHub API rate limit reached.")
                    }
                    if (!response.isSuccessful) {
                        error("Unable to fetch release history (HTTP ${response.code}).")
                    }
                    val arr = JSONArray(response.body?.string().orEmpty())
                    (0 until arr.length()).map { parseReleaseJson(arr.getJSONObject(it)) }
                }
            }
            if (apiAttempt.isSuccess) return@withContext apiAttempt
        }

        // Rate-limit-free fallback via releases.atom
        runCatching {
            fetchReleaseHistoryViaAtom(cleanOwner, cleanRepo)
        }
    }

    private fun fetchLatestReleaseViaWeb(owner: String, repo: String): AppReleaseInfo {
        val atomEntries = runCatching { fetchReleaseHistoryViaAtom(owner, repo) }.getOrDefault(emptyList())
        val redirectTag = resolveLatestTagFromRedirect(owner, repo)

        val matchedAtom = when {
            !redirectTag.isNullOrBlank() ->
                atomEntries.firstOrNull { it.tagName.equals(redirectTag, ignoreCase = true) }
            else -> atomEntries.firstOrNull()
        }

        val tagName = redirectTag ?: matchedAtom?.tagName
            ?: error("No published GitHub release found for $owner/$repo.")

        val assets = fetchExpandedAssets(owner, repo, tagName)
        val shaFromNotes = matchedAtom?.expectedSha256
        val shaFromAsset = if (shaFromNotes.isNullOrBlank() && assets.sha256Url != null) {
            fetchSha256File(assets.sha256Url)
        } else {
            null
        }

        val normalizedVersion = tagName.removePrefix("v").removePrefix("V").trim()
        val releaseUrl = "https://github.com/$owner/$repo/releases/tag/$tagName"

        return AppReleaseInfo(
            tagName = tagName,
            version = normalizedVersion,
            name = matchedAtom?.name ?: "Release $tagName",
            releaseNotes = matchedAtom?.releaseNotes ?: "Release $tagName on GitHub.",
            publishedAt = matchedAtom?.publishedAt ?: "",
            htmlUrl = matchedAtom?.htmlUrl?.ifBlank { releaseUrl } ?: releaseUrl,
            apkName = assets.apkName,
            apkDownloadUrl = assets.apkUrl,
            apkSizeBytes = assets.apkSizeBytes,
            expectedSha256 = shaFromNotes ?: shaFromAsset
        )
    }

    private fun resolveLatestTagFromRedirect(owner: String, repo: String): String? {
        val req = Request.Builder()
            .url("https://github.com/$owner/$repo/releases/latest")
            .header("User-Agent", userAgent())
            .build()

        return noRedirectClient.newCall(req).execute().use { resp ->
            val location = resp.header("Location").orEmpty()
            val marker = "/releases/tag/"
            val idx = location.indexOf(marker)
            if (idx >= 0) {
                Uri.decode(location.substring(idx + marker.length).substringBefore('?').substringBefore('#').trim('/'))
                    .takeIf { it.isNotBlank() }
            } else {
                null
            }
        }
    }

    private data class WebReleaseAssets(
        val apkName: String? = null,
        val apkUrl: String? = null,
        val apkSizeBytes: Long = 0L,
        val sha256Url: String? = null
    )

    private fun fetchExpandedAssets(owner: String, repo: String, tagName: String): WebReleaseAssets {
        val encodedTag = URLEncoder.encode(tagName, "UTF-8").replace("+", "%20")
        val url = "https://github.com/$owner/$repo/releases/expanded_assets/$encodedTag"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent())
            .header("Accept", "text/html")
            .build()

        val html = client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) "" else resp.body?.string().orEmpty()
        }
        if (html.isBlank()) return WebReleaseAssets()

        val hrefRegex = Regex("""href=["'](/[^"']*/releases/download/[^"']+)["']""", RegexOption.IGNORE_CASE)
        var apkName: String? = null
        var apkUrl: String? = null
        var sha256Url: String? = null

        for (match in hrefRegex.findAll(html)) {
            val path = match.groupValues[1]
            val fileName = Uri.decode(path.substringAfterLast('/'))
            val fullUrl = "https://github.com$path"
            if (apkUrl == null && fileName.endsWith(".apk", ignoreCase = true)) {
                apkName = fileName
                apkUrl = fullUrl
            } else if (sha256Url == null && (fileName.endsWith(".sha256", ignoreCase = true) ||
                    fileName.contains("SHA256", ignoreCase = true))
            ) {
                sha256Url = fullUrl
            }
        }

        val apkSize = if (apkUrl != null) probeContentLength(apkUrl) else 0L
        return WebReleaseAssets(
            apkName = apkName,
            apkUrl = apkUrl,
            apkSizeBytes = apkSize,
            sha256Url = sha256Url
        )
    }

    private fun probeContentLength(url: String): Long {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .head()
                .header("User-Agent", userAgent())
                .build()
            client.newCall(req).execute().use { resp ->
                resp.header("Content-Length")?.toLongOrNull() ?: 0L
            }
        }.getOrDefault(0L)
    }

    private fun fetchSha256File(url: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent())
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                Regex("""([a-fA-F0-9]{64})""").find(body)?.groupValues?.getOrNull(1)?.lowercase()
            }
        }.getOrNull()
    }

    private fun fetchReleaseHistoryViaAtom(owner: String, repo: String): List<AppReleaseInfo> {
        val url = "https://github.com/$owner/$repo/releases.atom"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent())
            .header("Accept", "application/atom+xml,application/xml,text/xml")
            .build()

        val xml = client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                if (resp.code == 404) error("No published GitHub release found for $owner/$repo.")
                error("Unable to read GitHub releases feed (HTTP ${resp.code}).")
            }
            resp.body?.string().orEmpty()
        }

        if (xml.isBlank()) return emptyList()

        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(StringReader(xml))

        val results = mutableListOf<AppReleaseInfo>()
        var inEntry = false
        var currentTagName = ""
        var title = ""
        var link = ""
        var updated = ""
        var content = ""
        var idText = ""

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    currentTagName = parser.name.orEmpty()
                    if (currentTagName == "entry") {
                        inEntry = true
                        title = ""
                        link = ""
                        updated = ""
                        content = ""
                        idText = ""
                    } else if (inEntry && currentTagName == "link") {
                        val href = parser.getAttributeValue(null, "href").orEmpty()
                        if (href.isNotBlank()) link = href
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inEntry) {
                        val txt = parser.text.orEmpty()
                        when (currentTagName) {
                            "title" -> title += txt
                            "updated" -> updated += txt
                            "content" -> content += txt
                            "id" -> idText += txt
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "entry" && inEntry) {
                        inEntry = false
                        val tagFromLink = link.substringAfter("/releases/tag/", "")
                            .substringBefore('?')
                            .substringBefore('#')
                        val tagFromId = idText.substringAfterLast('/').trim()
                        val tag = Uri.decode(tagFromLink.ifBlank { tagFromId }).ifBlank { title.trim() }
                        val normalizedVersion = tag.removePrefix("v").removePrefix("V").trim()
                        val plainNotes = Html.fromHtml(content, Html.FROM_HTML_MODE_COMPACT)
                            .toString()
                            .trim()
                        val shaMatch = Regex("(?i)sha-?256[:\\s]+([a-f0-9]{64})").find(plainNotes)

                        results += AppReleaseInfo(
                            tagName = tag,
                            version = normalizedVersion,
                            name = title.trim().ifBlank { tag },
                            releaseNotes = plainNotes.ifBlank { "No release notes provided." },
                            publishedAt = updated.trim().take(10),
                            htmlUrl = link.ifBlank { "https://github.com/$owner/$repo/releases/tag/$tag" },
                            apkName = "ScribeStudio-v$normalizedVersion.apk",
                            apkDownloadUrl = null,
                            apkSizeBytes = 0L,
                            expectedSha256 = shaMatch?.groupValues?.getOrNull(1)
                        )
                    }
                    currentTagName = ""
                }
            }
            eventType = parser.next()
        }
        return results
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
                .header("User-Agent", userAgent())
            if (existingBytes > 0L && (release.apkSizeBytes <= 0L || existingBytes < release.apkSizeBytes)) {
                reqBuilder.header("Range", "bytes=$existingBytes-")
            } else if (existingBytes > 0L && release.apkSizeBytes > 0L && existingBytes == release.apkSizeBytes) {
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

    private class RateLimitedException(message: String) : IllegalStateException(message)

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
