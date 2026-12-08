package com.example.playback

import androidx.compose.runtime.Immutable
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Immutable
data class FreeverbParams(
    val directBypass: Boolean = false,
    val wetMix: Float = 0f,
    val roomSize: Float = 0.55f,
    val damping: Float = 0.45f,
    val stereoWidth: Float = 0.85f,
)

/**
 * Pure-Kotlin stereo Schroeder / Freeverb AudioProcessor injected directly into Media3's
 * [androidx.media3.exoplayer.audio.DefaultAudioSink].
 *
 * Uses 4 parallel low-pass-damped comb filters followed by 2 series unity-gain Schroeder
 * allpass diffusers per channel with a 23-sample stereo spread offset.
 */
@UnstableApi
class FreeverbAudioProcessor(
    private val paramsProvider: () -> FreeverbParams,
) : BaseAudioProcessor() {

    private var sampleRateHz: Int = 44_100
    private var channels: Int = 2
    private var pcmEncoding: Int = C.ENCODING_PCM_16BIT
    private var wasBypassedLastFrame: Boolean = true

    private val leftCombs = Array(COMB_COUNT) { CombFilter(16) }
    private val rightCombs = Array(COMB_COUNT) { CombFilter(16) }
    private val leftAllpasses = Array(ALLPASS_COUNT) { AllpassFilter(16) }
    private val rightAllpasses = Array(ALLPASS_COUNT) { AllpassFilter(16) }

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

        val feedback = 0.70f + params.roomSize.coerceIn(0f, 1f) * 0.27f
        val damp1 = params.damping.coerceIn(0f, 1f) * 0.48f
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
                    dryL = inputBuffer.getShort().toFloat() * INV_INT16_SCALE
                    dryR = inputBuffer.getShort().toFloat() * INV_INT16_SCALE
                } else {
                    val mono = inputBuffer.getShort().toFloat() * INV_INT16_SCALE
                    dryL = mono
                    dryR = mono
                }

                val monoInput = (dryL + dryR) * 0.5f * COMB_INPUT_GAIN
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

                val outL = dryL * dryGain + wetL * wet1 + wetR * wet2
                val outR = dryR * dryGain + wetR * wet1 + wetL * wet2

                if (channels == 2) {
                    outBuffer.putShort(floatToPcm16(outL))
                    outBuffer.putShort(floatToPcm16(outR))
                } else {
                    outBuffer.putShort(floatToPcm16((outL + outR) * 0.5f))
                }
            }
            // Copy any trailing partial bytes safely if ever present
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
                    dryL = inputBuffer.getFloat()
                    dryR = inputBuffer.getFloat()
                } else {
                    val mono = inputBuffer.getFloat()
                    dryL = mono
                    dryR = mono
                }

                val monoInput = (dryL + dryR) * 0.5f * COMB_INPUT_GAIN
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

                val outL = (dryL * dryGain + wetL * wet1 + wetR * wet2).coerceIn(-1.0f, 1.0f)
                val outR = (dryR * dryGain + wetR * wet1 + wetL * wet2).coerceIn(-1.0f, 1.0f)

                if (channels == 2) {
                    outBuffer.putFloat(outL)
                    outBuffer.putFloat(outR)
                } else {
                    outBuffer.putFloat(((outL + outR) * 0.5f).coerceIn(-1.0f, 1.0f))
                }
            }
            while (inputBuffer.hasRemaining()) {
                outBuffer.put(inputBuffer.get())
            }
        }

        outBuffer.flip()
    }

    override fun onFlush() {
        clearDelayLines()
    }

    override fun onReset() {
        clearDelayLines()
        wasBypassedLastFrame = true
    }

    private fun allocateDelayLines(rateHz: Int) {
        val ratio = rateHz.toDouble() / REFERENCE_SAMPLE_RATE
        val stereoSpread = (STEREO_SPREAD_44K * ratio).roundToInt().coerceAtLeast(1)
        for (i in 0 until COMB_COUNT) {
            val lenL = (COMB_TUNINGS_44K[i] * ratio).roundToInt().coerceAtLeast(16)
            val lenR = (lenL + stereoSpread).coerceAtLeast(16)
            leftCombs[i] = CombFilter(lenL)
            rightCombs[i] = CombFilter(lenR)
        }
        for (i in 0 until ALLPASS_COUNT) {
            val lenL = (ALLPASS_TUNINGS_44K[i] * ratio).roundToInt().coerceAtLeast(16)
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
        private const val COMB_COUNT = 4
        private const val ALLPASS_COUNT = 2
        private const val REFERENCE_SAMPLE_RATE = 44_100.0
        private const val STEREO_SPREAD_44K = 23
        private const val ALLPASS_FEEDBACK = 0.5f
        private const val COMB_INPUT_GAIN = 0.028f
        private const val INV_INT16_SCALE = 1.0f / 32768.0f
        private const val DENORMAL_THRESHOLD = 1e-18f

        private val COMB_TUNINGS_44K = intArrayOf(1116, 1277, 1422, 1617)
        private val ALLPASS_TUNINGS_44K = intArrayOf(556, 441)

        private fun floatToPcm16(sample: Float): Short {
            val clamped = sample.coerceIn(-1.0f, 1.0f)
            return (clamped * 32767.0f).roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }
}
