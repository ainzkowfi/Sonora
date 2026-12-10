package com.example.playback

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Zero-latency post-mix speaker Visualizer bridge using [android.media.audiofx.Visualizer].
 * Attaches ONLY while the cover-art visualizer is actively displayed and playing, and falls back
 * transparently to [VisualizerAudioTap]'s PCM spectrum if RECORD_AUDIO is denied or unsupported.
 */
object PostMixVisualizerEngine {

    private val lock = Any()
    private var visualizer: Visualizer? = null
    private var boundSessionId: Int = 0
    private var isActiveRequested: Boolean = false

    private var latestRmsLoudness: Float = 0f
    private var latestWaveBassEnergy: Float = 0f
    private var globalPeakEnvelope: Float = MIN_PEAK_FLOOR
    private var lastCaptureElapsedMs: Long = 0L

    private val rawBands = FloatArray(VisualizerAudioTap.BAND_COUNT)
    private val smoothedBands = FloatArray(VisualizerAudioTap.BAND_COUNT)
    private val bandFreqRangesHz = Array(VisualizerAudioTap.BAND_COUNT) { b ->
        val fMin = 32.0
        val fMax = 14_500.0
        val ratio = fMax / fMin
        val start = fMin * ratio.pow(b.toDouble() / VisualizerAudioTap.BAND_COUNT)
        val end = fMin * ratio.pow((b + 1).toDouble() / VisualizerAudioTap.BAND_COUNT)
        start to end
    }

    fun updateBinding(
        context: Context,
        audioSessionId: Int,
        active: Boolean,
    ) {
        val hasPermission = ContextCompat.checkSelfPermission(
            context.applicationContext,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED

        synchronized(lock) {
            isActiveRequested = active && hasPermission && audioSessionId > 0
            if (!isActiveRequested) {
                releaseLocked()
                return
            }
            if (visualizer != null && boundSessionId == audioSessionId) {
                runCatching {
                    if (visualizer?.enabled != true) {
                        visualizer?.enabled = true
                    }
                    VisualizerAudioTap.setPostMixCaptureActive(visualizer?.enabled == true)
                }.onFailure {
                    releaseLocked()
                }
                return
            }
            attachLocked(audioSessionId)
        }
    }

    fun release() {
        synchronized(lock) {
            isActiveRequested = false
            releaseLocked()
        }
    }

    private fun attachLocked(sessionId: Int) {
        releaseLocked()
        val created = runCatching {
            val range = Visualizer.getCaptureSizeRange()
            val minSize = range.getOrElse(0) { 128 }
            val maxSize = range.getOrElse(1) { 1024 }
            val desiredSize = 256.coerceIn(minSize, maxSize)
            val maxRate = Visualizer.getMaxCaptureRate().coerceAtLeast(10_000)

            Visualizer(sessionId).apply {
                enabled = false
                captureSize = desiredSize
                runCatching { scalingMode = Visualizer.SCALING_MODE_AS_PLAYED }
                setDataCaptureListener(
                    object : Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(
                            visualizer: Visualizer?,
                            waveform: ByteArray?,
                            samplingRate: Int,
                        ) {
                            if (waveform == null || waveform.isEmpty()) return
                            handleWaveformFrame(waveform)
                        }

                        override fun onFftDataCapture(
                            visualizer: Visualizer?,
                            fft: ByteArray?,
                            samplingRate: Int,
                        ) {
                            if (fft == null || fft.size < 8) return
                            val actualRateHz = (samplingRate / 1000).coerceAtLeast(8_000)
                            handleFftFrame(fft, actualRateHz)
                        }
                    },
                    maxRate,
                    true,
                    true,
                )
                enabled = true
            }
        }.getOrNull()

        if (created != null && created.enabled) {
            visualizer = created
            boundSessionId = sessionId
            lastCaptureElapsedMs = SystemClock.elapsedRealtime()
            VisualizerAudioTap.setPostMixCaptureActive(true)
        } else {
            runCatching { created?.release() }
            visualizer = null
            boundSessionId = 0
            VisualizerAudioTap.setPostMixCaptureActive(false)
        }
    }

    private fun releaseLocked() {
        VisualizerAudioTap.setPostMixCaptureActive(false)
        runCatching { visualizer?.setDataCaptureListener(null, 0, false, false) }
        runCatching { visualizer?.enabled = false }
        runCatching { visualizer?.release() }
        visualizer = null
        boundSessionId = 0
        latestRmsLoudness = 0f
        latestWaveBassEnergy = 0f
        globalPeakEnvelope = MIN_PEAK_FLOOR
        smoothedBands.fill(0f)
        rawBands.fill(0f)
        lastCaptureElapsedMs = 0L
    }

