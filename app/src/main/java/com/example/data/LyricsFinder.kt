package com.example.data

import androidx.compose.runtime.Immutable
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlin.math.roundToInt

@Immutable
data class LyricCandidate(
    val id: Long,
    val trackName: String,
    val artistName: String,
    val albumName: String,
    val durationSec: Int,
    val syncedLyrics: String?,
    val plainLyrics: String?,
) {
    val isSynced: Boolean
        get() = !syncedLyrics.isNullOrBlank()

    val preferredRawLyrics: String?
        get() = syncedLyrics?.takeIf { it.isNotBlank() } ?: plainLyrics?.takeIf { it.isNotBlank() }
}

sealed interface LyricsSearchResult {
    data class Success(val candidates: List<LyricCandidate>) : LyricsSearchResult
    data class Error(val message: String) : LyricsSearchResult
}

object LyricsFinder {

    private const val BASE_URL = "https://lrclib.net"
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 12_000
    private val USER_AGENT =
        "Sonora-Android/${BuildConfig.VERSION_NAME} (https://github.com${BuildConfig.GITHUB_REPO})"

    suspend fun searchLyrics(
        trackName: String,
        artistName: String,
        albumName: String = "",
        durationMs: Long = 0L,
        useExactGet: Boolean = true,
    ): LyricsSearchResult = withContext(Dispatchers.IO) {
        val cleanTrack = trackName.trim()
        val cleanArtist = artistName.trim()
            .takeUnless { it.equals("Unknown Artist", ignoreCase = true) }
            .orEmpty()
        val cleanAlbum = albumName.trim()
            .takeUnless { it.equals("Unknown Album", ignoreCase = true) }
            .orEmpty()

        if (cleanTrack.isEmpty() && cleanArtist.isEmpty()) {
            return@withContext LyricsSearchResult.Success(emptyList())
        }

        val collected = LinkedHashMap<Long, LyricCandidate>()
        var lastNetworkError: Throwable? = null

        // 1. Exact match lookup via /api/get when track, artist, and duration are known
        if (useExactGet && cleanTrack.isNotEmpty() && cleanArtist.isNotEmpty() && durationMs > 0L) {
            val durationSec = (durationMs / 1000.0).roundToInt().coerceAtLeast(1)
            val params = buildList {
                add("track_name=${encode(cleanTrack)}")
                add("artist_name=${encode(cleanArtist)}")
                if (cleanAlbum.isNotEmpty()) {
                    add("album_name=${encode(cleanAlbum)}")
                }
                add("duration=$durationSec")
            }
            val exactUrl = "$BASE_URL/api/get?${params.joinToString("&")}"
            val exactResult = fetchJson(exactUrl, treat404AsEmpty = true)
            exactResult.onSuccess { body ->
                if (body != null && body.trimStart().startsWith("{")) {
                    parseCandidate(JSONObject(body))?.let { candidate ->
                        collected[candidate.id] = candidate
                    }
                }
            }.onFailure { err ->
                lastNetworkError = err
            }
        }

        // 2. Structured field search via /api/search?track_name=...&artist_name=...
        if (cleanTrack.isNotEmpty() && cleanArtist.isNotEmpty()) {
            val structuredUrl =
                "$BASE_URL/api/search?track_name=${encode(cleanTrack)}&artist_name=${encode(cleanArtist)}"
            val structuredResult = fetchJson(structuredUrl, treat404AsEmpty = true)
            structuredResult.onSuccess { body ->
                parseCandidateArray(body).forEach { candidate ->
                    collected.putIfAbsent(candidate.id, candidate)
                }
            }.onFailure { err ->
                if (lastNetworkError == null) lastNetworkError = err
            }
        }

        // 3. Keyword fallback via /api/search?q=... (for manual edits or partial metadata)
        val combinedKeyword = listOf(cleanTrack, cleanArtist)
            .filter { it.isNotEmpty() }
            .joinToString(" ")
        if (collected.isEmpty() && combinedKeyword.isNotEmpty()) {
            val keywordUrl = "$BASE_URL/api/search?q=${encode(combinedKeyword)}"
            val keywordResult = fetchJson(keywordUrl, treat404AsEmpty = true)
            keywordResult.onSuccess { body ->
                parseCandidateArray(body).forEach { candidate ->
                    collected.putIfAbsent(candidate.id, candidate)
                }
            }.onFailure { err ->
                if (lastNetworkError == null) lastNetworkError = err
            }
        }

        if (collected.isEmpty() && lastNetworkError != null) {
            val message = lastNetworkError?.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Unable to reach LRCLIB. Check your internet connection."
            return@withContext LyricsSearchResult.Error(message)
        }

        val sorted = collected.values
            .filter { !it.syncedLyrics.isNullOrBlank() || !it.plainLyrics.isNullOrBlank() }
            .sortedWith(
                compareByDescending<LyricCandidate> { it.isSynced }
                    .thenBy { candidate ->
                        if (durationMs > 0L && candidate.durationSec > 0) {
                            kotlin.math.abs(candidate.durationSec - (durationMs / 1000L).toInt())
                        } else {
                            0
                        }
                    }
            )

        LyricsSearchResult.Success(sorted)
    }

    private fun fetchJson(urlString: String, treat404AsEmpty: Boolean): Result<String?> = runCatching {
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            val statusCode = connection.responseCode
            if (statusCode == HttpURLConnection.HTTP_NOT_FOUND && treat404AsEmpty) {
                return@runCatching null
            }
            if (statusCode !in 200..299) {
                val errText = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IllegalStateException("LRCLIB returned HTTP $statusCode ${errText.take(120)}".trim())
            }
            connection.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun parseCandidateArray(rawJson: String?): List<LyricCandidate> {
        val trimmed = rawJson?.trim().orEmpty()
        if (!trimmed.startsWith("[")) return emptyList()
        val array = JSONArray(trimmed)
        val result = ArrayList<LyricCandidate>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            parseCandidate(obj)?.let { result.add(it) }
        }
        return result
    }

    private fun parseCandidate(obj: JSONObject): LyricCandidate? {
        val id = obj.optLong("id", -1L)
        if (id < 0L) return null
        val synced = obj.optNonNullString("syncedLyrics")
        val plain = obj.optNonNullString("plainLyrics")
        if (synced.isNullOrBlank() && plain.isNullOrBlank()) return null

        return LyricCandidate(
            id = id,
            trackName = obj.optNonNullString("trackName") ?: "Unknown Track",
            artistName = obj.optNonNullString("artistName") ?: "Unknown Artist",
            albumName = obj.optNonNullString("albumName") ?: "",
            durationSec = obj.optDouble("duration", 0.0).roundToInt().coerceAtLeast(0),
            syncedLyrics = synced,
            plainLyrics = plain,
        )
    }

    private fun JSONObject.optNonNullString(key: String): String? {
        if (isNull(key)) return null
        return optString(key).takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())
}
