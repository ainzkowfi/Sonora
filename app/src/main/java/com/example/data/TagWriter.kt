package com.example.data

import android.app.PendingIntent
import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.os.Build
import android.provider.MediaStore
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.audio.exceptions.CannotReadException
import org.jaudiotagger.audio.exceptions.CannotWriteException
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.TagOptionSingleton
import org.jaudiotagger.tag.images.StandardArtwork
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.logging.Level
import java.util.logging.Logger
import kotlin.coroutines.resume

@Immutable
data class FullTrackMetadata(
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val genre: String,
    val year: String,
    val trackNumber: String,
    val embeddedLyrics: String,
    val replayGainTrack: String?,
    val fullPath: String,
)

@Immutable
data class EditableTrackMetadata(
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val trackNumber: String,
    val genre: String,
    val embeddedLyrics: String,
    val year: String = "",
    val newArtworkBytes: ByteArray? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EditableTrackMetadata) return false
        if (title != other.title) return false
        if (artist != other.artist) return false
        if (album != other.album) return false
        if (albumArtist != other.albumArtist) return false
        if (trackNumber != other.trackNumber) return false
        if (genre != other.genre) return false
        if (embeddedLyrics != other.embeddedLyrics) return false
        if (year != other.year) return false
        if (newArtworkBytes != null) {
            if (other.newArtworkBytes == null) return false
            if (!newArtworkBytes.contentEquals(other.newArtworkBytes)) return false
        } else if (other.newArtworkBytes != null) {
            return false
        }
        return true
    }

    override fun hashCode(): Int {
        var result = title.hashCode()
        result = 31 * result + artist.hashCode()
        result = 31 * result + album.hashCode()
        result = 31 * result + albumArtist.hashCode()
        result = 31 * result + trackNumber.hashCode()
        result = 31 * result + genre.hashCode()
        result = 31 * result + embeddedLyrics.hashCode()
        result = 31 * result + year.hashCode()
        result = 31 * result + (newArtworkBytes?.contentHashCode() ?: 0)
        return result
    }
}

sealed interface TagWriteResult {
    data class Success(val edited: EditableTrackMetadata) : TagWriteResult
    data class RequiresWritePermission(val pendingIntent: PendingIntent) : TagWriteResult
    data class Error(val message: String) : TagWriteResult
}

object TagWriter {

    private const val PICTURE_TYPE_FRONT_COVER = 3

    init {
        runCatching {
            Logger.getLogger("org.jaudiotagger").level = Level.OFF
            TagOptionSingleton.getInstance().isAndroid = true
        }
    }

    fun resolveFullPath(track: AudioTrack): String {
        return if (track.folderPath.isBlank()) {
            track.fileName
        } else {
            "${track.folderPath}/${track.fileName}"
        }
    }

