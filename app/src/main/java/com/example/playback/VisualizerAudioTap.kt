package com.example.playback

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * Timestamp-synchronized, zero-allocation PCM spectrum ring bus.
 * [SyncingVisualizerAudioSink] pushes FFT band snapshots tagged with `presentationTimeUs`
 * and updates `latestHeardPositionUs` from `AudioSink.getCurrentPositionUs(...)`.
 * UI reads the newest snapshot whose `presentationTimeUs <= latestHeardPositionUs` inside
 * Compose Canvas draw frames without invoking RECORD_AUDIO or triggering recompositions.
 */
object VisualizerAudioTap {
    const val BAND_COUNT = 24
    private const val SNAPSHOT_RING_CAPACITY = 256

    private val lock = Any()
    private val snapshotTimesUs = LongArray(SNAPSHOT_RING_CAPACITY) { Long.MIN_VALUE }
    private val snapshotBands = Array(SNAPSHOT_RING_CAPACITY) { FloatArray(BAND_COUNT) }
    private var writeCursor = 0
    private var snapshotCount = 0
    private var latestHeardPositionUs: Long = AudioSink.CURRENT_POSITION_NOT_SET

    fun pushSnapshot(presentationTimeUs: Long, source: FloatArray) {
        synchronized(lock) {
            if (snapshotCount > 0) {
                val newestIdx = (writeCursor - 1 + SNAPSHOT_RING_CAPACITY) % SNAPSHOT_RING_CAPACITY
                if (presentationTimeUs < snapshotTimesUs[newestIdx] - 50_000L) {
                    // Backward jump/seek without explicit clear: reset ring so future reads stay monotonic.
                    snapshotCount = 0
                    writeCursor = 0
                }
            }
            snapshotTimesUs[writeCursor] = presentationTimeUs
            val slot = snapshotBands[writeCursor]
            val count = minOf(source.size, BAND_COUNT)
            for (i in 0 until count) {
                slot[i] = source[i].coerceIn(0f, 1f)
            }
            for (i in count until BAND_COUNT) {
                slot[i] = 0f
            }
            writeCursor = (writeCursor + 1) % SNAPSHOT_RING_CAPACITY
            if (snapshotCount < SNAPSHOT_RING_CAPACITY) {
                snapshotCount++
            }
        }
    }

    fun updateHeardPositionUs(positionUs: Long) {
        if (positionUs == AudioSink.CURRENT_POSITION_NOT_SET || positionUs < 0L) return
        synchronized(lock) {
            latestHeardPositionUs = positionUs
        }
    }

    fun copyBands(dest: FloatArray): Boolean {
        val count = minOf(dest.size, BAND_COUNT)
        synchronized(lock) {
            val heardUs = latestHeardPositionUs
            if (snapshotCount == 0 || heardUs == AudioSink.CURRENT_POSITION_NOT_SET || heardUs < 0L) {
                for (i in 0 until count) dest[i] = 0f
                return false
            }

            for (offset in 1..snapshotCount) {
                val idx = (writeCursor - offset + SNAPSHOT_RING_CAPACITY) % SNAPSHOT_RING_CAPACITY
                if (snapshotTimesUs[idx] <= heardUs) {
                    val slot = snapshotBands[idx]
                    for (i in 0 until count) {
                        dest[i] = slot[i]
                    }
                    return true
                }
            }

            for (i in 0 until count) dest[i] = 0f
            return false
        }
    }

    fun clear() {
        synchronized(lock) {
            snapshotCount = 0
            writeCursor = 0
            snapshotTimesUs.fill(Long.MIN_VALUE)
            for (slot in snapshotBands) {
                slot.fill(0f)
            }
            latestHeardPositionUs = AudioSink.CURRENT_POSITION_NOT_SET
        }
    }
}

