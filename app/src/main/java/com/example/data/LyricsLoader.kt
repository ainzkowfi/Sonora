package com.example.data

import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.Locale

@Immutable
data class LyricLine(
    val timestampMs: Long?,
    val text: String,
)

@Immutable
data class LyricsContent(
    val lines: List<LyricLine>,
    val isSynced: Boolean,
    val sourceLabel: String,
)

sealed interface LyricsImportResult {
    data class Success(
        val lyrics: LyricsContent,
        val embeddedIntoFile: Boolean,
    ) : LyricsImportResult

    data class RequiresWritePermission(
        val pendingIntent: PendingIntent,
        val rawLyrics: String,
        val fallbackLyrics: LyricsContent,
    ) : LyricsImportResult

    data class Failure(val message: String) : LyricsImportResult
}

object LyricsLoader {

    private val LRC_TAG_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val OFFSET_REGEX = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)
    private val METADATA_TAG_REGEX = Regex("""^\[[a-zA-Z]{2,}:.*]$""")

    suspend fun loadLyrics(context: Context, track: AudioTrack): LyricsContent? =
        withContext(Dispatchers.IO) {
            val db = AppDatabase.getInstance(context)

            // 1. Track metadata override lyrics (saved when editing tags or on fragmented containers)
            val overrideLyrics = runCatching {
                db.trackOverrideDao().getOverride(track.id)?.lyrics
            }.getOrNull()
            if (!overrideLyrics.isNullOrBlank()) {
                val parsed = parseLyricsText(overrideLyrics, sourceLabel = "Override")
                if (parsed != null) return@withContext parsed
            }

            // 2. Embedded Audio Tags (Vorbis LYRICS/UNSYNCEDLYRICS, ID3 USLT/SYLT/TXXX, MP4 ©lyr)
            readEmbeddedLyrics(context, track)?.let { rawEmbedded ->
                val parsed = parseLyricsText(rawEmbedded, sourceLabel = "Embedded")
                if (parsed != null) return@withContext parsed
            }

            // 3. Sidecar .lrc file alongside the audio file
            readSidecarLrc(context, track)?.let { rawLrc ->
                val parsed = parseLyricsText(rawLrc, sourceLabel = "LRC")
                if (parsed != null) return@withContext parsed
            }

            // 4. Offline Room ImportedLyricsEntity fallback
            val imported = runCatching {
                db.importedLyricsDao().getImportedLyrics(track.id)
            }.getOrNull()
            if (imported != null && imported.lyricsContent.isNotBlank()) {
                val parsed = parseLyricsText(imported.lyricsContent, sourceLabel = "Imported")
                if (parsed != null) return@withContext parsed
            }

            null
        }

    suspend fun importLyrics(
        context: Context,
        track: AudioTrack,
        candidate: LyricCandidate,
    ): LyricsImportResult = withContext(Dispatchers.IO) {
        val rawLyrics = candidate.preferredRawLyrics?.trim()
        if (rawLyrics.isNullOrEmpty()) {
            return@withContext LyricsImportResult.Failure("Selected entry has no lyrics text.")
        }

        val parsedFallback = parseLyricsText(
            rawText = rawLyrics,
            sourceLabel = "Imported",
        ) ?: return@withContext LyricsImportResult.Failure("Could not parse selected lyrics.")

        // Immediately persist Room fallback so lyrics work even on fragmented containers or if permission is denied
        TagWriter.saveLyricsFallbackToRoom(
            context = context,
            trackId = track.id,
            rawLyrics = rawLyrics,
            isSynced = parsedFallback.isSynced,
        )

        when (val writeResult = TagWriter.writeEmbeddedLyrics(context, track, rawLyrics)) {
            is TagWriteResult.Success -> {
                LyricsImportResult.Success(
                    lyrics = parsedFallback.copy(sourceLabel = "Embedded"),
                    embeddedIntoFile = true,
                )
            }
            is TagWriteResult.RequiresWritePermission -> {
                LyricsImportResult.RequiresWritePermission(
                    pendingIntent = writeResult.pendingIntent,
                    rawLyrics = rawLyrics,
                    fallbackLyrics = parsedFallback,
                )
            }
            is TagWriteResult.Error -> {
                LyricsImportResult.Success(
                    lyrics = parsedFallback,
                    embeddedIntoFile = false,
                )
            }
        }
    }

    suspend fun completeLyricsImportAfterPermission(
        context: Context,
        track: AudioTrack,
        rawLyrics: String,
    ): LyricsContent? = withContext(Dispatchers.IO) {
        val writeResult = TagWriter.writeEmbeddedLyricsAfterPermission(context, track, rawLyrics)
        val label = if (writeResult is TagWriteResult.Success) "Embedded" else "Imported"
        parseLyricsText(rawLyrics, sourceLabel = label)
    }

    fun extractPreviewSnippet(rawLyrics: String, maxLines: Int = 3): String {
        return rawLyrics
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lines()
            .asSequence()
            .map { line -> sanitizeLyricText(LRC_TAG_REGEX.replace(line, "")) }
            .filter { it.isNotEmpty() && !METADATA_TAG_REGEX.matches(it) }
            .take(maxLines)
            .joinToString("\n")
    }

    private fun tryWriteSidecarLrc(
        context: Context,
        track: AudioTrack,
        rawLyrics: String,
    ): Boolean {
        if (track.folderPath.isBlank() || track.fileName.isBlank()) return false
        val baseName = track.fileName.substringBeforeLast('.')
        val lrcFileName = "$baseName.lrc"
        val candidatePath = "${track.folderPath}/$lrcFileName"

        // Attempt 1: Direct POSIX file write alongside the audio file
        val directWritten = runCatching {
            val directFile = File(candidatePath)
            directFile.parentFile?.let { parent ->
                if (!parent.exists()) parent.mkdirs()
            }
            directFile.writeText(rawLyrics, Charsets.UTF_8)
            MediaScannerConnection.scanFile(context, arrayOf(candidatePath), arrayOf("text/plain"), null)
            true
        }.getOrDefault(false)
        if (directWritten) return true

        // Attempt 2: Overwrite existing MediaStore.Files .lrc entry if already indexed
        val updatedExistingUri = runCatching {
            val projection = arrayOf(MediaStore.Files.FileColumns._ID)
            val selection = "${MediaStore.Files.FileColumns.DATA} = ?"
            val args = arrayOf(candidatePath)
            context.contentResolver.query(
                MediaStore.Files.getContentUri("external"),
                projection,
                selection,
                args,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val fileId = cursor.getLong(0)
                    val uri = MediaStore.Files.getContentUri("external", fileId)
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(rawLyrics.toByteArray(Charsets.UTF_8))
                        out.flush()
                    }
                    true
                } else {
                    false
                }
            } ?: false
        }.getOrDefault(false)
        if (updatedExistingUri) return true

        // Attempt 3: Scoped-storage MediaStore insertion via RELATIVE_PATH when inside primary external storage
        return runCatching {
            val extRoot = Environment.getExternalStorageDirectory().absolutePath.trimEnd('/')
            val normalizedFolder = track.folderPath.trimEnd('/')
            if (!normalizedFolder.startsWith(extRoot)) return@runCatching false
            val relativePath = normalizedFolder.removePrefix(extRoot).trimStart('/')
                .let { if (it.isEmpty()) "" else "$it/" }
            val values = ContentValues().apply {
                put(MediaStore.Files.FileColumns.DISPLAY_NAME, lrcFileName)
                put(MediaStore.Files.FileColumns.MIME_TYPE, "application/lrc")
                put(MediaStore.Files.FileColumns.RELATIVE_PATH, relativePath)
            }
            val insertedUri = context.contentResolver.insert(
                MediaStore.Files.getContentUri("external"),
                values,
            ) ?: return@runCatching false
            context.contentResolver.openOutputStream(insertedUri, "wt")?.use { out ->
                out.write(rawLyrics.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            true
        }.getOrDefault(false)
    }

    private fun readSidecarLrc(context: Context, track: AudioTrack): String? {
        if (track.folderPath.isBlank() || track.fileName.isBlank()) return null
        val baseName = track.fileName.substringBeforeLast('.')
        val candidatePath = "${track.folderPath}/$baseName.lrc"

        val directFile = File(candidatePath)
        if (directFile.exists() && directFile.canRead()) {
            return runCatching { directFile.readText(Charsets.UTF_8) }.getOrNull()
        }

        // Scoped storage fallback via MediaStore.Files
        return runCatching {
            val projection = arrayOf(MediaStore.Files.FileColumns._ID)
            val selection = "${MediaStore.Files.FileColumns.DATA} = ?"
            val args = arrayOf(candidatePath)
            context.contentResolver.query(
                MediaStore.Files.getContentUri("external"),
                projection,
                selection,
                args,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val fileId = cursor.getLong(0)
                    val uri = MediaStore.Files.getContentUri("external", fileId)
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private fun parseLyricsText(rawText: String, sourceLabel: String): LyricsContent? {
        val normalized = rawText.replace("\r\n", "\n").replace('\r', '\n').trim()
        if (normalized.isEmpty()) return null

        var offsetMs = 0L
        val syncedEntries = mutableListOf<LyricLine>()

        for (rawLine in normalized.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            OFFSET_REGEX.find(line)?.let { match ->
                offsetMs = match.groupValues[1].toLongOrNull() ?: 0L
            }

            val matches = LRC_TAG_REGEX.findAll(line).toList()
            if (matches.isNotEmpty()) {
                val contentText = sanitizeLyricText(LRC_TAG_REGEX.replace(line, ""))
                for (m in matches) {
                    val minutes = m.groupValues[1].toLongOrNull() ?: 0L
                    val seconds = m.groupValues[2].toLongOrNull() ?: 0L
                    val fracStr = m.groupValues[3]
                    val millis = when (fracStr.length) {
                        0 -> 0L
                        1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                        2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                        else -> fracStr.take(3).toLongOrNull() ?: 0L
                    }
                    val totalMs = ((minutes * 60L + seconds) * 1000L + millis - offsetMs).coerceAtLeast(0L)
                    if (contentText.isNotEmpty()) {
                        syncedEntries.add(LyricLine(timestampMs = totalMs, text = contentText))
                    }
                }
            }
        }

        if (syncedEntries.isNotEmpty()) {
            val sorted = syncedEntries.sortedBy { it.timestampMs ?: 0L }
            return LyricsContent(lines = sorted, isSynced = true, sourceLabel = sourceLabel)
        }

        val plainLines = normalized.lines()
            .map { sanitizeLyricText(it) }
            .filter { it.isNotEmpty() && !METADATA_TAG_REGEX.matches(it) }
            .map { LyricLine(timestampMs = null, text = it) }

        if (plainLines.isEmpty()) return null
        return LyricsContent(lines = plainLines, isSynced = false, sourceLabel = sourceLabel)
    }

    private fun sanitizeLyricText(raw: String): String =
        raw.replace("\\\"", "\"")
            .replace("\\'", "'")
            .replace("\\\\", "\\")
            .trim()

    private fun readEmbeddedLyrics(context: Context, track: AudioTrack): String? {
        val parsedFromHeader = runCatching {
            context.contentResolver.openInputStream(track.contentUri)?.use { raw ->
                val input = BufferedInputStream(raw, 65536)
                input.mark(16)
                val magic = ByteArray(12)
                val read = input.read(magic)
                input.reset()
                if (read < 4) return@use null

                when {
                    magic[0] == 'f'.code.toByte() && magic[1] == 'L'.code.toByte() &&
                        magic[2] == 'a'.code.toByte() && magic[3] == 'C'.code.toByte() ->
                        extractFlacLyrics(input)

                    magic[0] == 'I'.code.toByte() && magic[1] == 'D'.code.toByte() &&
                        magic[2] == '3'.code.toByte() ->
                        extractId3Lyrics(input)

                    magic[0] == 'O'.code.toByte() && magic[1] == 'g'.code.toByte() &&
                        magic[2] == 'g'.code.toByte() && magic[3] == 'S'.code.toByte() ->
                        extractOggVorbisCommentLyrics(input)

                    read >= 8 && magic[4] == 'f'.code.toByte() && magic[5] == 't'.code.toByte() &&
                        magic[6] == 'y'.code.toByte() && magic[7] == 'p'.code.toByte() ->
                        extractMp4Lyrics(input)

                    else -> null
                }
            }
        }.getOrNull()

        if (!parsedFromHeader.isNullOrBlank()) return parsedFromHeader

        // MediaMetadataRetriever fallback for container metadata exposed by platform extractors
        return readLyricsViaMediaMetadataRetriever(context, track)
    }

    private fun readLyricsViaMediaMetadataRetriever(context: Context, track: AudioTrack): String? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, track.contentUri)
            // Standard Android keys do not define a public METADATA_KEY_LYRICS constant across all APIs,
            // but some OEM/codec extractors expose lyrics at key index 1000 or via key probing.
            val candidateKeys = intArrayOf(1000)
            for (key in candidateKeys) {
                val value = runCatching { retriever.extractMetadata(key) }.getOrNull()
                if (!value.isNullOrBlank()) return value
            }
            null
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun extractFlacLyrics(input: InputStream): String? {
        val magic = ByteArray(4)
        if (input.readFully(magic) < 4) return null

        val header = ByteArray(4)
        var isLast = false
        while (!isLast) {
            if (input.readFully(header) < 4) break
            val b0 = header[0].toInt() and 0xFF
            isLast = (b0 and 0x80) != 0
            val blockType = b0 and 0x7F
            val length = ((header[1].toInt() and 0xFF) shl 16) or
                ((header[2].toInt() and 0xFF) shl 8) or
                (header[3].toInt() and 0xFF)

            if (blockType == 4 && length in 8..2_097_152) {
                val blockData = ByteArray(length)
                if (input.readFully(blockData) == length) {
                    parseVorbisCommentBlock(blockData)?.let { return it }
                }
            } else {
                input.skipFully(length.toLong())
            }
        }
        return null
    }

    private fun parseVorbisCommentBlock(data: ByteArray, startOffset: Int = 0): String? {
        if (data.size - startOffset < 8) return null
        val buf = ByteBuffer.wrap(data, startOffset, data.size - startOffset).order(ByteOrder.LITTLE_ENDIAN)
        val vendorLen = buf.int
        if (vendorLen < 0 || buf.remaining() < vendorLen + 4) return null
        buf.position(buf.position() + vendorLen)

        val commentCount = buf.int
        if (commentCount < 0 || commentCount > 10_000) return null

        var unsyncedFallback: String? = null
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
                val value = entry.substring(eqIdx + 1)
                if (key == "LYRICS" || key == "SYNCEDLYRICS") {
                    if (value.isNotBlank()) return value
                } else if (key == "UNSYNCEDLYRICS" || key == "USLT") {
                    if (value.isNotBlank()) unsyncedFallback = value
                }
            }
        }
        return unsyncedFallback
    }

    private fun extractOggVorbisCommentLyrics(input: InputStream): String? {
        val header = ByteArray(32768)
        val read = input.read(header)
        if (read <= 32) return null
        val vorbisIdx = findSubarray(header, read, "vorbis".toByteArray(StandardCharsets.US_ASCII), 0x03)
        if (vorbisIdx >= 0) {
            return parseVorbisCommentBlock(header, vorbisIdx + 7)
        }
        val opusIdx = findSubarray(header, read, "OpusTags".toByteArray(StandardCharsets.US_ASCII))
        if (opusIdx >= 0) {
            return parseVorbisCommentBlock(header, opusIdx + 8)
        }
        return null
    }

    private fun extractId3Lyrics(input: InputStream): String? {
        val tagHeader = ByteArray(10)
        if (input.readFully(tagHeader) < 10) return null
        val versionMajor = tagHeader[3].toInt() and 0xFF
        val tagSize = ((tagHeader[6].toInt() and 0x7F) shl 21) or
            ((tagHeader[7].toInt() and 0x7F) shl 14) or
            ((tagHeader[8].toInt() and 0x7F) shl 7) or
            (tagHeader[9].toInt() and 0x7F)
        if (tagSize <= 0 || tagSize > 8_388_608) return null

        val tagData = ByteArray(minOf(tagSize, 1_048_576))
        val bytesRead = input.readFully(tagData)
        var pos = 0
        var syltLyrics: String? = null
        var usltLyrics: String? = null
        var txxxLyrics: String? = null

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

            when (frameId) {
                "SYLT" -> {
                    if (syltLyrics == null) {
                        syltLyrics = decodeId3Sylt(tagData, pos, frameSize)
                    }
                }
                "USLT" -> {
                    if (usltLyrics == null) {
                        usltLyrics = decodeId3Uslt(tagData, pos, frameSize)
                    }
                }
                "TXXX" -> {
                    if (txxxLyrics == null) {
                        txxxLyrics = decodeId3TxxxLyrics(tagData, pos, frameSize)
                    }
                }
            }
            pos += frameSize
        }
        return syltLyrics ?: usltLyrics ?: txxxLyrics
    }

    private fun decodeId3Sylt(data: ByteArray, offset: Int, length: Int): String? {
        if (length < 8) return null
        val encodingByte = data[offset].toInt() and 0xFF
        val charset = id3Charset(encodingByte)
        val isTwoByte = encodingByte == 1 || encodingByte == 2
        val timestampFormat = data[offset + 4].toInt() and 0xFF
        // Format 2 = milliseconds
        if (timestampFormat != 2) return null

        val end = offset + length
        // Skip encoding(1) + language(3) + timestampFormat(1) + contentType(1) + null-terminated descriptor
        var cursor = skipNullTerminated(data, offset + 6, end, isTwoByte)
        val lrcBuilder = StringBuilder()

        while (cursor < end) {
            val textStart = cursor
            val nextAfterNull = skipNullTerminated(data, textStart, end, isTwoByte)
            val textEnd = if (isTwoByte) (nextAfterNull - 2).coerceAtLeast(textStart) else (nextAfterNull - 1).coerceAtLeast(textStart)
            if (nextAfterNull + 4 > end) break

            val tsMs = (((data[nextAfterNull].toInt() and 0xFF).toLong() shl 24) or
                ((data[nextAfterNull + 1].toInt() and 0xFF).toLong() shl 16) or
                ((data[nextAfterNull + 2].toInt() and 0xFF).toLong() shl 8) or
                (data[nextAfterNull + 3].toInt() and 0xFF).toLong()).coerceAtLeast(0L)

            val rawSyllable = String(data, textStart, textEnd - textStart, charset)
                .replace("\u0000", "")
                .replace("\r", "")
                .replace("\n", " ")
                .trim()
            if (rawSyllable.isNotEmpty()) {
                val totalSeconds = tsMs / 1000L
                val minutes = totalSeconds / 60L
                val seconds = totalSeconds % 60L
                val centis = (tsMs % 1000L) / 10L
                lrcBuilder.append(
                    String.format(Locale.US, "[%02d:%02d.%02d]%s\n", minutes, seconds, centis, rawSyllable)
                )
            }
            cursor = nextAfterNull + 4
        }
        return lrcBuilder.toString().takeIf { it.isNotBlank() }
    }

    private fun decodeId3Uslt(data: ByteArray, offset: Int, length: Int): String? {
        if (length < 5) return null
        val encodingByte = data[offset].toInt() and 0xFF
        val charset = id3Charset(encodingByte)
        val isTwoByte = encodingByte == 1 || encodingByte == 2
        var cursor = offset + 4 // skip encoding(1) + language(3)
        val end = offset + length

        // Skip content descriptor terminated by null
        cursor = skipNullTerminated(data, cursor, end, isTwoByte)
        if (cursor >= end) return null
        return String(data, cursor, end - cursor, charset).trim('\u0000', ' ', '\n').takeIf { it.isNotBlank() }
    }

    private fun decodeId3TxxxLyrics(data: ByteArray, offset: Int, length: Int): String? {
        if (length < 3) return null
        val encodingByte = data[offset].toInt() and 0xFF
        val charset = id3Charset(encodingByte)
        val isTwoByte = encodingByte == 1 || encodingByte == 2
        val end = offset + length
        val descStart = offset + 1
        val valueStart = skipNullTerminated(data, descStart, end, isTwoByte)
        val descEnd = if (isTwoByte) (valueStart - 2).coerceAtLeast(descStart) else (valueStart - 1).coerceAtLeast(descStart)
        val desc = String(data, descStart, descEnd - descStart, charset).trim().uppercase()
        if (desc == "LYRICS" || desc == "SYNCEDLYRICS" || desc == "UNSYNCEDLYRICS" || desc == "UNSYNCED LYRICS") {
            if (valueStart < end) {
                return String(data, valueStart, end - valueStart, charset).trim('\u0000', ' ', '\n')
                    .takeIf { it.isNotBlank() }
            }
        }
        return null
    }

    private fun extractMp4Lyrics(input: InputStream): String? {
        // Walk top-level MP4 boxes until 'moov' (which may live after 'mdat' at the end of ALAC/M4A files)
        val atomHeader = ByteArray(8)
        while (input.readFully(atomHeader) == 8) {
            val size32 = ((atomHeader[0].toInt() and 0xFF).toLong() shl 24) or
                ((atomHeader[1].toInt() and 0xFF).toLong() shl 16) or
                ((atomHeader[2].toInt() and 0xFF).toLong() shl 8) or
                (atomHeader[3].toInt() and 0xFF).toLong()
            val type = String(atomHeader, 4, 4, StandardCharsets.ISO_8859_1)

            var headerLen = 8L
            val boxSize = if (size32 == 1L) {
                val ext = ByteArray(8)
                if (input.readFully(ext) < 8) return null
                headerLen = 16L
                ByteBuffer.wrap(ext).order(ByteOrder.BIG_ENDIAN).long
            } else {
                size32
            }
            if (boxSize < headerLen) return null
            val payloadSize = boxSize - headerLen

            if (type == "moov" && payloadSize in 8..4_194_304) {
                val moovBytes = ByteArray(payloadSize.toInt())
                val read = input.readFully(moovBytes)
                if (read > 16) {
                    return findMp4LyricsInMoov(moovBytes, read)
                }
                return null
            } else {
                input.skipFully(payloadSize)
            }
        }
        return null
    }

    private fun findMp4LyricsInMoov(bytes: ByteArray, read: Int): String? {
        val marker = byteArrayOf(0xA9.toByte(), 'l'.code.toByte(), 'y'.code.toByte(), 'r'.code.toByte())
        val idx = findSubarray(bytes, read, marker)
        if (idx < 0 || idx + 16 >= read) return null
        val dataMarker = findSubarray(bytes, minOf(read, idx + 64), "data".toByteArray(StandardCharsets.US_ASCII))
        if (dataMarker < 4 || dataMarker < idx) return null
        val atomSize = ((bytes[dataMarker - 4].toInt() and 0xFF) shl 24) or
            ((bytes[dataMarker - 3].toInt() and 0xFF) shl 16) or
            ((bytes[dataMarker - 2].toInt() and 0xFF) shl 8) or
            (bytes[dataMarker - 1].toInt() and 0xFF)
        val textStart = dataMarker + 12
        val textLen = (atomSize - 16).coerceAtLeast(0)
        if (textStart + textLen <= read && textLen > 0) {
            return String(bytes, textStart, textLen, StandardCharsets.UTF_8).takeIf { it.isNotBlank() }
        }
        return null
    }

    private fun id3Charset(encoding: Int): Charset = when (encoding) {
        1 -> StandardCharsets.UTF_16
        2 -> StandardCharsets.UTF_16BE
        3 -> StandardCharsets.UTF_8
        else -> StandardCharsets.ISO_8859_1
    }

    private fun skipNullTerminated(data: ByteArray, start: Int, end: Int, twoByte: Boolean): Int {
        var i = start
        if (twoByte) {
            while (i + 1 < end) {
                if (data[i] == 0.toByte() && data[i + 1] == 0.toByte()) return i + 2
                i += 2
            }
        } else {
            while (i < end) {
                if (data[i] == 0.toByte()) return i + 1
                i++
            }
        }
        return end
    }

    private fun findSubarray(haystack: ByteArray, limit: Int, needle: ByteArray, prefixByte: Byte? = null): Int {
        outer@ for (i in 0..(limit - needle.size)) {
            if (prefixByte != null && (i == 0 || haystack[i - 1] != prefixByte)) continue
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return if (prefixByte != null) i - 1 else i
        }
        return -1
    }

    private fun InputStream.readFully(buffer: ByteArray): Int {
        var offset = 0
        while (offset < buffer.size) {
            val count = read(buffer, offset, buffer.size - offset)
            if (count <= 0) break
            offset += count
        }
        return offset
    }

    private fun InputStream.skipFully(bytes: Long) {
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
}
