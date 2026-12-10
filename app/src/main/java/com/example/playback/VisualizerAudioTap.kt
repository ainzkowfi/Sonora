package com.example.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Lock-protected, zero-allocation PCM spectrum bus feeding the UI visualizer strictly inside
 * Compose Canvas draw frames without invoking RECORD_AUDIO or triggering UI recompositions.
 */
object VisualizerAudioTap {
    const val BAND_COUNT = 24

    private val lock = Any()
    private val frontBands = FloatArray(BAND_COUNT)
    @Volatile
    private var postMixCaptureActive: Boolean = false

    fun setPostMixCaptureActive(active: Boolean) {
        synchronized(lock) {
            postMixCaptureActive = active
        }
    }

    fun publish(source: FloatArray) {
        publishPcm(source)
    }

    fun publishPcm(source: FloatArray) {
        synchronized(lock) {
            if (postMixCaptureActive) return
            val count = minOf(source.size, BAND_COUNT)
            for (i in 0 until count) {
                frontBands[i] = source[i].coerceIn(0f, 1f)
            }
        }
    }

    fun publishPostMix(source: FloatArray) {
        synchronized(lock) {
            if (!postMixCaptureActive) return
            val count = minOf(source.size, BAND_COUNT)
            for (i in 0 until count) {
                frontBands[i] = source[i].coerceIn(0f, 1f)
            }
        }
    }

    fun copyBands(dest: FloatArray) {
        synchronized(lock) {
            val count = minOf(dest.size, BAND_COUNT)
            for (i in 0 until count) {
                dest[i] = frontBands[i]
            }
        }
    }

    fun clear() {
        synchronized(lock) {
            frontBands.fill(0f)
        }
    }
}

/**
 * Pure passthrough PCM observer chained before [FreeverbAudioProcessor] in Media3's
 * [androidx.media3.exoplayer.audio.DefaultAudioSink]. It forwards every byte untouched for
 * native gapless playback while computing 24 log-spaced FFT bands for [VisualizerAudioTap]
 * as a zero-latency fallback when post-mix Visualizer capture is unavailable.
 */
@UnstableApi
class PcmVisualizerTapProcessor : BaseAudioProcessor() {

    private var sampleRateHz: Int = 44_100
    private var channels: Int = 2
    private var pcmEncoding: Int = C.ENCODING_PCM_16BIT

    private val pcmRing = FloatArray(FFT_SIZE)
    private var pcmRingIndex = 0
    private val fftRe = FloatArray(FFT_SIZE)
    private val fftIm = FloatArray(FFT_SIZE)
    private val smoothedBands = FloatArray(VisualizerAudioTap.BAND_COUNT)
    private val rawBandValues = FloatArray(VisualizerAudioTap.BAND_COUNT)
    private val bandBinStart = IntArray(VisualizerAudioTap.BAND_COUNT)
    private val bandBinEnd = IntArray(VisualizerAudioTap.BAND_COUNT)
    private var globalPeakEnvelope: Float = MIN_GLOBAL_PEAK_FLOOR

    private val hannWindow = FloatArray(FFT_SIZE) { i ->
        (0.5 - 0.5 * cos((2.0 * PI * i) / (FFT_SIZE - 1))).toFloat()
    }
    private val bitReversedIndex = IntArray(FFT_SIZE) { index ->
        var x = index
        var rev = 0
        for (bit in 0 until LOG2_FFT_SIZE) {
            rev = (rev shl 1) or (x and 1)
            x = x ushr 1
        }
        rev
    }
    private val cosTable = FloatArray(FFT_SIZE / 2) { k ->
        cos((-2.0 * PI * k) / FFT_SIZE).toFloat()
    }
    private val sinTable = FloatArray(FFT_SIZE / 2) { k ->
        sin((-2.0 * PI * k) / FFT_SIZE).toFloat()
    }