/**
 * 4096-point Hann-windowed FFT analyzer with 1024-frame hop, processing every incoming PCM frame
 * via a continuous ring buffer, accumulating bin power (`re^2 + im^2`) across 24 log-spaced bands
 * from 40 Hz to 16 kHz (each >= 1 bin wide), converting to dB with a -70 dB floor and clean global
 * peak envelope. Performs zero temporal smoothing so UI ballistics stay in one place.
 */
class AudioSpectrumAnalyzer {

    private var sampleRateHz: Int = 44_100
    private var channels: Int = 2
    private var pcmEncoding: Int = C.ENCODING_PCM_16BIT

    private val pcmRing = FloatArray(FFT_SIZE)
    private var pcmRingIndex = 0
    private var framesSinceLastHop = 0

    private val fftRe = FloatArray(FFT_SIZE)
    private val fftIm = FloatArray(FFT_SIZE)
    private val outputBands = FloatArray(VisualizerAudioTap.BAND_COUNT)
    private val bandDb = FloatArray(VisualizerAudioTap.BAND_COUNT)
    private val bandBinStart = IntArray(VisualizerAudioTap.BAND_COUNT)
    private val bandBinEnd = IntArray(VisualizerAudioTap.BAND_COUNT)

    private var peakEnvelopeDb: Float = DEFAULT_PEAK_DB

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

    fun configure(sampleRateHz: Int, channels: Int, pcmEncoding: Int): Boolean {
        if (sampleRateHz <= 0 || channels <= 0) return false
        if (pcmEncoding != C.ENCODING_PCM_16BIT &&
            pcmEncoding != C.ENCODING_PCM_FLOAT &&
            pcmEncoding != C.ENCODING_PCM_24BIT &&
            pcmEncoding != C.ENCODING_PCM_32BIT &&
            pcmEncoding != C.ENCODING_PCM_8BIT
        ) {
            return false
        }
        this.sampleRateHz = sampleRateHz
        this.channels = channels
        this.pcmEncoding = pcmEncoding
        recomputeBandBinMappings(sampleRateHz)
        return true
    }

    fun frameSizeBytes(): Int {
        val bytesPerSample = when (pcmEncoding) {
            C.ENCODING_PCM_8BIT -> 1
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
            else -> 2
        }
        return channels.coerceAtLeast(1) * bytesPerSample
    }

    fun bytesToDurationUs(byteCount: Int): Long {
        val frameBytes = frameSizeBytes()
        if (frameBytes <= 0 || byteCount <= 0 || sampleRateHz <= 0) return 0L
        val frames = (byteCount / frameBytes).toLong()
        return (frames * 1_000_000L) / sampleRateHz.toLong()
    }

    fun reset() {
        pcmRing.fill(0f)
        pcmRingIndex = 0
        framesSinceLastHop = 0
        bandDb.fill(DB_FLOOR)
        outputBands.fill(0f)
        peakEnvelopeDb = DEFAULT_PEAK_DB
    }

    fun getBandBinRange(bandIndex: Int): IntRange {
        val idx = bandIndex.coerceIn(0, VisualizerAudioTap.BAND_COUNT - 1)
        return bandBinStart[idx]..bandBinEnd[idx]
    }

