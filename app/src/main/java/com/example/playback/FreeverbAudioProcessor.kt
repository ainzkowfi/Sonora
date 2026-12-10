package com.example.playback

import androidx.compose.runtime.Immutable
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

@Immutable
data class FreeverbParams(
    val directBypass: Boolean = false,
    val wetMix: Float = 0f,
    val roomSize: Float = 0.55f,
    val damping: Float = 0.45f,
    val stereoWidth: Float = 0.85f,
)

/**
 * Pure-Kotlin high-impact stereo Schroeder / Freeverb AudioProcessor injected directly into
 * Media3's [androidx.media3.exoplayer.audio.DefaultAudioSink].
 *
 * Uses 6 parallel low-pass-damped comb filters (36ms to 72ms) feeding 3 series unity-gain
 * allpass diffusers (5.5ms, 8.2ms, 11.7ms) per channel with a +29 sample stereo L/R offset
 * (scaled proportionally to the active sample rate) and `tanh` soft-clipping protection.
 */
@UnstableApi
class FreeverbAudioProcessor(
    private val paramsProvider: () -> FreeverbParams,
) : BaseAudioProcessor() {

    private var sampleRateHz: Int = 44_100
    private var channels: Int = 2
    private var pcmEncoding: Int = C.ENCODING_PCM_16BIT
    private var wasBypassedLastFrame: Boolean = true
    private var isInputEnded: Boolean = false

    private val leftCombs = Array(COMB_COUNT) { CombFilter(16) }
    private val rightCombs = Array(COMB_COUNT) { CombFilter(16) }
    private val leftAllpasses = Array(ALLPASS_COUNT) { AllpassFilter(16) }
    private val rightAllpasses = Array(ALLPASS_COUNT) { AllpassFilter(16) }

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
        isInputEnded = false
        allocateDelayLines(sampleRateHz)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val params = paramsProvider()
        val activeMix = if (params.directBypass) 0f else params.wetMix.coerceIn(0f, 1f)

        // Zero-overhead pass-through when Wet Mix == 0% or Direct / Bit-Perfect Bypass is ON
        if (activeMix <= 0.0005f) {
            if (!wasBypassedLastFrame) {
                clearDelayLines()
                wasBypassedLastFrame = true
            }
            val outBuffer = replaceOutputBuffer(remaining)
            outBuffer.put(inputBuffer)
            outBuffer.flip()
            return
        }
        wasBypassedLastFrame = false

        val feedback = (0.72f + params.roomSize.coerceIn(0f, 1f) * 0.22f).coerceIn(0.72f, 0.94f)
        val damp1 = params.damping.coerceIn(0f, 1f) * 0.65f
        val damp2 = 1.0f - damp1
        val width = params.stereoWidth.coerceIn(0f, 1f)

        val phase = activeMix * (PI * 0.5).toFloat()
        val dryGain = cos(phase)
        val wetGain = sin(phase)
        val wet1 = wetGain * (width * 0.5f + 0.5f)
        val wet2 = wetGain * ((1.0f - width) * 0.5f)

        inputBuffer.order(ByteOrder.nativeOrder())
        val outBuffer = replaceOutputBuffer(remaining).order(ByteOrder.nativeOrder())

        if (pcmEncoding == C.ENCODING_PCM_16BIT) {
            val frameBytes = channels * 2
            val frameCount = remaining / frameBytes
            for (f in 0 until frameCount) {
                val dryL: Float
                val dryR: Float
                if (channels == 2) {
                    dryL = sanitizeSample(inputBuffer.getShort().toFloat() * INV_INT16_SCALE)
                    dryR = sanitizeSample(inputBuffer.getShort().toFloat() * INV_INT16_SCALE)
                } else {
                    val mono = sanitizeSample(inputBuffer.getShort().toFloat() * INV_INT16_SCALE)
                    dryL = mono
                    dryR = mono
                }

                val monoInput = (dryL + dryR) * 0.5f * WET_SCALE
                var wetL = 0f
                var wetR = 0f
                for (c in 0 until COMB_COUNT) {
                    wetL += leftCombs[c].process(monoInput, feedback, damp1, damp2)
                    wetR += rightCombs[c].process(monoInput, feedback, damp1, damp2)
                }
                for (a in 0 until ALLPASS_COUNT) {
                    wetL = leftAllpasses[a].process(wetL)
                    wetR = rightAllpasses[a].process(wetR)
                }

                val outL = tanh(sanitizeSample(dryL * dryGain + wetL * wet1 + wetR * wet2).toDouble()).toFloat()
                val outR = tanh(sanitizeSample(dryR * dryGain + wetR * wet1 + wetL * wet2).toDouble()).toFloat()

                if (channels == 2) {
                    outBuffer.putShort(floatToPcm16(outL))
                    outBuffer.putShort(floatToPcm16(outR))
                } else {
                    outBuffer.putShort(floatToPcm16((outL + outR) * 0.5f))
                }
            }
            while (inputBuffer.hasRemaining()) {
                outBuffer.put(inputBuffer.get())
            }
        } else {
            val frameBytes = channels * 4
            val frameCount = remaining / frameBytes
            for (f in 0 until frameCount) {
                val dryL: Float
                val dryR: Float
                if (channels == 2) {
                    dryL = sanitizeSample(inputBuffer.getFloat())
                    dryR = sanitizeSample(inputBuffer.getFloat())
                } else {
                    val mono = sanitizeSample(inputBuffer.getFloat())
                    dryL = mono
                    dryR = mono
                }

                val monoInput = (dryL + dryR) * 0.5f * WET_SCALE
                var wetL = 0f
                var wetR = 0f
                for (c in 0 until COMB_COUNT) {
                    wetL += leftCombs[c].process(monoInput, feedback, damp1, damp2)
                    wetR += rightCombs[c].process(monoInput, feedback, damp1, damp2)
                }
                for (a in 0 until ALLPASS_COUNT) {
                    wetL = leftAllpasses[a].process(wetL)
                    wetR = rightAllpasses[a].process(wetR)
                }

                val outL = tanh(sanitizeSample(dryL * dryGain + wetL * wet1 + wetR * wet2).toDouble()).toFloat()
                val outR = tanh(sanitizeSample(dryR * dryGain + wetR * wet1 + wetL * wet2).toDouble()).toFloat()

                if (channels == 2) {
                    outBuffer.putFloat(outL)
                    outBuffer.putFloat(outR)
                } else {
                    outBuffer.putFloat((outL + outR) * 0.5f)
                }
            }
            while (inputBuffer.hasRemaining()) {
                outBuffer.put(inputBuffer.get())
            }
        }

        outBuffer.flip()
    }

    override fun onQueueEndOfStream() {
        isInputEnded = true
    }

    override fun isEnded(): Boolean {
        return isInputEnded && !hasPendingOutput()
    }

    override fun onFlush() {
        isInputEnded = false
        clearDelayLines()
        wasBypassedLastFrame = true
    }

    override fun onReset() {
        isInputEnded = false
        clearDelayLines()
        wasBypassedLastFrame = true
    }

    private fun allocateDelayLines(rateHz: Int) {
        val sr = rateHz.toDouble()
        val stereoSpread = ((STEREO_SPREAD_SAMPLES_44K * sr) / REFERENCE_SAMPLE_RATE)
            .roundToInt()
            .coerceAtLeast(STEREO_SPREAD_SAMPLES_44K)

        for (i in 0 until COMB_COUNT) {
            val lenL = ((COMB_DELAY_MS[i] / 1000.0) * sr).roundToInt().coerceAtLeast(16)
            val lenR = (lenL + stereoSpread).coerceAtLeast(16)
            leftCombs[i] = CombFilter(lenL)
            rightCombs[i] = CombFilter(lenR)
        }
        for (i in 0 until ALLPASS_COUNT) {
            val lenL = ((ALLPASS_DELAY_MS[i] / 1000.0) * sr).roundToInt().coerceAtLeast(16)
            val lenR = (lenL + stereoSpread).coerceAtLeast(16)
            leftAllpasses[i] = AllpassFilter(lenL)
            rightAllpasses[i] = AllpassFilter(lenR)
        }
        wasBypassedLastFrame = true
    }

    private fun clearDelayLines() {
        for (i in 0 until COMB_COUNT) {
            leftCombs[i].clear()
            rightCombs[i].clear()
        }
        for (i in 0 until ALLPASS_COUNT) {
            leftAllpasses[i].clear()
            rightAllpasses[i].clear()
        }
    }

    private class CombFilter(size: Int) {
        private val buffer = FloatArray(size)
        private var index = 0
        private var filterStore = 0f

        fun process(input: Float, feedback: Float, damp1: Float, damp2: Float): Float {
            val output = buffer[index]
            filterStore = output * damp2 + filterStore * damp1
            if (abs(filterStore) < DENORMAL_THRESHOLD) {
                filterStore = 0f
            }
            val next = input + filterStore * feedback
            buffer[index] = if (abs(next) < DENORMAL_THRESHOLD) 0f else next
            index++
            if (index >= buffer.size) {
                index = 0
            }
            return output
        }

        fun clear() {
            buffer.fill(0f)
            index = 0
            filterStore = 0f
        }
    }

    private class AllpassFilter(size: Int) {
        private val buffer = FloatArray(size)
        private var index = 0

        fun process(input: Float): Float {
            val delayed = buffer[index]
            val delayIn = input + delayed * ALLPASS_FEEDBACK
            buffer[index] = if (abs(delayIn) < DENORMAL_THRESHOLD) 0f else delayIn
            val output = delayed - delayIn * ALLPASS_FEEDBACK
            index++
            if (index >= buffer.size) {
                index = 0
            }
            return output
        }

        fun clear() {
            buffer.fill(0f)
            index = 0
        }
    }

    companion object {
        private const val COMB_COUNT = 6
        private const val ALLPASS_COUNT = 3
        private const val REFERENCE_SAMPLE_RATE = 44_100.0
        private const val STEREO_SPREAD_SAMPLES_44K = 29
        private const val ALLPASS_FEEDBACK = 0.5f
        private const val WET_SCALE = 0.24f
        private const val INV_INT16_SCALE = 1.0f / 32768.0f
        private const val DENORMAL_THRESHOLD = 1e-18f

        // 6 mutually varied parallel comb delay lengths spanning 36ms to 72ms
        private val COMB_DELAY_MS = doubleArrayOf(36.3, 42.9, 50.1, 57.4, 64.6, 71.8)

        // 3 series Schroeder allpass diffuser delay times
        private val ALLPASS_DELAY_MS = doubleArrayOf(5.5, 8.2, 11.7)

        private fun sanitizeSample(sample: Float): Float {
            return if (sample.isFinite()) sample else 0f
        }

        private fun floatToPcm16(sample: Float): Short {
            if (!sample.isFinite()) return 0
            val clamped = sample.coerceIn(-1.0f, 1.0f)
            return (clamped * 32767.0f).roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }
}
