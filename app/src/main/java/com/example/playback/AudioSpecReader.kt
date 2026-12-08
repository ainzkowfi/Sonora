package com.example.playback

import android.content.Context
import android.media.AudioFormat
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

data class AudioSpec(
    val codec: String,
    val bitDepth: Int?,
    val sampleRateHz: Int,
    val channelCount: Int?,
    val bitrateBps: Int?,
    val fileSizeBytes: Long? = null,
) {
    fun formattedSampleRate(): String? {
        if (sampleRateHz <= 0) return null
        return if (sampleRateHz % 1000 == 0) {
            "${sampleRateHz / 1000}kHz"
        } else {
            String.format(Locale.US, "%.1fkHz", sampleRateHz / 1000.0)
        }
    }

    fun formattedChannels(): String {
        return when (channelCount) {
            1 -> "Mono (1 ch)"
            2 -> "Stereo (2 ch)"
            null -> "Unknown"
            else -> "$channelCount Channels"
        }
    }

    fun formattedBitrate(): String? {
        val bps = bitrateBps ?: return null
        if (bps <= 0) return null
        return "${bps / 1000} kbps"
    }

    fun formattedFileSize(): String? {
        val bytes = fileSizeBytes ?: return null
        if (bytes <= 0L) return null
        return when {
            bytes >= 1_073_741_824L -> String.format(Locale.US, "%.2f GB", bytes / 1_073_741_824.0)
            bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
            bytes >= 1_024L -> "${bytes / 1_024L} KB"
            else -> "$bytes B"
        }
    }

    fun toDisplayLabel(): String {
        val sampleRateLabel = formattedSampleRate()
        val bitrateLabel = formattedBitrate()

        return buildString {
            append(codec)
            when {
                bitDepth != null && sampleRateLabel != null -> {
                    append(" • ")
                    append("${bitDepth}-bit / $sampleRateLabel")
                    if (bitrateLabel != null) {
                        append(" • ")
                        append(bitrateLabel)
                    }
                }
                bitrateLabel != null && sampleRateLabel != null -> {
                    append(" • ")
                    append("$sampleRateLabel • $bitrateLabel")
                }
                sampleRateLabel != null -> {
                    append(" • ")
                    append(sampleRateLabel)
                }
                bitrateLabel != null -> {
                    append(" • ")
                    append(bitrateLabel)
                }
            }
        }
    }
}

object AudioSpecReader {

    private val specCache = LruCache<String, AudioSpec>(16)

    suspend fun readActiveTrackSpec(
        context: Context,
        uri: Uri,
        fileNameOrPath: String? = null,
    ): AudioSpec? {
        val cacheKey = uri.toString()
        specCache.get(cacheKey)?.let { return it }

        return withContext(Dispatchers.IO) {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(context, uri, null)
                var audioFormat: MediaFormat? = null
                for (i in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(i)
                    val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("audio/")) {
                        audioFormat = format
                        break
                    }
                }
                val format = audioFormat ?: return@withContext null
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                } else {
                    0
                }
                val channelCount = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else {
                    null
                }
                val fileLengthBytes = runCatching {
                    context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
                }.getOrNull()?.takeIf { it > 0L }

                var bitrate = if (format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                    format.getInteger(MediaFormat.KEY_BIT_RATE).takeIf { it > 0 }
                } else {
                    null
                }

                if (bitrate == null && fileLengthBytes != null && format.containsKey(MediaFormat.KEY_DURATION)) {
                    val durationUs = format.getLong(MediaFormat.KEY_DURATION)
                    if (durationUs > 0L) {
                        bitrate = ((fileLengthBytes * 8.0) / (durationUs / 1_000_000.0)).toInt()
                            .takeIf { it > 0 }
                    }
                }

                var bitDepth = extractBitDepthFromFormat(format)
                val codec = resolveCodecLabel(mime, fileNameOrPath)

