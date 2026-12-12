package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

@Immutable
data class ReleaseInfo(
    val versionName: String,
    val tagName: String,
    val downloadUrl: String,
    val releaseNotes: String,
    val apkSizeBytes: Long = 0L,
)

private data class ReleaseApiInfo(
    val notes: String,
    val apkUrl: String?,
    val apkSizeBytes: Long,
)

sealed interface UpdateCheckResult {
    data class UpToDate(val currentVersion: String, val latestVersion: String) : UpdateCheckResult
    data class UpdateAvailable(val release: ReleaseInfo) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

object AppUpdater {

    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val DOWNLOAD_READ_TIMEOUT_MS = 60_000
    private const val MAX_REDIRECT_HOPS = 8
    private const val PROGRESS_EMIT_STEP_BYTES = 32L * 1024L

    private fun normalizedRepoPath(): String {
        val raw = BuildConfig.GITHUB_REPO.trim()
        return if (raw.startsWith("/")) raw else "/$raw"
    }

    suspend fun checkLatestRelease(): UpdateCheckResult = withContext(Dispatchers.IO) {
        val repoPath = normalizedRepoPath()
        val latestUrl = "https://github.com$repoPath/releases/latest"
        val currentVersion = BuildConfig.VERSION_NAME.trim().removePrefix("v")

        runCatching {
            val conn = openConnectionWithRedirects(
                initialUrl = latestUrl,
                readTimeoutMs = READ_TIMEOUT_MS,
                headers = mapOf(
                    "Accept" to "application/json",
                    "User-Agent" to "Sonora-Android/${BuildConfig.VERSION_NAME}",
                ),
            )

            try {
                val code = conn.responseCode
                if (code !in 200..399) {
                    return@runCatching UpdateCheckResult.Error("GitHub returned HTTP $code")
                }

                val body = conn.inputStream.bufferedReader().use { it.readText() }
                var tagName: String? = null
                var releaseNotes = ""
                var htmlApkUrl: String? = null

                val trimmed = body.trim()
                if (trimmed.startsWith("{")) {
                    val json = JSONObject(trimmed)
                    tagName = json.optString("tag_name").takeIf { it.isNotBlank() }
                    releaseNotes = json.optString("body", "")
                }

                if (tagName.isNullOrBlank()) {
                    val finalUrl = conn.url.toString()
                    if (finalUrl.contains("/releases/tag/")) {
                        tagName = finalUrl.substringAfterLast("/releases/tag/")
                            .substringBefore('?')
                            .substringBefore('#')
                            .trim()
                    }
                }

                if (tagName.isNullOrBlank()) {
                    val tagMatch = Regex("""releases/tag/([^"/?#<>\s]+)""").find(body)
                    tagName = tagMatch?.groupValues?.getOrNull(1)
                }

                val resolvedTag = tagName?.takeIf { it.isNotBlank() }
                    ?: return@runCatching UpdateCheckResult.Error("Could not determine latest release tag.")

                val latestVersion = resolvedTag.removePrefix("v").trim()
                if (compareSemanticVersions(latestVersion, currentVersion) <= 0) {
                    return@runCatching UpdateCheckResult.UpToDate(
                        currentVersion = currentVersion,
                        latestVersion = latestVersion,
                    )
                }

                val apiInfo = fetchReleaseApiInfo(repoPath, resolvedTag)
                val finalNotes = apiInfo?.notes?.ifBlank { releaseNotes } ?: releaseNotes
                val apkMatch = Regex("""href="([^"]*\.apk)"""", RegexOption.IGNORE_CASE).find(body)
                if (apkMatch != null) {
                    val path = apkMatch.groupValues[1]
                    htmlApkUrl = if (path.startsWith("http")) path else "https://github.com$path"
                }

                val downloadUrl = apiInfo?.apkUrl
                    ?: htmlApkUrl
                    ?: "https://github.com$repoPath/releases/download/$resolvedTag/app-release.apk"

                UpdateCheckResult.UpdateAvailable(
                    ReleaseInfo(
                        versionName = latestVersion,
                        tagName = resolvedTag,
                        downloadUrl = downloadUrl,
                        releaseNotes = finalNotes,
                        apkSizeBytes = apiInfo?.apkSizeBytes ?: 0L,
                    )
                )
            } finally {
                conn.disconnect()
            }
        }.getOrElse { error ->
            UpdateCheckResult.Error(error.message ?: "Unable to check GitHub for updates.")
        }
    }

    internal fun parseReleaseInfoFromApiJson(
        jsonText: String,
        fallbackTagName: String = "",
    ): ReleaseInfo? {
        return runCatching {
            val json = JSONObject(jsonText)
            val parsed = parseReleaseApiJsonObject(json)
            val tag = json.optString("tag_name").ifBlank { fallbackTagName }
            val version = tag.removePrefix("v").trim()
            val apkUrl = parsed.apkUrl ?: return@runCatching null
            ReleaseInfo(
                versionName = version,
                tagName = tag,
                downloadUrl = apkUrl,
                releaseNotes = parsed.notes,
                apkSizeBytes = parsed.apkSizeBytes,
            )
        }.getOrNull()
    }

    private fun parseReleaseApiJsonObject(json: JSONObject): ReleaseApiInfo {
        val notes = json.optString("body", "")
        val assets = json.optJSONArray("assets")
        var apkUrl: String? = null
        var apkSize = 0L
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    apkUrl = asset.optString("browser_download_url").takeIf { it.isNotBlank() }
                    apkSize = asset.optLong("size", 0L).coerceAtLeast(0L)
                    if (apkUrl != null) break
                }
            }
        }
        return ReleaseApiInfo(
            notes = notes,
            apkUrl = apkUrl,
            apkSizeBytes = apkSize,
        )
    }

    private fun fetchReleaseApiInfo(repoPath: String, tagName: String): ReleaseApiInfo? {
        return runCatching {
            val apiUrl = "https://api.github.com/repos$repoPath/releases/tags/$tagName"
            val conn = openConnectionWithRedirects(
                initialUrl = apiUrl,
                readTimeoutMs = READ_TIMEOUT_MS,
                headers = mapOf(
                    "Accept" to "application/vnd.github+json",
                    "User-Agent" to "Sonora-Android/${BuildConfig.VERSION_NAME}",
                ),
            )
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                parseReleaseApiJsonObject(json)
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun openConnectionWithRedirects(
        initialUrl: String,
        readTimeoutMs: Int,
        headers: Map<String, String>,
    ): HttpURLConnection {
        var currentUrl = initialUrl
        repeat(MAX_REDIRECT_HOPS + 1) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = readTimeoutMs
                headers.forEach { (key, value) -> setRequestProperty(key, value) }
            }
            val code = conn.responseCode
            if (code in setOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")?.trim().orEmpty()
                conn.disconnect()
                if (location.isBlank()) {
                    error("Redirect (HTTP $code) missing Location header")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
            } else {
                return conn
            }
        }
        error("Too many redirects while contacting update server")
    }

    suspend fun downloadAndInstallApk(
        context: Context,
        apkUrl: String,
        expectedSizeBytes: Long = 0L,
        onProgress: (Float) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val outFile = File(updatesDir, "release.apk")
            if (outFile.exists()) outFile.delete()

            val conn = openConnectionWithRedirects(
                initialUrl = apkUrl,
                readTimeoutMs = DOWNLOAD_READ_TIMEOUT_MS,
                headers = mapOf(
                    "User-Agent" to "Sonora-Android/${BuildConfig.VERSION_NAME}",
                    "Accept-Encoding" to "identity",
                    "Accept" to "application/vnd.android.package-archive, application/octet-stream, */*",
                ),
            )

            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    error("Download failed (HTTP $code)")
                }
                val contentLen = conn.contentLengthLong
                val totalBytes = when {
                    contentLen > 0L -> contentLen
                    expectedSizeBytes > 0L -> expectedSizeBytes
                    else -> 0L
                }
                var downloadedBytes = 0L
                var lastReportedBytes = 0L
                val buffer = ByteArray(16 * 1024)

                withContext(Dispatchers.Main.immediate) {
                    onProgress(0.01f)
                }

                conn.inputStream.use { input ->
                    outFile.outputStream().use { output ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloadedBytes += read

                            if (downloadedBytes - lastReportedBytes >= PROGRESS_EMIT_STEP_BYTES) {
                                lastReportedBytes = downloadedBytes
                                val fraction = if (totalBytes > 0L) {
                                    (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0.01f, 0.99f)
                                } else {
                                    (1f - kotlin.math.exp(-downloadedBytes / (14f * 1024f * 1024f)))
                                        .coerceIn(0.02f, 0.95f)
                                }
                                withContext(Dispatchers.Main.immediate) {
                                    onProgress(fraction)
                                }
                            }
                        }
                        output.flush()
                    }
                }
                if (downloadedBytes <= 0L || !outFile.exists() || outFile.length() <= 0L) {
                    error("Downloaded APK is empty.")
                }
                withContext(Dispatchers.Main.immediate) {
                    onProgress(1f)
                }
                outFile
            } finally {
                conn.disconnect()
            }
        }
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return context.packageManager.canRequestPackageInstalls()
    }

    fun createUnknownSourcesIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).apply {
            if (context !is android.app.Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    fun installApk(context: Context, apkFile: File): Result<Unit> = runCatching {
        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun formatApkSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        return when {
            bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
            bytes >= 1024L -> "${bytes / 1024L} KB"
            else -> "$bytes B"
        }
    }

    internal fun compareSemanticVersions(a: String, b: String): Int {
        val partsA = a.split('.', '-', '+').mapNotNull { it.filter(Char::isDigit).toIntOrNull() }
        val partsB = b.split('.', '-', '+').mapNotNull { it.filter(Char::isDigit).toIntOrNull() }
        val maxLen = maxOf(partsA.size, partsB.size)
        for (i in 0 until maxLen) {
            val va = partsA.getOrElse(i) { 0 }
            val vb = partsB.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }
}
