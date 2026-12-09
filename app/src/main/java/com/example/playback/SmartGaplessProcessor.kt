package com.example.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * Pure-Kotlin PCM AudioProcessor chained before [FreeverbAudioProcessor] in Media3's
 * [androidx.media3.exoplayer.audio.DefaultAudioSink].
 *
 * When enabled:
 * 1. **Leading silence skip**: Drops initial digital dead-air frames below `-55 dBFS` at the start
 *    of a track (up to a safety cap of 8 seconds) so playback starts cleanly on the first transient.
 * 2. **Trailing silence skip**: When playback is within the final 5 seconds of a track and RMS
 *    remains continuously below `-55 dBFS` for 350 ms, invokes [onTrailingSilenceDetected] once
 *    so the service can advance gaplessly to the next item.
 */
@UnstableApi
class SmartGaplessProcessor(
    private val enabledProvider: () -> Boolean,
    private val isNearTrackEndProvider: () -> Boolean,
    private val trackEpochProvider: () -> Long,
    private val seekEpochProvider: () -> Long,
    private val onTrailingSilenceDetected: () -> Unit,
) : BaseAudioProcessor() {

    private var sampleRateHz: Int = 44_100
    private var channels: Int = 2
    private var pcmEncoding: Int = C.ENCODING_PCM_16BIT

    private var lastSeenTrackEpoch: Long = -1L
    private var lastSeenSeekEpoch: Long = -1L
    private var inLeadingSilence: Boolean = true
    private var skippedLeadingMs: Float = 0f
    private var trailingSilenceMs: Float = 0f
    private var hasTriggeredTrailingSkip: Boolean = false

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.sampleRate <= 0 || inputAudioFormat.channelCount !in 1..2) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }

        sampleRateHz = inputAudioFormat.sampleRate
        channels = inputAudioFormat.channelCount
        pcmEncoding = inputAudioFormat.encoding
        syncEpochsIfNeeded()
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        syncEpochsIfNeeded()

        if (!enabledProvider()) {
            trailingSilenceMs = 0f
            val outBuffer = replaceOutputBuffer(remaining)
            outBuffer.put(inputBuffer)
            outBuffer.flip()
            return
        }

        val bytesPerSample = if (pcmEncoding == C.ENCODING_PCM_16BIT) 2 else 4
        val frameBytes = channels * bytesPerSample
        val totalFrames = remaining / frameBytes
        if (totalFrames <= 0) {
            val outBuffer = replaceOutputBuffer(remaining)
            outBuffer.put(inputBuffer)
            outBuffer.flip()
            return
        }

        inputBuffer.order(ByteOrder.nativeOrder())

        // 1. Skip leading silence below -55 dBFS at track start (with 8s safety cap)
        if (inLeadingSilence) {
            while (inputBuffer.remaining() >= frameBytes) {
                val availableFrames = inputBuffer.remaining() / frameBytes
                val windowFrames = availableFrames.coerceAtMost(LEADING_WINDOW_FRAMES)
                val startPos = inputBuffer.position()
                val rms = computeWindowRms(inputBuffer, startPos, windowFrames)

                if (rms < SILENCE_RMS_THRESHOLD && skippedLeadingMs < MAX_LEADING_SKIP_MS) {
                    inputBuffer.position(startPos + windowFrames * frameBytes)
                    skippedLeadingMs += (windowFrames * 1000f) / sampleRateHz.toFloat()
                } else {
                    inLeadingSilence = false
                    break
                }
            }
        }

        val bytesToEmit = inputBuffer.remaining()
        if (bytesToEmit <= 0) {
            return
        }

        // 2. Emit remaining audio and inspect trailing silence near end of track
        val shouldMonitorTrailing = isNearTrackEndProvider() && !hasTriggeredTrailingSkip
        if (shouldMonitorTrailing) {
            val emitFrames = bytesToEmit / frameBytes
            if (emitFrames > 0) {
                val rms = computeWindowRms(inputBuffer, inputBuffer.position(), emitFrames)
                val chunkDurationMs = (emitFrames * 1000f) / sampleRateHz.toFloat()
                if (rms < SILENCE_RMS_THRESHOLD) {
                    trailingSilenceMs += chunkDurationMs
                    if (trailingSilenceMs >= TRAILING_SILENCE_TRIGGER_MS) {
                        hasTriggeredTrailingSkip = true
                        onTrailingSilenceDetected()
                    }
                } else {
                    trailingSilenceMs = 0f
                }
            }
        } else {
            trailingSilenceMs = 0f
        }

        val outBuffer = replaceOutputBuffer(bytesToEmit)
        outBuffer.put(inputBuffer)
        outBuffer.flip()
    }

    override fun onFlush() {
        trailingSilenceMs = 0f
        hasTriggeredTrailingSkip = false
        syncEpochsIfNeeded()
    }

    override fun onReset() {
        lastSeenTrackEpoch = -1L
        lastSeenSeekEpoch = -1L
        inLeadingSilence = true
        skippedLeadingMs = 0f
        trailingSilenceMs = 0f
        hasTriggeredTrailingSkip = false
    }

    private fun syncEpochsIfNeeded() {
        val currentTrackEpoch = trackEpochProvider()
        if (currentTrackEpoch != lastSeenTrackEpoch) {
            lastSeenTrackEpoch = currentTrackEpoch
            lastSeenSeekEpoch = seekEpochProvider()
            inLeadingSilence = true
            skippedLeadingMs = 0f
            trailingSilenceMs = 0f
            hasTriggeredTrailingSkip = false
            return
        }

        val currentSeekEpoch = seekEpochProvider()
        if (currentSeekEpoch != lastSeenSeekEpoch) {
            lastSeenSeekEpoch = currentSeekEpoch
            inLeadingSilence = false
            skippedLeadingMs = 0f
            trailingSilenceMs = 0f
            hasTriggeredTrailingSkip = false
        }
    }

    private fun computeWindowRms(
        buffer: ByteBuffer,
        startPos: Int,
        frameCount: Int,
    ): Float {
        val sampleCount = frameCount * channels
        if (sampleCount <= 0) return 0f

        var sumSquares = 0.0
        if (pcmEncoding == C.ENCODING_PCM_16BIT) {
            var offset = startPos
            for (i in 0 until sampleCount) {
                val sample = buffer.getShort(offset).toDouble() * INV_INT16_SCALE
                sumSquares += sample * sample
                offset += 2
            }
        } else {
            var offset = startPos
            for (i in 0 until sampleCount) {
                val sample = buffer.getFloat(offset).toDouble()
                sumSquares += sample * sample
                offset += 4
            }
        }
        return sqrt(sumSquares / sampleCount.toDouble()).toFloat()
    }

    companion object {
        // -55 dBFS = 10^(-55 / 20)
        private const val SILENCE_RMS_THRESHOLD = 0.0017782794f
        private const val LEADING_WINDOW_FRAMES = 96
        private const val MAX_LEADING_SKIP_MS = 8_000f
        private const val TRAILING_SILENCE_TRIGGER_MS = 350f
        private const val INV_INT16_SCALE = 1.0 / 32768.0
    }
}