    fun analyzePcmSlice(
        buffer: ByteBuffer,
        startOffset: Int,
        byteCount: Int,
        sliceStartPresentationTimeUs: Long,
        onSnapshot: (presentationTimeUs: Long, bands: FloatArray) -> Unit,
    ) {
        val frameBytes = frameSizeBytes()
        if (frameBytes <= 0 || byteCount < frameBytes) return
        val totalFrames = byteCount / frameBytes
        if (totalFrames <= 0) return

        val littleEndian = buffer.order() == ByteOrder.LITTLE_ENDIAN
        val bytesPerSample = frameBytes / channels.coerceAtLeast(1)
        val invChannels = 1.0f / channels.coerceAtLeast(1).toFloat()
        var offset = startOffset
        var hopStartFrameInSlice = 0

        for (f in 0 until totalFrames) {
            var monoSum = 0f
            for (ch in 0 until channels) {
                val sampleOffset = offset + ch * bytesPerSample
                val sample = when (pcmEncoding) {
                    C.ENCODING_PCM_16BIT -> readShortSample(buffer, sampleOffset, littleEndian) * INV_INT16_SCALE_F
                    C.ENCODING_PCM_FLOAT -> readFloatSample(buffer, sampleOffset, littleEndian)
                    C.ENCODING_PCM_24BIT -> readInt24Sample(buffer, sampleOffset, littleEndian) * INV_INT24_SCALE_F
                    C.ENCODING_PCM_32BIT -> readInt32Sample(buffer, sampleOffset, littleEndian) * INV_INT32_SCALE_F
                    C.ENCODING_PCM_8BIT -> ((buffer.get(sampleOffset).toInt() and 0xFF) - 128) * INV_INT8_SCALE_F
                    else -> 0f
                }
                monoSum += if (sample.isFinite()) sample else 0f
            }
            pcmRing[pcmRingIndex] = (monoSum * invChannels).coerceIn(-4f, 4f)
            pcmRingIndex = (pcmRingIndex + 1) and FFT_MASK
            offset += frameBytes
            framesSinceLastHop++

            if (framesSinceLastHop >= HOP_SIZE) {
                framesSinceLastHop -= HOP_SIZE
                val hopPtsUs = sliceStartPresentationTimeUs +
                    (hopStartFrameInSlice.toLong() * 1_000_000L) / sampleRateHz.coerceAtLeast(8_000).toLong()
                computeFftFrame()
                onSnapshot(hopPtsUs, outputBands)
                hopStartFrameInSlice = f + 1
            }
        }
    }

    private fun readShortSample(buffer: ByteBuffer, offset: Int, littleEndian: Boolean): Float {
        val b0 = buffer.get(offset).toInt() and 0xFF
        val b1 = buffer.get(offset + 1).toInt() and 0xFF
        val raw = if (littleEndian) (b0 or (b1 shl 8)).toShort() else ((b0 shl 8) or b1).toShort()
        return raw.toFloat()
    }

    private fun readInt24Sample(buffer: ByteBuffer, offset: Int, littleEndian: Boolean): Float {
        val b0 = buffer.get(offset).toInt() and 0xFF
        val b1 = buffer.get(offset + 1).toInt() and 0xFF
        val b2 = buffer.get(offset + 2).toInt() and 0xFF
        val raw24 = if (littleEndian) {
            b0 or (b1 shl 8) or (b2 shl 16)
        } else {
            (b0 shl 16) or (b1 shl 8) or b2
        }
        val signed = (raw24 shl 8) shr 8
        return signed.toFloat()
    }