    suspend fun readTrackMetadata(
        context: Context,
        track: AudioTrack,
    ): FullTrackMetadata = withContext(Dispatchers.IO) {
        val fullPath = resolveFullPath(track)
        val directFile = File(fullPath)

        var title = track.title
        var artist = track.artist
        var album = track.album
        var albumArtist = ""
        var genre = ""
        var year = ""
        var trackNumber = ""
        var embeddedLyrics = ""
        var replayGainTrack: String? = null

        val readViaJaudio = runCatching {
            val fallbackExt = track.fileName.substringAfterLast('.', "mp3").lowercase(Locale.US)
            val detectedExt = detectTrueContainerExtension(context, track, directFile, fallbackExt)
            val fileExtMatches = directFile.exists() &&
                directFile.canRead() &&
                directFile.extension.lowercase(Locale.US) == detectedExt

            val readableFile: File?
            var tempToDelete: File? = null
            if (fileExtMatches) {
                readableFile = directFile
            } else {
                val tempFile = File(context.cacheDir, "tag_read_${track.id}_${System.currentTimeMillis()}.$detectedExt")
                val copied = copySourceToFile(context, track, directFile, tempFile)
                if (copied && tempFile.exists()) {
                    tempToDelete = tempFile
                    readableFile = tempFile
                } else {
                    runCatching { tempFile.delete() }
                    readableFile = null
                }
            }

            try {
                if (readableFile != null) {
                    val audioFile = AudioFileIO.read(readableFile)
                    val tag = audioFile.tag
                    if (tag != null) {
                        tag.getFirst(FieldKey.TITLE).trim().takeIf { it.isNotEmpty() }?.let { title = it }
                        tag.getFirst(FieldKey.ARTIST).trim().takeIf { it.isNotEmpty() }?.let { artist = it }
                        tag.getFirst(FieldKey.ALBUM).trim().takeIf { it.isNotEmpty() }?.let { album = it }
                        albumArtist = runCatching { tag.getFirst(FieldKey.ALBUM_ARTIST).trim() }.getOrDefault("")
                        genre = runCatching { tag.getFirst(FieldKey.GENRE).trim() }.getOrDefault("")
                        year = runCatching { tag.getFirst(FieldKey.YEAR).trim() }.getOrDefault("")
                        trackNumber = runCatching { tag.getFirst(FieldKey.TRACK).trim() }.getOrDefault("")
                        embeddedLyrics = runCatching { tag.getFirst(FieldKey.LYRICS).trim() }.getOrDefault("")
                    }
                }
            } finally {
                runCatching { tempToDelete?.delete() }
            }
        }.isSuccess

        // MediaMetadataRetriever fallback for any missing metadata fields
        if (!readViaJaudio || albumArtist.isBlank() || genre.isBlank() || year.isBlank() || trackNumber.isBlank()) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, track.contentUri)
                if (albumArtist.isBlank()) {
                    albumArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST).orEmpty().trim()
                }
                if (genre.isBlank()) {
                    genre = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE).orEmpty().trim()
                }
                if (year.isBlank()) {
                    year = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR).orEmpty().trim()
                }
                if (trackNumber.isBlank()) {
                    trackNumber = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER).orEmpty().trim()
                }
            } catch (_: Throwable) {
                // Keep defaults
            } finally {
                runCatching { retriever.release() }
            }
        }

        if (embeddedLyrics.isBlank()) {
            val loadedLyrics = LyricsLoader.loadLyrics(context, track)
            if (loadedLyrics != null && loadedLyrics.sourceLabel == "Embedded") {
                embeddedLyrics = loadedLyrics.lines.joinToString("\n") { line ->
                    val ts = line.timestampMs
                    if (ts != null && loadedLyrics.isSynced) {
                        val totalSec = ts / 1000L
                        val mins = totalSec / 60L
                        val secs = totalSec % 60L
                        val centis = (ts % 1000L) / 10L
                        String.format(Locale.US, "[%02d:%02d.%02d]%s", mins, secs, centis, line.text)
                    } else {
                        line.text
                    }
                }
            }
        }

        val gainDb = MediaStoreScanner.readReplayGainTrackDb(context, track.contentUri)
        if (gainDb != null) {
            replayGainTrack = String.format(Locale.US, "%+.2f dB", gainDb)
        }

        FullTrackMetadata(
            title = title,
            artist = artist,
            album = album,
            albumArtist = albumArtist,
            genre = genre,
            year = year,
            trackNumber = trackNumber,
            embeddedLyrics = embeddedLyrics,
            replayGainTrack = replayGainTrack,
            fullPath = fullPath,
        )
    }

    suspend fun writeTrackMetadata(
        context: Context,
        track: AudioTrack,
        edited: EditableTrackMetadata,
        newArtworkBytes: ByteArray? = edited.newArtworkBytes,
    ): TagWriteResult = withContext(Dispatchers.IO) {
        val resolvedPayload = if (newArtworkBytes !== edited.newArtworkBytes) {
            edited.copy(newArtworkBytes = newArtworkBytes)
        } else {
            edited
        }
        val fullPath = resolveFullPath(track)
        val directFile = File(fullPath)
        val fallbackExt = track.fileName.substringAfterLast('.', "mp3").lowercase(Locale.US)
        val detectedExt = detectTrueContainerExtension(context, track, directFile, fallbackExt)
        val tempFile = File(context.cacheDir, "tag_temp_${track.id}_${System.currentTimeMillis()}.$detectedExt")

        try {
            if (!copySourceToFile(context, track, directFile, tempFile) || !tempFile.exists()) {
                return@withContext TagWriteResult.Error("Unable to read audio file for tag editing.")
            }

            val tagResult = applyTagsToFileResult(tempFile, detectedExt, resolvedPayload, newArtworkBytes)
            tagResult.onFailure { err ->
                return@withContext TagWriteResult.Error(
                    err.message ?: "This audio container does not support embedded tag writing."
                )
            }

            if (directFile.exists() && directFile.canWrite()) {
                val directWrite = runCatching {
                    writeTempBackToDirectFile(tempFile, directFile)
                    scanEditedFile(context, directFile.absolutePath)
                }
                if (directWrite.isSuccess) {
                    return@withContext TagWriteResult.Success(resolvedPayload)
                }
            }

            val streamWrite = runCatching {
                writeTempBackToContentUri(context, tempFile, track)
                if (fullPath.isNotBlank()) {
                    scanEditedFile(context, fullPath)
                }
            }
            if (streamWrite.isSuccess) {
                return@withContext TagWriteResult.Success(resolvedPayload)
            }

            val writeError = streamWrite.exceptionOrNull()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val pendingIntent = runCatching {
                    MediaStore.createWriteRequest(
                        context.contentResolver,
                        listOf(track.contentUri),
                    )
                }.getOrNull()
                if (pendingIntent != null) {
                    return@withContext TagWriteResult.RequiresWritePermission(pendingIntent)
                }
            }

            TagWriteResult.Error(
                writeError?.message ?: "Write permission denied for this audio file."
            )
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    suspend fun writeAfterPermission(
        context: Context,
        track: AudioTrack,
        edited: EditableTrackMetadata,
        newArtworkBytes: ByteArray? = edited.newArtworkBytes,
    ): TagWriteResult = withContext(Dispatchers.IO) {
        val resolvedPayload = if (newArtworkBytes !== edited.newArtworkBytes) {
            edited.copy(newArtworkBytes = newArtworkBytes)
        } else {
            edited
        }
        val fullPath = resolveFullPath(track)
        val directFile = File(fullPath)
        val fallbackExt = track.fileName.substringAfterLast('.', "mp3").lowercase(Locale.US)
        val detectedExt = detectTrueContainerExtension(context, track, directFile, fallbackExt)
        val tempFile = File(context.cacheDir, "tag_temp_${track.id}_${System.currentTimeMillis()}.$detectedExt")

        try {
            if (!copySourceToFile(context, track, directFile, tempFile) || !tempFile.exists()) {
                return@withContext TagWriteResult.Error("Unable to open audio file stream for editing.")
            }

            val tagResult = applyTagsToFileResult(tempFile, detectedExt, resolvedPayload, newArtworkBytes)
            tagResult.onFailure { err ->
                return@withContext TagWriteResult.Error(
                    err.message ?: "This audio container does not support embedded tag writing."
                )
            }

            if (directFile.exists() && directFile.canWrite()) {
                val directSuccess = runCatching {
                    writeTempBackToDirectFile(tempFile, directFile)
                    scanEditedFile(context, directFile.absolutePath)
                }
                if (directSuccess.isSuccess) {
                    return@withContext TagWriteResult.Success(resolvedPayload)
                }
            }

            val streamResult = runCatching {
                writeTempBackToContentUri(context, tempFile, track)
                if (fullPath.isNotBlank()) {
                    scanEditedFile(context, fullPath)
                }
            }
            streamResult.fold(
                onSuccess = { TagWriteResult.Success(resolvedPayload) },
                onFailure = { t ->
                    TagWriteResult.Error(t.message ?: "Failed to commit updated audio tags.")
                }
            )
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private fun detectTrueContainerExtension(
        context: Context,
        track: AudioTrack,
        directFile: File,
        fallbackExtension: String,
    ): String {
        val header = ByteArray(12)
        val bytesRead = runCatching {
            if (directFile.exists() && directFile.canRead()) {
                directFile.inputStream().use { readHeaderBytes(it, header) }
            } else {
                context.contentResolver.openInputStream(track.contentUri)?.use {
                    readHeaderBytes(it, header)
                } ?: 0
            }
        }.getOrDefault(0)

        return detectExtensionFromMagicBytes(header, bytesRead, fallbackExtension)
    }

    private fun readHeaderBytes(input: InputStream, buffer: ByteArray): Int {
        var offset = 0
        while (offset < buffer.size) {
            val count = input.read(buffer, offset, buffer.size - offset)
            if (count <= 0) break
            offset += count
        }
        return offset
    }

    private fun detectExtensionFromMagicBytes(
        bytes: ByteArray,
        readCount: Int,
        fallbackExtension: String,
    ): String {
        if (readCount >= 4 &&
            bytes[0] == 'f'.code.toByte() &&
            bytes[1] == 'L'.code.toByte() &&
            bytes[2] == 'a'.code.toByte() &&
            bytes[3] == 'C'.code.toByte()
        ) {
            return "flac"
        }

        if (readCount >= 8 &&
            bytes[4] == 'f'.code.toByte() &&
            bytes[5] == 't'.code.toByte() &&
            bytes[6] == 'y'.code.toByte() &&
            bytes[7] == 'p'.code.toByte()
        ) {
            return "m4a"
        }

        if ((readCount >= 3 &&
                bytes[0] == 'I'.code.toByte() &&
                bytes[1] == 'D'.code.toByte() &&
                bytes[2] == '3'.code.toByte()) ||
            (readCount >= 2 &&
                bytes[0] == 0xFF.toByte() &&
                (bytes[1].toInt() and 0xE0) == 0xE0)
        ) {
            return "mp3"
        }

        if (readCount >= 4 &&
            bytes[0] == 'O'.code.toByte() &&
            bytes[1] == 'g'.code.toByte() &&
            bytes[2] == 'g'.code.toByte() &&
            bytes[3] == 'S'.code.toByte()
        ) {
            return "ogg"
        }

        if (readCount >= 12 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'A'.code.toByte() &&
            bytes[10] == 'V'.code.toByte() &&
            bytes[11] == 'E'.code.toByte()
        ) {
            return "wav"
        }

        if (readCount >= 4 &&
            bytes[0] == 'F'.code.toByte() &&
            bytes[1] == 'O'.code.toByte() &&
            bytes[2] == 'R'.code.toByte() &&
            bytes[3] == 'M'.code.toByte()
        ) {
            return "aiff"
        }

        if (readCount >= 8 &&
            bytes[0] == 0x30.toByte() &&
            bytes[1] == 0x26.toByte() &&
            bytes[2] == 0xB2.toByte() &&
            bytes[3] == 0x75.toByte() &&
            bytes[4] == 0x8E.toByte() &&
            bytes[5] == 0x66.toByte() &&
            bytes[6] == 0xCF.toByte() &&
            bytes[7] == 0x11.toByte()
        ) {
            return "wma"
        }

        return fallbackExtension.lowercase(Locale.US).ifBlank { "mp3" }
    }

    private fun copySourceToFile(
        context: Context,
        track: AudioTrack,
        directFile: File,
        destFile: File,
    ): Boolean {
        if (directFile.exists() && directFile.canRead()) {
            val copiedDirect = runCatching {
                directFile.inputStream().use { input ->
                    destFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                true
            }.getOrDefault(false)
            if (copiedDirect) return true
        }

        return runCatching {
            context.contentResolver.openInputStream(track.contentUri)?.use { input ->
                destFile.outputStream().use { output ->
                    input.copyTo(output)
                }
                true
            } ?: false
        }.getOrDefault(false)
    }

    private fun writeTempBackToDirectFile(tempFile: File, directFile: File) {
        tempFile.inputStream().use { input ->
            directFile.outputStream().use { output ->
                input.copyTo(output)
                output.flush()
            }
        }
    }

    private fun writeTempBackToContentUri(
        context: Context,
        tempFile: File,
        track: AudioTrack,
    ) {
        val outputOpened = runCatching {
            context.contentResolver.openOutputStream(track.contentUri, "wt")
        }.getOrNull() ?: context.contentResolver.openOutputStream(track.contentUri, "w")
            ?: throw SecurityException("Permission denied writing to MediaStore file.")

        outputOpened.use { out ->
            tempFile.inputStream().use { inp ->
                inp.copyTo(out)
            }
            out.flush()
        }
    }

    private fun applyTagsToFileResult(
        file: File,
        detectedExt: String,
        edited: EditableTrackMetadata,
        newArtworkBytes: ByteArray?,
    ): Result<Unit> {
        return try {
            val audioFile = AudioFileIO.read(file)
            val tag = audioFile.tagOrCreateAndSetDefault

            setOrClearField(tag, FieldKey.TITLE, edited.title)
            setOrClearField(tag, FieldKey.ARTIST, edited.artist)
            setOrClearField(tag, FieldKey.ALBUM, edited.album)
            runCatching { setOrClearField(tag, FieldKey.ALBUM_ARTIST, edited.albumArtist) }
            runCatching { setOrClearField(tag, FieldKey.GENRE, edited.genre) }
            runCatching { setOrClearField(tag, FieldKey.YEAR, edited.year) }
            runCatching { setOrClearField(tag, FieldKey.LYRICS, edited.embeddedLyrics) }

            val normalizedTrack = edited.trackNumber.trim()
            if (normalizedTrack.isEmpty()) {
                runCatching { tag.deleteField(FieldKey.TRACK) }
            } else {
                val numericTrack = normalizedTrack.substringBefore('/').filter { it.isDigit() }
                if (numericTrack.isNotEmpty()) {
                    runCatching { tag.setField(FieldKey.TRACK, numericTrack) }
                } else {
                    runCatching { tag.setField(FieldKey.TRACK, normalizedTrack) }
                }
            }

            if (newArtworkBytes != null && newArtworkBytes.isNotEmpty()) {
                embedCoverArtwork(tag, newArtworkBytes)
            }

            audioFile.commit()
            Result.success(Unit)
        } catch (e: CannotReadException) {
            Result.failure(
                IllegalStateException(
                    "This ${detectedExt.uppercase(Locale.US)} container could not be parsed for tag editing."
                )
            )
        } catch (e: CannotWriteException) {
            Result.failure(
                IllegalStateException(
                    "This ${detectedExt.uppercase(Locale.US)} container does not support writing embedded tags."
                )
            )
        } catch (t: Throwable) {
            Result.failure(
                IllegalStateException(
                    t.message?.takeIf { it.isNotBlank() }
                        ?: "This ${detectedExt.uppercase(Locale.US)} file does not support embedded tag editing."
                )
            )
        }
    }

    private fun embedCoverArtwork(tag: Tag, artworkBytes: ByteArray) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(artworkBytes, 0, artworkBytes.size, bounds)

        val artwork = StandardArtwork().apply {
            binaryData = artworkBytes
            mimeType = detectArtworkMimeType(artworkBytes)
            pictureType = PICTURE_TYPE_FRONT_COVER
            description = ""
            if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                width = bounds.outWidth
                height = bounds.outHeight
            }
        }

        runCatching { tag.deleteArtworkField() }
        tag.setField(artwork)
    }

    private fun detectArtworkMimeType(bytes: ByteArray): String {
        if (bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte()
        ) {
            return "image/png"
        }
        if (bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() &&
            bytes[11] == 'P'.code.toByte()
        ) {
            return "image/webp"
        }
        return "image/jpeg"
    }

    private fun setOrClearField(tag: Tag, key: FieldKey, rawValue: String) {
        val trimmed = rawValue.trim()
        if (trimmed.isEmpty()) {
            runCatching { tag.deleteField(key) }
        } else {
            tag.setField(key, trimmed)
        }
    }

    suspend fun scanEditedFile(context: Context, filePath: String) {
        if (filePath.isBlank()) return
        withTimeoutOrNull(2_000L) {
            suspendCancellableCoroutine { cont ->
                MediaScannerConnection.scanFile(
                    context.applicationContext,
                    arrayOf(filePath),
                    null,
                ) { _, _ ->
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        }
    }
}
