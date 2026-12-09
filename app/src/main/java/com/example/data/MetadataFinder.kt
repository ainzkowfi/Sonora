package com.example.data

import androidx.compose.runtime.Immutable
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

@Immutable
data class MetadataCandidate(
    val trackId: Long,
    val trackName: String,
    val artistName: String,
    val collectionName: String,
    val trackNumber: Int,
    val releaseYear: String,
    val primaryGenreName: String,
    val artworkUrl100: String,
    val highResArtworkUrl: String,
)

sealed interface MetadataSearchResult {
    data class Success(val candidates: List<MetadataCandidate>) : MetadataSearchResult
    data class Error(val message: String) : MetadataSearchResult
}

object MetadataFinder {

    private const val SEARCH_ENDPOINT = "https://itunes.apple.com/search"
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 14_000
    private const val MAX_ARTWORK_BYTES = 10 * 1024 * 1024
    private val USER_AGENT =
        "Sonora-Android/${BuildConfig.VERSION_NAME} (https://github.com${BuildConfig.GITHUB_REPO})"

    suspend fun searchMetadata(query: String): MetadataSearchResult = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) {
            return@withContext MetadataSearchResult.Success(emptyList())
        }

        val encodedQuery = URLEncoder.encode(cleanQuery, StandardCharsets.UTF_8.name())
        val requestUrl = "$SEARCH_ENDPOINT?term=$encodedQuery&media=music&entity=song&limit=10"

        val result = runCatching {
            val connection = (URL(requestUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", USER_AGENT)
            }
            try {
                val statusCode = connection.responseCode
                if (statusCode !in 200..299) {
                    throw IllegalStateException("iTunes Search returned HTTP $statusCode")
                }
                val rawBody = connection.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
                parseSearchResponse(rawBody)
            } finally {
                connection.disconnect()
            }
        }

        result.fold(
            onSuccess = { candidates -> MetadataSearchResult.Success(candidates) },
            onFailure = { error ->
                MetadataSearchResult.Error(
                    error.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "Unable to reach metadata catalog. Check your internet connection."
                )
            }
        )
    }

    suspend fun downloadCoverBytes(url: String): ByteArray? = withContext(Dispatchers.IO) {
        val trimmedUrl = url.trim()
        if (trimmedUrl.isEmpty()) return@withContext null

        runCatching {
            val connection = (URL(trimmedUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", USER_AGENT)
            }
            try {
                if (connection.responseCode !in 200..299) return@runCatching null
                val buffer = ByteArray(8192)
                val output = ByteArrayOutputStream()
                var totalRead = 0
                connection.inputStream.use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        totalRead += read
                        if (totalRead > MAX_ARTWORK_BYTES) {
                            return@runCatching null
                        }
                        output.write(buffer, 0, read)
                    }
                }
                output.toByteArray().takeIf { it.isNotEmpty() }
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    private fun parseSearchResponse(rawJson: String): List<MetadataCandidate> {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("{")) return emptyList()
        val root = JSONObject(trimmed)
        val results = root.optJSONArray("results") ?: return emptyList()

        val candidates = ArrayList<MetadataCandidate>(results.length())
        for (i in 0 until results.length()) {
            val obj = results.optJSONObject(i) ?: continue
            val trackName = obj.optNonNullString("trackName") ?: continue
            val artistName = obj.optNonNullString("artistName") ?: "Unknown Artist"
            val collectionName = obj.optNonNullString("collectionName") ?: ""
            val trackNumber = obj.optInt("trackNumber", 0).coerceAtLeast(0)
            val releaseDate = obj.optNonNullString("releaseDate").orEmpty()
            val releaseYear = extractYear(releaseDate)
            val genre = obj.optNonNullString("primaryGenreName") ?: ""
            val thumbUrl = obj.optNonNullString("artworkUrl100") ?: ""
            val highResUrl = if (thumbUrl.contains("100x100bb")) {
                thumbUrl.replace("100x100bb", "1000x1000bb")
            } else {
                thumbUrl
            }
            val trackId = obj.optLong("trackId", i.toLong())

            candidates.add(
                MetadataCandidate(
                    trackId = trackId,
                    trackName = trackName,
                    artistName = artistName,
                    collectionName = collectionName,
                    trackNumber = trackNumber,
                    releaseYear = releaseYear,
                    primaryGenreName = genre,
                    artworkUrl100 = thumbUrl,
                    highResArtworkUrl = highResUrl,
                )
            )
        }
        return candidates
    }

    private fun extractYear(releaseDate: String): String {
        if (releaseDate.length < 4) return ""
        val prefix = releaseDate.substring(0, 4)
        return if (prefix.all { it.isDigit() }) prefix else ""
    }

    private fun JSONObject.optNonNullString(key: String): String? {
        if (isNull(key)) return null
        return optString(key).takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
    }
}