    private fun readInt32Sample(buffer: ByteBuffer, offset: Int, littleEndian: Boolean): Float {
        val b0 = buffer.get(offset).toInt() and 0xFF
        val b1 = buffer.get(offset + 1).toInt() and 0xFF
        val b2 = buffer.get(offset + 2).toInt() and 0xFF
        val b3 = buffer.get(offset + 3).toInt() and 0xFF
        val raw = if (littleEndian) {
            b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
        } else {
            (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
        }
        return raw.toFloat()
    }

    private fun readFloatSample(buffer: ByteBuffer, offset: Int, littleEndian: Boolean): Float {
        val b0 = buffer.get(offset).toInt() and 0xFF
        val b1 = buffer.get(offset + 1).toInt() and 0xFF
        val b2 = buffer.get(offset + 2).toInt() and 0xFF
        val b3 = buffer.get(offset + 3).toInt() and 0xFF
        val bits = if (littleEndian) {
            b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
        } else {
            (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
        }
        return Float.fromBits(bits)
    }

    private fun recomputeBandBinMappings(rateHz: Int) {
        val safeRate = rateHz.coerceAtLeast(8_000).toDouble()
        val fMin = MIN_FREQ_HZ
        val fMax = minOf(MAX_FREQ_HZ, safeRate * 0.45)
        val ratio = (fMax / fMin).coerceAtLeast(2.0)

        for (b in 0 until VisualizerAudioTap.BAND_COUNT) {
            val fStart = fMin * ratio.pow(b.toDouble() / VisualizerAudioTap.BAND_COUNT)
            val fEnd = fMin * ratio.pow((b + 1).toDouble() / VisualizerAudioTap.BAND_COUNT)
            val binStart = ceil((fStart * FFT_SIZE) / safeRate).toInt().coerceIn(1, HALF_FFT - 1)
            val binEnd = (ceil((fEnd * FFT_SIZE) / safeRate).toInt() - 1).coerceIn(binStart, HALF_FFT - 1)
            bandBinStart[b] = binStart
            bandBinEnd[b] = binEnd
        }
    }

    private fun computeFftFrame() {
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

        var framePeakDb = DB_FLOOR
        for (b in 0 until VisualizerAudioTap.BAND_COUNT) {
            val bStart = bandBinStart[b]
            val bEnd = bandBinEnd[b]
            var totalPower = 0.0
            for (bin in bStart..bEnd) {
                val re = fftRe[bin].toDouble()
                val im = fftIm[bin].toDouble()
                totalPower += re * re + im * im
            }
            val relPower = (totalPower / FULL_SCALE_COHERENT_POWER).coerceAtLeast(1e-12)
            val db = (10.0 * log10(relPower)).toFloat().coerceAtLeast(DB_FLOOR)
            bandDb[b] = db
            if (db > framePeakDb) {
                framePeakDb = db
            }
        }

        val hopDtSec = (HOP_SIZE.toFloat() / sampleRateHz.coerceAtLeast(8_000).toFloat())
            .coerceIn(0.005f, 0.15f)
        if (framePeakDb > peakEnvelopeDb) {
            val attackCoeff = 1f - exp(-hopDtSec / PEAK_ATTACK_TAU_SEC)
            peakEnvelopeDb += (framePeakDb - peakEnvelopeDb) * attackCoeff
        } else {
            val releaseFactor = exp(-hopDtSec / PEAK_RELEASE_TAU_SEC)
            peakEnvelopeDb = MIN_PEAK_CEILING_DB + (peakEnvelopeDb - MIN_PEAK_CEILING_DB) * releaseFactor
        }

        val ceilingDb = max(peakEnvelopeDb + HEADROOM_DB, MIN_PEAK_CEILING_DB)
        val spanDb = (ceilingDb - DB_FLOOR).coerceAtLeast(24f)

        for (b in 0 until VisualizerAudioTap.BAND_COUNT) {
            val db = bandDb[b]
            outputBands[b] = if (db <= DB_FLOOR + 0.05f) {
                0f
            } else {
                val normalized = ((db - DB_FLOOR) / spanDb).coerceIn(0f, 1f)
                normalized.pow(1.65f)
            }
        }
    }

    companion object {
        const val FFT_SIZE = 4096
        const val HOP_SIZE = 1024
        private const val LOG2_FFT_SIZE = 12
        private const val HALF_FFT = FFT_SIZE / 2
        private const val FFT_MASK = FFT_SIZE - 1

        private const val MIN_FREQ_HZ = 40.0
        private const val MAX_FREQ_HZ = 16_000.0
        private const val DB_FLOOR = -70f
        private const val DEFAULT_PEAK_DB = -10f
        private const val MIN_PEAK_CEILING_DB = -8f
        private const val HEADROOM_DB = 7.5f
        private const val PEAK_ATTACK_TAU_SEC = 0.05f
        private const val PEAK_RELEASE_TAU_SEC = 3.0f

        private const val FULL_SCALE_COHERENT_POWER = 0.09375 * FFT_SIZE * FFT_SIZE
        private const val INV_INT8_SCALE_F = 1.0f / 128.0f
        private const val INV_INT16_SCALE_F = 1.0f / 32768.0f
        private const val INV_INT24_SCALE_F = 1.0f / 8388608.0f
        private const val INV_INT32_SCALE_F = 1.0f / 2147483648.0f
    }
}

/**
 * [ForwardingAudioSink] wrapping [androidx.media3.exoplayer.audio.DefaultAudioSink] to analyze
 * newly written PCM buffers exactly once per byte range and tag each 1024-frame hop snapshot with
 * its presentation timestamp. Recording [AudioSink.getCurrentPositionUs] keeps the visual spectrum
 * frame-locked to what the listener actually hears from AudioTrack.
 */
@UnstableApi
class SyncingVisualizerAudioSink(
    delegate: AudioSink,
    private val isPrimarySink: () -> Boolean,
) : ForwardingAudioSink(delegate) {

    private val analyzer = AudioSpectrumAnalyzer()
    private var lastBufferRef: ByteBuffer? = null
    private var lastAnalyzedPos: Int = 0
    private var bufferInitialStartPos: Int = 0

    override fun configure(
        inputFormat: Format,
        specifiedBufferSize: Int,
        outputChannels: IntArray?,
    ) {
        super.configure(inputFormat, specifiedBufferSize, outputChannels)
        val encoding = if (inputFormat.pcmEncoding != Format.NO_VALUE) {
            inputFormat.pcmEncoding
        } else {
            C.ENCODING_PCM_16BIT
        }
        analyzer.configure(
            sampleRateHz = inputFormat.sampleRate,
            channels = inputFormat.channelCount,
            pcmEncoding = encoding,
        )
        resetBufferTracking()
    }

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int,
    ): Boolean {
        val posBefore = buffer.position()
        val limit = buffer.limit()
        val fullyHandled = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        val posAfter = buffer.position()

        val isSameBuffer = buffer === lastBufferRef
        if (!isSameBuffer) {
            bufferInitialStartPos = posBefore
        }

        val analyzeStart: Int
        val analyzeEnd: Int
        when {
            posAfter > posBefore -> {
                analyzeStart = if (isSameBuffer) maxOf(posBefore, lastAnalyzedPos) else posBefore
                analyzeEnd = posAfter
            }
            fullyHandled && posBefore < limit && (!isSameBuffer || posBefore >= lastAnalyzedPos) -> {
                analyzeStart = posBefore
                analyzeEnd = limit
            }
            else -> {
                analyzeStart = posBefore
                analyzeEnd = posBefore
            }
        }

        if (analyzeEnd > analyzeStart && isPrimarySink()) {
            val consumedOffsetBytes = (analyzeStart - bufferInitialStartPos).coerceAtLeast(0)
            val slicePtsUs = presentationTimeUs + analyzer.bytesToDurationUs(consumedOffsetBytes)
            analyzer.analyzePcmSlice(
                buffer = buffer,
                startOffset = analyzeStart,
                byteCount = analyzeEnd - analyzeStart,
                sliceStartPresentationTimeUs = slicePtsUs,
            ) { hopPtsUs, bands ->
                VisualizerAudioTap.pushSnapshot(hopPtsUs, bands)
            }
        }

        if (fullyHandled) {
            resetBufferTracking()
        } else {
            lastBufferRef = buffer
            lastAnalyzedPos = maxOf(posBefore, analyzeEnd)
        }

        return fullyHandled
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val posUs = super.getCurrentPositionUs(sourceEnded)
        if (posUs != AudioSink.CURRENT_POSITION_NOT_SET && posUs >= 0L && isPrimarySink()) {
            VisualizerAudioTap.updateHeardPositionUs(posUs)
        }
        return posUs
    }

    override fun flush() {
        super.flush()
        resetBufferTracking()
        analyzer.reset()
        if (isPrimarySink()) {
            VisualizerAudioTap.clear()
        }
    }

    override fun reset() {
        super.reset()
        resetBufferTracking()
        analyzer.reset()
        if (isPrimarySink()) {
            VisualizerAudioTap.clear()
        }
    }

    private fun resetBufferTracking() {
        lastBufferRef = null
        lastAnalyzedPos = 0
        bufferInitialStartPos = 0
    }
}