                if (bitDepth == null && (codec == "FLAC" || codec == "WAV" || codec == "AIFF")) {
                    bitDepth = readHeaderBitDepth(context, uri, codec)
                }

                AudioSpec(
                    codec = codec,
                    bitDepth = bitDepth,
                    sampleRateHz = sampleRate,
                    channelCount = channelCount,
                    bitrateBps = bitrate,
                    fileSizeBytes = fileLengthBytes,
                ).also { spec ->
                    specCache.put(cacheKey, spec)
                }
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { extractor.release() }
            }
        }
    }

    private fun extractBitDepthFromFormat(format: MediaFormat): Int? {
        if (format.containsKey("bits-per-sample")) {
            val bits = runCatching { format.getInteger("bits-per-sample") }.getOrNull()
            if (bits != null && bits > 0) return bits
        }
        if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
            return when (format.getInteger(MediaFormat.KEY_PCM_ENCODING)) {
                AudioFormat.ENCODING_PCM_8BIT -> 8
                AudioFormat.ENCODING_PCM_16BIT -> 16
                AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
                AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 32
                else -> null
            }
        }
        return null
    }

    private fun readHeaderBitDepth(context: Context, uri: Uri, codec: String): Int? {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val header = ByteArray(64)
                val read = input.read(header)
                if (read < 26) return@use null

                when (codec) {
                    "FLAC" -> {
                        if (header[0] == 'f'.code.toByte() &&
                            header[1] == 'L'.code.toByte() &&
                            header[2] == 'a'.code.toByte() &&
                            header[3] == 'C'.code.toByte()
                        ) {
                            val b20 = header[20].toInt() and 0xFF
                            val b21 = header[21].toInt() and 0xFF
                            val bpsMinus1 = ((b20 and 0x01) shl 4) or ((b21 ushr 4) and 0x0F)
                            bpsMinus1 + 1
                        } else {
                            null
                        }
                    }
                    "WAV" -> {
                        if (read >= 36 &&
                            header[0] == 'R'.code.toByte() &&
                            header[1] == 'I'.code.toByte() &&
                            header[2] == 'F'.code.toByte() &&
                            header[3] == 'F'.code.toByte()
                        ) {
                            val lo = header[34].toInt() and 0xFF
                            val hi = header[35].toInt() and 0xFF
                            val bps = lo or (hi shl 8)
                            if (bps in listOf(8, 16, 24, 32)) bps else null
                        } else {
                            null
                        }
                    }
                    else -> null
                }
            }
        }.getOrNull()
    }

    private fun resolveCodecLabel(mime: String, fileNameOrPath: String?): String {
        val ext = fileNameOrPath?.substringAfterLast('.', "")?.uppercase(Locale.US).orEmpty()
        return when {
            mime.contains("flac") || ext == "FLAC" -> "FLAC"
            mime.contains("alac") || ext == "ALAC" -> "ALAC"
            mime.contains("x-ape") || mime.contains("ape") || ext == "APE" -> "APE"
            mime.contains("wavpack") || ext == "WV" -> "WV"
            mime.contains("aiff") || ext == "AIFF" || ext == "AIF" -> "AIFF"
            mime.contains("wav") || (mime == "audio/raw" && ext == "WAV") -> "WAV"
            mime.contains("opus") || ext == "OPUS" -> "OPUS"
            mime.contains("vorbis") || ext == "OGG" -> "OGG"
            mime.contains("mp4a") || mime.contains("aac") || ext == "M4A" || ext == "AAC" -> {
                if (ext == "M4A") "ALAC / AAC" else "AAC"
            }
            mime.contains("mpeg") || ext == "MP3" -> "MP3"
            mime == "audio/raw" -> if (ext.isNotEmpty()) ext else "PCM"
            ext.isNotEmpty() -> ext
            else -> mime.substringAfter('/').uppercase(Locale.US).ifEmpty { "AUDIO" }
        }
    }
}
