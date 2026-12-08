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

@Immutable
data class ReleaseInfo(
    val versionName: String,
    val tagName: String,
    val downloadUrl: String,
    val releaseNotes: String,
)

sealed interface UpdateCheckResult {
    data class UpToDate(val currentVersion: String, val latestVersion: String) : UpdateCheckResult
    data class UpdateAvailable(val release: ReleaseInfo) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

object AppUpdater {

    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 20_000

    private fun normalizedRepoPath(): String {
        val raw = BuildConfig.GITHUB_REPO.trim()
        return if (raw.startsWith("/")) raw else "/$raw"
    }

    suspend fun checkLatestRelease(): UpdateCheckResult = withContext(Dispatchers.IO) {
        val repoPath = normalizedRepoPath()
        val latestUrl = "https://github.com$repoPath/releases/latest"
        val currentVersion = BuildConfig.VERSION_NAME.trim().removePrefix("v")

        runCatching {
            val conn = (URL(latestUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "Sonora-Android/${BuildConfig.VERSION_NAME}")
            }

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
                val finalNotes = apiInfo?.first?.ifBlank { releaseNotes } ?: releaseNotes
                val apkMatch = Regex("""href="([^"]*\.apk)"""", RegexOption.IGNORE_CASE).find(body)
                if (apkMatch != null) {
                    val path = apkMatch.groupValues[1]
                    htmlApkUrl = if (path.startsWith("http")) path else "https://github.com$path"
                }

                val downloadUrl = apiInfo?.second
                    ?: htmlApkUrl
                    ?: "https://github.com$repoPath/releases/download/$resolvedTag/app-release.apk"

                UpdateCheckResult.UpdateAvailable(
                    ReleaseInfo(
                        versionName = latestVersion,
                        tagName = resolvedTag,
                        downloadUrl = downloadUrl,
                        releaseNotes = finalNotes,
                    )
                )
            } finally {
                conn.disconnect()
            }
        }.getOrElse { error ->
            UpdateCheckResult.Error(error.message ?: "Unable to check GitHub for updates.")
        }
    }

    private fun fetchReleaseApiInfo(repoPath: String, tagName: String): Pair<String, String?>? {
        return runCatching {
            val apiUrl = "https://api.github.com/repos$repoPath/releases/tags/$tagName"
            val conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Sonora-Android/${BuildConfig.VERSION_NAME}")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                val notes = json.optString("body", "")
                val assets = json.optJSONArray("assets")
                var apkUrl: String? = null
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = asset.optString("browser_download_url").takeIf { it.isNotBlank() }
                            if (apkUrl != null) break
                        }
                    }
                }
                notes to apkUrl
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    suspend fun downloadApk(
        context: Context,
        downloadUrl: String,
        onProgress: (Float) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val outFile = File(updatesDir, "release.apk")
            if (outFile.exists()) outFile.delete()

            val conn = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = 60_000
                setRequestProperty("User-Agent", "Sonora-Android/${BuildConfig.VERSION_NAME}")
            }

            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    error("Download failed (HTTP $code)")
                }
                val totalBytes = conn.contentLengthLong
                var downloadedBytes = 0L
                val buffer = ByteArray(8 * 1024)

                conn.inputStream.use { input ->
                    outFile.outputStream().use { output ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloadedBytes += read
                            if (totalBytes > 0L) {
                                onProgress((downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                        output.flush()
                    }
                }
                onProgress(1f)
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
