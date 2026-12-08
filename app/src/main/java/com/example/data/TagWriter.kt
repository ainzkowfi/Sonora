package com.example.data

import android.app.PendingIntent
import android.content.Context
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
import org.jaudiotagger.audio.exceptions.CannotWriteException
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.TagOptionSingleton
import java.io.File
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
)

sealed interface TagWriteResult {
    data class Success(val edited: EditableTrackMetadata) : TagWriteResult
    data class RequiresWritePermission(val pendingIntent: PendingIntent) : TagWriteResult
    data class Error(val message: String) : TagWriteResult
}

object TagWriter {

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
            val readableFile: File?
            var tempToDelete: File? = null
            if (directFile.exists() && directFile.canRead()) {
                readableFile = directFile
            } else {
                val ext = track.fileName.substringAfterLast('.', "tmp").ifBlank { "tmp" }
                val tempFile = File(context.cacheDir, "meta_read_${track.id}.$ext")
                val copied = context.contentResolver.openInputStream(track.contentUri)?.use { input ->
                    tempFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                    true
                } ?: false
                if (copied && tempFile.exists()) {
                    tempToDelete = tempFile
                    readableFile = tempFile
                } else {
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
                tempToDelete?.delete()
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
                        String.format(java.util.Locale.US, "[%02d:%02d.%02d]%s", mins, secs, centis, line.text)
                    } else {
                        line.text
                    }
                }
            }
        }

        val gainDb = MediaStoreScanner.readReplayGainTrackDb(context, track.contentUri)
        if (gainDb != null) {
            replayGainTrack = String.format(java.util.Locale.US, "%+.2f dB", gainDb)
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
    ): TagWriteResult = withContext(Dispatchers.IO) {
        val fullPath = resolveFullPath(track)
        val file = File(fullPath)

        val directAttempt = runCatching {
            if (!file.exists() || !file.canWrite()) {
                throw SecurityException("Direct file write not permitted on scoped storage")
            }
            applyTagsToFile(file, edited)
            scanEditedFile(context, file.absolutePath)
            TagWriteResult.Success(edited)
        }

        directAttempt.getOrElse { error ->
            if (error is SecurityException || error is CannotWriteException || !file.canWrite()) {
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
            }
            TagWriteResult.Error(error.message ?: "Unable to write audio metadata tags.")
        }
    }

    suspend fun writeAfterPermission(
        context: Context,
        track: AudioTrack,
        edited: EditableTrackMetadata,
    ): TagWriteResult = withContext(Dispatchers.IO) {
        val fullPath = resolveFullPath(track)
        val directFile = File(fullPath)

        // 1. Try direct POSIX write first if MediaStore grant unlocked it
        if (directFile.exists() && directFile.canWrite()) {
            val directSuccess = runCatching {
                applyTagsToFile(directFile, edited)
                scanEditedFile(context, directFile.absolutePath)
            }
            if (directSuccess.isSuccess) {
                return@withContext TagWriteResult.Success(edited)
            }
        }

        // 2. Scoped storage fallback: copy -> Jaudiotagger edit -> overwrite ContentResolver stream
        val ext = track.fileName.substringAfterLast('.', "tmp").ifBlank { "tmp" }
        val tempFile = File(context.cacheDir, "tag_edit_${track.id}_${System.currentTimeMillis()}.$ext")
        try {
            val copiedIn = context.contentResolver.openInputStream(track.contentUri)?.use { input ->
                tempFile.outputStream().use { output ->
                    input.copyTo(output)
                }
                true
            } ?: false
            if (!copiedIn || !tempFile.exists()) {
                return@withContext TagWriteResult.Error("Unable to open audio file stream for editing.")
            }

            applyTagsToFile(tempFile, edited)

            val outputOpened = runCatching {
                context.contentResolver.openOutputStream(track.contentUri, "wt")
            }.getOrNull() ?: runCatching {
                context.contentResolver.openOutputStream(track.contentUri, "w")
            }.getOrNull()

            if (outputOpened == null) {
                return@withContext TagWriteResult.Error("Permission denied writing to MediaStore file.")
            }

            outputOpened.use { out ->
                tempFile.inputStream().use { inp ->
                    inp.copyTo(out)
                }
                out.flush()
            }

            if (fullPath.isNotBlank()) {
                scanEditedFile(context, fullPath)
            }
            TagWriteResult.Success(edited)
        } catch (t: Throwable) {
            TagWriteResult.Error(t.message ?: "Failed to commit updated audio tags.")
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private fun applyTagsToFile(file: File, edited: EditableTrackMetadata) {
        val audioFile = AudioFileIO.read(file)
        val tag = audioFile.tagOrCreateAndSetDefault

        setOrClearField(tag, FieldKey.TITLE, edited.title)
        setOrClearField(tag, FieldKey.ARTIST, edited.artist)
        setOrClearField(tag, FieldKey.ALBUM, edited.album)
        setOrClearField(tag, FieldKey.ALBUM_ARTIST, edited.albumArtist)
        setOrClearField(tag, FieldKey.GENRE, edited.genre)
        setOrClearField(tag, FieldKey.LYRICS, edited.embeddedLyrics)

        val normalizedTrack = edited.trackNumber.trim()
        if (normalizedTrack.isEmpty()) {
            runCatching { tag.deleteField(FieldKey.TRACK) }
        } else {
            val numericTrack = normalizedTrack.substringBefore('/').filter { it.isDigit() }
            if (numericTrack.isNotEmpty()) {
                tag.setField(FieldKey.TRACK, numericTrack)
            } else {
                runCatching { tag.setField(FieldKey.TRACK, normalizedTrack) }
            }
        }

        audioFile.commit()
    }

    private fun setOrClearField(tag: org.jaudiotagger.tag.Tag, key: FieldKey, rawValue: String) {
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
