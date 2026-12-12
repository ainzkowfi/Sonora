package com.example.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.util.LruCache
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

@Immutable
data class AudioTrack(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val contentUri: Uri,
    val artworkUri: Uri,
    val folderPath: String,
    val folderName: String,
    val fileName: String,
    val dateAddedSec: Long,
) {
    val indexLetter: Char
        get() {
            val first = title.trim().firstOrNull()?.uppercaseChar() ?: return '#'
            return if (first in 'A'..'Z') first else '#'
        }
}

@Immutable
data class AudioFolder(
    val path: String,
    val name: String,
    val trackCount: Int,
    val artworkUri: Uri?,
)

data class MediaLibraryScanResult(
    val tracks: List<AudioTrack>,
    val folders: List<AudioFolder>,
    val allScannedTracks: List<AudioTrack>,
    val allDeviceFolders: List<AudioFolder>,
    val querySucceeded: Boolean = true,
)

object MediaStoreScanner {

    private const val BASIC_MIN_DURATION_MS = 15_000L
    private const val AUTO_IGNORE_MIN_DURATION_MS = 30_000L
    private val ALBUM_ART_URI = Uri.parse("content://media/external/audio/albumart")
    private val REPLAY_GAIN_REGEX = Regex("""([+-]?\d+(?:\.\d+)?)""")

    private sealed class CachedGain {
        data class Value(val db: Float) : CachedGain()
        data object None : CachedGain()
    }

    private val replayGainCache = LruCache<String, CachedGain>(64)

    suspend fun scanLibrary(
        context: Context,
        excludedFolders: Set<String> = emptySet(),
        autoIgnoreSystemAudio: Boolean = true,
    ): MediaLibraryScanResult = withContext(Dispatchers.IO) {
        val minDurationMs = if (autoIgnoreSystemAudio) {
            AUTO_IGNORE_MIN_DURATION_MS
        } else {
            BASIC_MIN_DURATION_MS
        }

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DATE_ADDED,
        )

        val selection = "${MediaStore.Audio.Media.DURATION} >= ?"
        val selectionArgs = arrayOf(minDurationMs.toString())
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        val overridesById = runCatching {
            AppDatabase.getInstance(context).trackOverrideDao().getAllOverrides().associateBy { it.trackId }
        }.getOrDefault(emptyMap())

        val scanned = mutableListOf<AudioTrack>()
        val noMediaFolderCache = HashMap<String, Boolean>()
        var querySucceeded = false