    private fun handleWaveformFrame(waveform: ByteArray) {
        var sumSq = 0.0
        var lowPass = 0f
        var bassSq = 0.0
        val count = waveform.size
        for (i in 0 until count) {
            val sample = ((waveform[i].toInt() and 0xFF) - 128) / 128.0f
            sumSq += (sample * sample).toDouble()
            // Gentle 1-pole low-pass tracking sub/bass thump directly from time-domain waveform
            lowPass += (sample - lowPass) * 0.14f
            bassSq += (lowPass * lowPass).toDouble()
        }
        val rms = sqrt(sumSq / max(1, count).toDouble()).toFloat().coerceIn(0f, 1f)
        val bassRms = sqrt(bassSq / max(1, count).toDouble()).toFloat().coerceIn(0f, 1f)
        latestRmsLoudness = rms
        latestWaveBassEnergy = bassRms
    }

    private fun handleFftFrame(fft: ByteArray, sampleRateHz: Int) {
        val n = fft.size
        val halfBins = n / 2
        val binHz = sampleRateHz.toDouble() / n.toDouble()

        var bassFftPeak = 0f
        var framePeak = 0f

        for (b in 0 until VisualizerAudioTap.BAND_COUNT) {
            val (fStart, fEnd) = bandFreqRangesHz[b]
            val binStart = (fStart / binHz).toInt().coerceIn(1, halfBins - 1)
            val binEnd = (fEnd / binHz).toInt().coerceIn(binStart, halfBins - 1)

            var peakMag = 0f
            var sumMag = 0f
            var binCount = 0
            for (k in binStart..binEnd) {
                val re = fft[2 * k].toFloat()
                val im = fft[2 * k + 1].toFloat()
                val mag = sqrt(re * re + im * im) / 128.0f
                if (mag > peakMag) peakMag = mag
                sumMag += mag
                binCount++
            }
            val avgMag = if (binCount > 0) sumMag / binCount.toFloat() else 0f
            var bandEnergy = sqrt((peakMag * 0.55f + avgMag * 0.45f).coerceAtLeast(0f))

            if (fEnd <= 200.0) {
                if (bandEnergy > bassFftPeak) bassFftPeak = bandEnergy
            }
            val highTilt = 1.0f + (b.toFloat() / VisualizerAudioTap.BAND_COUNT) * 0.35f
            bandEnergy *= highTilt
            rawBands[b] = bandEnergy
            if (bandEnergy > framePeak) framePeak = bandEnergy
        }

        val nowMs = SystemClock.elapsedRealtime()
        val dtSec = if (lastCaptureElapsedMs > 0L) {
            ((nowMs - lastCaptureElapsedMs) / 1000f).coerceIn(0.012f, 0.15f)
        } else {
            0.033f
        }
        lastCaptureElapsedMs = nowMs

        val beatPunch = ((bassFftPeak * 0.65f + latestWaveBassEnergy * 1.45f) * (0.6f + latestRmsLoudness * 0.9f))
            .coerceIn(0f, 1.35f)
        val combinedPeak = max(framePeak, beatPunch)

        if (combinedPeak > globalPeakEnvelope) {
            val attackCoeff = 1f - exp(-dtSec / 0.06f)
            globalPeakEnvelope += (combinedPeak - globalPeakEnvelope) * attackCoeff
        } else {
            globalPeakEnvelope = max(
                MIN_PEAK_FLOOR,
                globalPeakEnvelope * exp(-dtSec / 2.6f),
            )
        }
        val effectiveRef = max(globalPeakEnvelope, MIN_PEAK_FLOOR) * 1.18f
        val loudnessGate = (0.35f + latestRmsLoudness * 1.15f).coerceIn(0.35f, 1.15f)

        for (b in 0 until VisualizerAudioTap.BAND_COUNT) {
            val bassBoost = if (b <= 5) 1.0f + beatPunch * 0.25f else 1.0f
            val target = ((rawBands[b] * bassBoost * loudnessGate) / effectiveRef)
                .coerceIn(0f, 1f)
                .pow(1.25f)
                .coerceIn(0f, 0.96f)
            val prev = smoothedBands[b]
            smoothedBands[b] = if (target > prev) {
                prev + (target - prev) * 0.78f
            } else {
                maxOf(target, prev * 0.65f)
            }
        }

        VisualizerAudioTap.publishPostMix(smoothedBands)
    }

    private const val MIN_PEAK_FLOOR = 0.28f
}