    init {
        recomputeBandBinMappings(sampleRateHz)
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.sampleRate <= 0 || inputAudioFormat.channelCount !in 1..2) {
            return AudioFormat.NOT_SET
        }
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            return AudioFormat.NOT_SET
        }

        sampleRateHz = inputAudioFormat.sampleRate
        channels = inputAudioFormat.channelCount
        pcmEncoding = inputAudioFormat.encoding
        recomputeBandBinMappings(sampleRateHz)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        inputBuffer.order(ByteOrder.nativeOrder())
        analyzeSpectrumForVisualizer(inputBuffer, inputBuffer.position(), remaining)

        val outBuffer = replaceOutputBuffer(remaining)
        outBuffer.put(inputBuffer)
        outBuffer.flip()
    }

    override fun isEnded(): Boolean {
        return super.isEnded() && !hasPendingOutput()
    }

    override fun onFlush() {
        pcmRing.fill(0f)
        pcmRingIndex = 0
    }

    override fun onReset() {
        pcmRing.fill(0f)
        pcmRingIndex = 0
        smoothedBands.fill(0f)
        rawBandValues.fill(0f)
        globalPeakEnvelope = MIN_GLOBAL_PEAK_FLOOR
        VisualizerAudioTap.clear()
    }

    private fun recomputeBandBinMappings(rateHz: Int) {
        val safeRate = rateHz.coerceAtLeast(8_000).toDouble()
        val fMin = 55.0
        val fMax = minOf(15_000.0, safeRate * 0.45)
        val ratio = (fMax / fMin).coerceAtLeast(2.0)

        for (b in 0 until VisualizerAudioTap.BAND_COUNT) {
            val fStart = fMin * ratio.pow(b.toDouble() / VisualizerAudioTap.BAND_COUNT)
            val fEnd = fMin * ratio.pow((b + 1).toDouble() / VisualizerAudioTap.BAND_COUNT)
            val binStart = ((fStart * FFT_SIZE) / safeRate).toInt().coerceIn(1, HALF_FFT - 1)
            val binEnd = ((fEnd * FFT_SIZE) / safeRate).toInt().coerceIn(binStart, HALF_FFT - 1)
            bandBinStart[b] = binStart
            bandBinEnd[b] = binEnd
        }
    }

    private fun analyzeSpectrumForVisualizer(
        buffer: ByteBuffer,
        startPos: Int,
        byteCount: Int,
    ) {
        val bytesPerSample = if (pcmEncoding == C.ENCODING_PCM_16BIT) 2 else 4
        val frameBytes = channels * bytesPerSample
        if (frameBytes <= 0) return
        val totalFrames = byteCount / frameBytes
        if (totalFrames <= 0) return

        val framesToRead = minOf(totalFrames, FFT_SIZE)
        val firstFrame = totalFrames - framesToRead
        var offset = startPos + firstFrame * frameBytes

        if (pcmEncoding == C.ENCODING_PCM_16BIT) {
            for (f in 0 until framesToRead) {
                val mono = if (channels == 2) {
                    val l = buffer.getShort(offset).toFloat() * INV_INT16_SCALE_F
                    val r = buffer.getShort(offset + 2).toFloat() * INV_INT16_SCALE_F
                    (l + r) * 0.5f
                } else {
                    buffer.getShort(offset).toFloat() * INV_INT16_SCALE_F
                }
                pcmRing[pcmRingIndex] = mono
                pcmRingIndex = (pcmRingIndex + 1) and FFT_MASK
                offset += frameBytes
            }
        } else {
            for (f in 0 until framesToRead) {
                val mono = if (channels == 2) {
                    val l = buffer.getFloat(offset)
                    val r = buffer.getFloat(offset + 4)
                    (l + r) * 0.5f
                } else {
                    buffer.getFloat(offset)
                }
                pcmRing[pcmRingIndex] = mono
                pcmRingIndex = (pcmRingIndex + 1) and FFT_MASK
                offset += frameBytes
            }
        }

        for (i in 0 until FFT_SIZE) {
            val ringSample = pcmRing[(pcmRingIndex + i) and FFT_MASK]
            val dst = bitReversedIndex[i]
            fftRe[dst] = ringSample * hannWindow[i]
            fftIm[dst] = 0f
        }

        var halfSize = 1
        while (halfSize < FFT_SIZE) {
            val step = halfSize shl 1
            val tableStep = FFT_SIZE / step
            var i = 0
            while (i < FFT_SIZE) {
                var tableIdx = 0
                for (j in 0 until halfSize) {
                    val idxA = i + j
                    val idxB = idxA + halfSize
                    val wr = cosTable[tableIdx]
                    val wi = sinTable[tableIdx]
                    val tr = wr * fftRe[idxB] - wi * fftIm[idxB]
                    val ti = wr * fftIm[idxB] + wi * fftRe[idxB]
                    fftRe[idxB] = fftRe[idxA] - tr
                    fftIm[idxB] = fftIm[idxA] - ti
                    fftRe[idxA] += tr
                    fftIm[idxA] += ti
                    tableIdx += tableStep
                }
                i += step
            }
            halfSize = step
        }

        val coherentFullScaleMag = FFT_SIZE * 0.25f
        var framePeak = 0f
        for (b in 0 until VisualizerAudioTap.BAND_COUNT) {
            val bStart = bandBinStart[b]
            val bEnd = bandBinEnd[b]
            var peakMag = 0f
            var sumMag = 0f
            var count = 0
            for (bin in bStart..bEnd) {
                val re = fftRe[bin]
                val im = fftIm[bin]
                val mag = sqrt(re * re + im * im)
                if (mag > peakMag) peakMag = mag
                sumMag += mag
                count++
            }
            val avgMag = if (count > 0) sumMag / count.toFloat() else 0f
            val combinedMag = peakMag * 0.50f + avgMag * 0.50f
            val highFreqTilt = 1.0f + (b.toFloat() / VisualizerAudioTap.BAND_COUNT) * 0.45f
            val normalizedMag = ((combinedMag * highFreqTilt) / coherentFullScaleMag).coerceAtLeast(0f)
            val bandVal = sqrt(normalizedMag)
            rawBandValues[b] = bandVal
            if (bandVal > framePeak) framePeak = bandVal
        }

        val dtSec = (totalFrames.toFloat() / sampleRateHz.coerceAtLeast(8_000).toFloat())
            .coerceIn(0.002f, 0.2f)
        if (framePeak > globalPeakEnvelope) {
            val attackCoeff = 1f - exp(-dtSec / 0.06f)
            globalPeakEnvelope += (framePeak - globalPeakEnvelope) * attackCoeff
        } else {
            globalPeakEnvelope = max(
                MIN_GLOBAL_PEAK_FLOOR,
                globalPeakEnvelope * exp(-dtSec / 3.0f),
            )
        }
        val effectiveRef = max(globalPeakEnvelope, MIN_GLOBAL_PEAK_FLOOR) * 1.22f

        for (b in 0 until VisualizerAudioTap.BAND_COUNT) {
            val target = (rawBandValues[b] / effectiveRef)
                .coerceIn(0f, 1f)
                .pow(1.30f)
                .coerceIn(0f, 0.96f)
            val prev = smoothedBands[b]
            smoothedBands[b] = if (target > prev) {
                prev + (target - prev) * 0.82f
            } else {
                maxOf(target, prev * 0.65f)
            }
        }

        VisualizerAudioTap.publish(smoothedBands)
    }

    companion object {
        private const val FFT_SIZE = 512
        private const val LOG2_FFT_SIZE = 9
        private const val HALF_FFT = FFT_SIZE / 2
        private const val FFT_MASK = FFT_SIZE - 1
        private const val MIN_GLOBAL_PEAK_FLOOR = 0.42f
        private const val INV_INT16_SCALE_F = 1.0f / 32768.0f
    }
}