        val cursor = runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                sortOrder,
            )
        }.getOrNull()

        cursor?.use { cursor ->
            querySucceeded = true
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val dataCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            val displayNameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val dateAddedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val duration = cursor.getLong(durationCol)
                if (duration < minDurationMs) continue

                val filePath = cursor.getString(dataCol).orEmpty()
                val file = File(filePath)
                val folderPath = normalizeFolderPath(file.parent.orEmpty())
                val fileName = cursor.getString(displayNameCol) ?: file.name

                if (isInNoMediaDirectory(folderPath, noMediaFolderCache)) continue
                if (hasDisallowedAudioExtension(filePath, fileName)) continue
                if (autoIgnoreSystemAudio && isAutoIgnoredPath(filePath)) continue

                val folderName = file.parentFile?.name?.takeIf { it.isNotBlank() } ?: "Music"

                val rawTitle = cursor.getString(titleCol).orEmpty().trim()
                val title = rawTitle.ifEmpty { fileName.substringBeforeLast('.') }.ifEmpty { "Unknown Track" }
                val rawArtist = cursor.getString(artistCol).orEmpty().trim()
                val artist = if (rawArtist.isEmpty() || rawArtist == "<unknown>") "Unknown Artist" else rawArtist
                val rawAlbum = cursor.getString(albumCol).orEmpty().trim()
                val album = if (rawAlbum.isEmpty() || rawAlbum == "<unknown>") "Unknown Album" else rawAlbum
                val albumId = cursor.getLong(albumIdCol)

                val contentUri = ContentUris.withAppendedId(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    id,
                )
                val artworkUri = ContentUris.withAppendedId(ALBUM_ART_URI, albumId)

                val baseTrack = AudioTrack(
                    id = id,
                    title = title,
                    artist = artist,
                    album = album,
                    albumId = albumId,
                    durationMs = duration,
                    contentUri = contentUri,
                    artworkUri = artworkUri,
                    folderPath = folderPath,
                    folderName = folderName,
                    fileName = fileName,
                    dateAddedSec = cursor.getLong(dateAddedCol),
                )
                scanned.add(applyTrackOverride(baseTrack, overridesById[id]))
            }
        }

        val sortedAll = scanned.sortedWith(
            compareBy<AudioTrack> { it.indexLetter == '#' }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
        )

        val normalizedExcluded = excludedFolders
            .map { normalizeFolderPath(it) }
            .filterNot { isRootStoragePath(it) }
            .toHashSet()
        val visibleTracks = if (normalizedExcluded.isEmpty()) {
            sortedAll
        } else {
            sortedAll.filterNot { isFolderExcluded(it.folderPath, normalizedExcluded) }
        }

        val allDeviceFolders = buildFoldersFromTracks(sortedAll)
        val visibleFolders = buildFoldersFromTracks(visibleTracks)

        MediaLibraryScanResult(
            tracks = visibleTracks,
            folders = visibleFolders,
            allScannedTracks = sortedAll,
            allDeviceFolders = allDeviceFolders,
            querySucceeded = querySucceeded,
        )
    }

    /**
     * Lazily reads REPLAYGAIN_TRACK_GAIN (in dB) from FLAC Vorbis comments, OGG/Opus tags,
     * or ID3v2 TXXX frames when loading an active track.
     */
    suspend fun readReplayGainTrackDb(context: Context, uri: Uri): Float? {
        val key = uri.toString()
        when (val cached = replayGainCache.get(key)) {
            is CachedGain.Value -> return cached.db
            CachedGain.None -> return null
            null -> Unit
        }

        return withContext(Dispatchers.IO) {
            val parsed = runCatching {
                context.contentResolver.openInputStream(uri)?.use { raw ->
                    val input = BufferedInputStream(raw, 65536)
                    input.mark(16)
                    val magic = ByteArray(12)
                    val read = input.read(magic)
                    input.reset()
                    if (read < 4) return@use null

                    val rawValue = when {
                        magic[0] == 'f'.code.toByte() && magic[1] == 'L'.code.toByte() &&
                            magic[2] == 'a'.code.toByte() && magic[3] == 'C'.code.toByte() ->
                            extractFlacReplayGain(input)

                        magic[0] == 'I'.code.toByte() && magic[1] == 'D'.code.toByte() &&
                            magic[2] == '3'.code.toByte() ->
                            extractId3ReplayGain(input)

                        magic[0] == 'O'.code.toByte() && magic[1] == 'g'.code.toByte() &&
                            magic[2] == 'g'.code.toByte() && magic[3] == 'S'.code.toByte() ->
                            extractOggReplayGain(input)

                        read >= 8 && magic[4] == 'f'.code.toByte() && magic[5] == 't'.code.toByte() &&
                            magic[6] == 'y'.code.toByte() && magic[7] == 'p'.code.toByte() ->
                            extractMp4ReplayGain(input)

                        else -> null
                    }
                    rawValue?.let { parseDbValue(it) }
                }
            }.getOrNull()

            replayGainCache.put(key, if (parsed != null) CachedGain.Value(parsed) else CachedGain.None)
            parsed
        }
    }

    private fun parseDbValue(raw: String): Float? {
        val match = REPLAY_GAIN_REGEX.find(raw.trim()) ?: return null
        return match.groupValues[1].toFloatOrNull()?.coerceIn(-24f, 12f)
    }

    private fun extractFlacReplayGain(input: InputStream): String? {
        val magic = ByteArray(4)
        if (input.readFullyBytes(magic) < 4) return null

        val header = ByteArray(4)
        var isLast = false
        while (!isLast) {
            if (input.readFullyBytes(header) < 4) break
            val b0 = header[0].toInt() and 0xFF
            isLast = (b0 and 0x80) != 0
            val blockType = b0 and 0x7F
            val length = ((header[1].toInt() and 0xFF) shl 16) or
                ((header[2].toInt() and 0xFF) shl 8) or
                (header[3].toInt() and 0xFF)

            if (blockType == 4 && length in 8..2_097_152) {
                val blockData = ByteArray(length)
                if (input.readFullyBytes(blockData) == length) {
                    return parseVorbisCommentReplayGain(blockData)
                }
            } else {
                input.skipFullyBytes(length.toLong())
            }
        }
        return null
    }

    private fun extractOggReplayGain(input: InputStream): String? {
        val header = ByteArray(16384)
        val read = input.read(header)
        if (read <= 32) return null
        val vorbisIdx = findSubarrayBytes(header, read, "vorbis".toByteArray(StandardCharsets.US_ASCII), 0x03)
        if (vorbisIdx >= 0) {
            return parseVorbisCommentReplayGain(header, vorbisIdx + 7)
        }
        val opusIdx = findSubarrayBytes(header, read, "OpusTags".toByteArray(StandardCharsets.US_ASCII))
        if (opusIdx >= 0) {
            return parseVorbisCommentReplayGain(header, opusIdx + 8)
        }
        return null
    }

    private fun parseVorbisCommentReplayGain(data: ByteArray, startOffset: Int = 0): String? {
        if (data.size - startOffset < 8) return null
        val buf = ByteBuffer.wrap(data, startOffset, data.size - startOffset).order(ByteOrder.LITTLE_ENDIAN)
        val vendorLen = buf.int
        if (vendorLen < 0 || buf.remaining() < vendorLen + 4) return null
        buf.position(buf.position() + vendorLen)

        val commentCount = buf.int
        if (commentCount < 0 || commentCount > 10_000) return null

        var albumGainFallback: String? = null
        for (i in 0 until commentCount) {
            if (buf.remaining() < 4) break
            val len = buf.int
            if (len < 0 || buf.remaining() < len) break
            val bytes = ByteArray(len)
            buf.get(bytes)
            val entry = String(bytes, StandardCharsets.UTF_8)
            val eqIdx = entry.indexOf('=')
            if (eqIdx > 0) {
                val key = entry.substring(0, eqIdx).trim().uppercase()
                val value = entry.substring(eqIdx + 1).trim()
                if (key == "REPLAYGAIN_TRACK_GAIN" && value.isNotEmpty()) {
                    return value
                } else if (key == "REPLAYGAIN_ALBUM_GAIN" && value.isNotEmpty()) {
                    albumGainFallback = value
                }
            }
        }
        return albumGainFallback
    }

    private fun extractId3ReplayGain(input: InputStream): String? {
        val tagHeader = ByteArray(10)
        if (input.readFullyBytes(tagHeader) < 10) return null
        val versionMajor = tagHeader[3].toInt() and 0xFF
        val flags = tagHeader[5].toInt() and 0xFF
        val tagSize = ((tagHeader[6].toInt() and 0x7F) shl 21) or
            ((tagHeader[7].toInt() and 0x7F) shl 14) or
            ((tagHeader[8].toInt() and 0x7F) shl 7) or
            (tagHeader[9].toInt() and 0x7F)
        if (tagSize <= 0 || tagSize > 8_388_608) return null

        val tagData = ByteArray(minOf(tagSize, 524_288))
        val bytesRead = input.readFullyBytes(tagData)
        var pos = 0
        if ((flags and 0x40) != 0 && bytesRead >= 4) {
            val extSize = if (versionMajor == 4) {
                ((tagData[0].toInt() and 0x7F) shl 21) or
                    ((tagData[1].toInt() and 0x7F) shl 14) or
                    ((tagData[2].toInt() and 0x7F) shl 7) or
                    (tagData[3].toInt() and 0x7F)
            } else {
                4 + (((tagData[0].toInt() and 0xFF) shl 24) or
                    ((tagData[1].toInt() and 0xFF) shl 16) or
                    ((tagData[2].toInt() and 0xFF) shl 8) or
                    (tagData[3].toInt() and 0xFF))
            }
            if (extSize in 4 until bytesRead) {
                pos = extSize
            }
        }
        var albumGainFallback: String? = null

        while (pos + 10 <= bytesRead) {
            val frameId = String(tagData, pos, 4, StandardCharsets.ISO_8859_1)
            if (frameId.all { it == '\u0000' }) break

            val frameSize = if (versionMajor == 4) {
                ((tagData[pos + 4].toInt() and 0x7F) shl 21) or
                    ((tagData[pos + 5].toInt() and 0x7F) shl 14) or
                    ((tagData[pos + 6].toInt() and 0x7F) shl 7) or
                    (tagData[pos + 7].toInt() and 0x7F)
            } else {
                ((tagData[pos + 4].toInt() and 0xFF) shl 24) or
                    ((tagData[pos + 5].toInt() and 0xFF) shl 16) or
                    ((tagData[pos + 6].toInt() and 0xFF) shl 8) or
                    (tagData[pos + 7].toInt() and 0xFF)
            }
            pos += 10
            if (frameSize <= 0 || pos + frameSize > bytesRead) break

            if (frameId == "TXXX") {
                val decoded = decodeId3TxxxKeyValue(tagData, pos, frameSize)
                if (decoded != null) {
                    val (key, value) = decoded
                    if (key == "REPLAYGAIN_TRACK_GAIN") return value
                    if (key == "REPLAYGAIN_ALBUM_GAIN") albumGainFallback = value
                }
            }
            pos += frameSize
        }
        return albumGainFallback
    }

    private fun decodeId3TxxxKeyValue(data: ByteArray, offset: Int, length: Int): Pair<String, String>? {
        if (length < 3) return null
        val encodingByte = data[offset].toInt() and 0xFF
        val charset = when (encodingByte) {
            1 -> StandardCharsets.UTF_16
            2 -> StandardCharsets.UTF_16BE
            3 -> StandardCharsets.UTF_8
            else -> StandardCharsets.ISO_8859_1
        }
        val twoByte = encodingByte == 1 || encodingByte == 2
        val end = offset + length
        val descStart = offset + 1
        var valueStart = end
        var i = descStart
        if (twoByte) {
            while (i + 1 < end) {
                if (data[i] == 0.toByte() && data[i + 1] == 0.toByte()) {
                    valueStart = i + 2
                    break
                }
                i += 2
            }
        } else {
            while (i < end) {
                if (data[i] == 0.toByte()) {
                    valueStart = i + 1
                    break
                }
                i++
            }
        }
        val descEnd = if (twoByte) (valueStart - 2).coerceAtLeast(descStart) else (valueStart - 1).coerceAtLeast(descStart)
        val desc = String(data, descStart, descEnd - descStart, charset).trim('\u0000', ' ').uppercase()
        if (valueStart >= end) return null
        val value = String(data, valueStart, end - valueStart, charset).trim('\u0000', ' ')
        return if (desc.isNotEmpty() && value.isNotEmpty()) desc to value else null
    }

    private fun extractMp4ReplayGain(input: InputStream): String? {
        val header = ByteArray(8)
        while (input.readFullyBytes(header) == 8) {
            val size = ((header[0].toLong() and 0xFFL) shl 24) or
                ((header[1].toLong() and 0xFFL) shl 16) or
                ((header[2].toLong() and 0xFFL) shl 8) or
                (header[3].toLong() and 0xFFL)
            val atomName = String(header, 4, 4, StandardCharsets.ISO_8859_1)
            if (size < 8L) break
            val payloadSize = size - 8L
            if (atomName == "moov" && payloadSize in 8L..4_194_304L) {
                val moovData = ByteArray(payloadSize.toInt())
                if (input.readFullyBytes(moovData) == moovData.size) {
                    return scanMp4IlstReplayGain(moovData)
                }
                break
            } else {
                input.skipFullyBytes(payloadSize)
            }
        }
        return null
    }

    private fun scanMp4IlstReplayGain(moovData: ByteArray): String? {
        val marker = "replaygain_".toByteArray(StandardCharsets.US_ASCII)
        var searchFrom = 0
        var albumFallback: String? = null
        while (searchFrom <= moovData.size - marker.size) {
            val found = findSubarrayBytes(moovData, moovData.size, marker, startFrom = searchFrom)
            if (found < 0) break
            searchFrom = found + marker.size

            val keyEnd = (found until minOf(moovData.size, found + 40)).firstOrNull {
                val c = moovData[it].toInt().toChar()
                !(c.isLetterOrDigit() || c == '_')
            } ?: continue
            val key = String(moovData, found, keyEnd - found, StandardCharsets.US_ASCII).uppercase()
            if (key != "REPLAYGAIN_TRACK_GAIN" && key != "REPLAYGAIN_ALBUM_GAIN") continue

            val dataAtom = "data".toByteArray(StandardCharsets.US_ASCII)
            val dataIdx = findSubarrayBytes(
                haystack = moovData,
                limit = minOf(moovData.size, keyEnd + 16),
                needle = dataAtom,
                startFrom = keyEnd,
            )
            if (dataIdx >= 12) {
                val atomLen = ((moovData[dataIdx - 4].toInt() and 0xFF) shl 24) or
                    ((moovData[dataIdx - 3].toInt() and 0xFF) shl 16) or
                    ((moovData[dataIdx - 2].toInt() and 0xFF) shl 8) or
                    (moovData[dataIdx - 1].toInt() and 0xFF)
                val valStart = dataIdx + 12
                val valEnd = minOf(moovData.size, dataIdx - 4 + atomLen)
                if (valEnd > valStart) {
                    val value = String(moovData, valStart, valEnd - valStart, StandardCharsets.UTF_8).trim('\u0000', ' ')
                    if (key == "REPLAYGAIN_TRACK_GAIN" && value.isNotEmpty()) return value
                    if (key == "REPLAYGAIN_ALBUM_GAIN" && value.isNotEmpty()) albumFallback = value
                }
            }
        }
        return albumFallback
    }

    private fun findSubarrayBytes(
        haystack: ByteArray,
        limit: Int,
        needle: ByteArray,
        prefixByte: Byte? = null,
        startFrom: Int = 0,
    ): Int {
        outer@ for (i in startFrom..(limit - needle.size)) {
            if (prefixByte != null && (i == 0 || haystack[i - 1] != prefixByte)) continue
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return if (prefixByte != null) i - 1 else i
        }
        return -1
    }

    private fun InputStream.readFullyBytes(buffer: ByteArray): Int {
        var offset = 0
        while (offset < buffer.size) {
            val count = read(buffer, offset, buffer.size - offset)
            if (count <= 0) break
            offset += count
        }
        return offset
    }

    private fun InputStream.skipFullyBytes(bytes: Long) {
        var remaining = bytes
        while (remaining > 0) {
            val skipped = skip(remaining)
            if (skipped <= 0) {
                if (read() == -1) break
                remaining--
            } else {
                remaining -= skipped
            }
        }
    }

    fun buildFoldersFromTracks(tracks: List<AudioTrack>): List<AudioFolder> {
        return tracks
            .groupBy { normalizeFolderPath(it.folderPath) }
            .filterKeys { !isRootStoragePath(it) }
            .map { (path, groupTracks) ->
                AudioFolder(
                    path = path,
                    name = groupTracks.first().folderName,
                    trackCount = groupTracks.size,
                    artworkUri = groupTracks.firstOrNull()?.artworkUri,
                )
            }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    fun applyTrackOverride(
        track: AudioTrack,
        override: TrackOverrideEntity?,
    ): AudioTrack {
        if (override == null) return track
        val customArtUri = override.customCoverUri
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { Uri.parse(it) }
        return track.copy(
            title = override.title?.takeIf { it.isNotBlank() } ?: track.title,
            artist = override.artist?.takeIf { it.isNotBlank() } ?: track.artist,
            album = override.album?.takeIf { it.isNotBlank() } ?: track.album,
            artworkUri = customArtUri ?: track.artworkUri,
        )
    }

    fun normalizeFolderPath(path: String): String {
        val trimmed = path.trim().replace('\\', '/')
        val stripped = trimmed.trimEnd('/')
        return if (stripped.isEmpty() && trimmed.startsWith("/")) "/" else stripped
    }

    private val ROOT_EMULATED_STORAGE_REGEX = Regex("^/storage/emulated/\\d+$")

    fun isRootStoragePath(path: String): Boolean {
        val normalized = normalizeFolderPath(path).lowercase()
        return normalized.isEmpty() ||
            normalized == "/" ||
            normalized == "/storage" ||
            normalized == "/storage/emulated" ||
            normalized == "/storage/emulated/0" ||
            normalized == "storage/emulated/0" ||
            ROOT_EMULATED_STORAGE_REGEX.matches(normalized)
    }

    fun isFolderExcluded(folderPath: String, normalizedExcluded: Set<String>): Boolean {
        if (normalizedExcluded.isEmpty()) return false
        val normalized = normalizeFolderPath(folderPath).lowercase()
        if (normalized.isEmpty()) return false
        return normalizedExcluded.any { excluded ->
            val ex = normalizeFolderPath(excluded).lowercase()
            ex.isNotEmpty() &&
                !isRootStoragePath(ex) &&
                (normalized == ex || normalized.startsWith("$ex/"))
        }
    }

    private val DISALLOWED_AUDIO_EXTENSIONS = setOf("amr", "3gp", "awb")

    private fun hasDisallowedAudioExtension(filePath: String, fileName: String): Boolean {
        val extFromPath = filePath.substringAfterLast('.', "").lowercase()
        val extFromName = fileName.substringAfterLast('.', "").lowercase()
        return extFromPath in DISALLOWED_AUDIO_EXTENSIONS || extFromName in DISALLOWED_AUDIO_EXTENSIONS
    }

    private fun isInNoMediaDirectory(
        folderPath: String,
        cache: MutableMap<String, Boolean>,
    ): Boolean {
        if (folderPath.isBlank()) return false
        cache[folderPath]?.let { return it }

        var dir: File? = File(folderPath)
        var detected = false
        while (dir != null) {
            val pathKey = normalizeFolderPath(dir.absolutePath)
            val cached = cache[pathKey]
            if (cached != null) {
                detected = cached
                break
            }
            if (pathKey == "/storage" || pathKey == "/storage/emulated" || pathKey == "/storage/emulated/0" || pathKey == "/") {
                break
            }
            val noMediaFile = File(dir, ".nomedia")
            if (runCatching { noMediaFile.exists() }.getOrDefault(false)) {
                detected = true
                break
            }
            dir = dir.parentFile
        }

        cache[folderPath] = detected
        return detected
    }

    private fun isAutoIgnoredPath(path: String): Boolean {
        if (path.isEmpty()) return false
        val lower = path.lowercase()
        if (lower.contains("/android/data/") ||
            lower.contains("/whatsapp/") ||
            lower.contains("/messenger/") ||
            lower.contains("/recordings/") ||
            lower.contains("/sound_recorder/") ||
            lower.contains("/callrecordings/") ||
            lower.contains("/notifications/") ||
            lower.contains("/ringtones/") ||
            lower.contains("/alarms/")
        ) {
            return true
        }
        return false
    }
}
