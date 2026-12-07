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
) {
    fun toDisplayLabel(): String {
        val sampleRateLabel = if (sampleRateHz > 0) {
            if (sampleRateHz % 1000 == 0) {
                "${sampleRateHz / 1000}kHz"
            } else {
                String.format(Locale.US, "%.1fkHz", sampleRateHz / 1000.0)
            }
        } else {
            null
        }

        return buildString {
            append(codec)
            when {
                bitDepth != null && sampleRateLabel != null -> {
                    append(" • ")
                    append("${bitDepth}-bit / $sampleRateLabel")
                }
                bitrateBps != null && bitrateBps > 0 && sampleRateLabel != null -> {
                    append(" • ")
                    append("${bitrateBps / 1000}kbps / $sampleRateLabel")
                }
                sampleRateLabel != null -> {
                    append(" • ")
                    append(sampleRateLabel)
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
                val bitrate = if (format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                    format.getInteger(MediaFormat.KEY_BIT_RATE)
                } else {
                    null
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
                            // STREAMINFO starts at offset 8; bits-per-sample-minus-1 is 5 bits across bytes 20..21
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
