package com.example.playback

import android.content.Context
import android.content.Intent
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

@Immutable
data class EqBand(
    val index: Short,
    val centerFreqHz: Int,
    val levelMb: Short,
)

@Immutable
data class EqState(
    val isEnabled: Boolean = false,
    val directBypassEnabled: Boolean = false,
    val isSupported: Boolean = false,
    val audioSessionId: Int = 0,
    val minBandLevelMb: Short = -1500,
    val maxBandLevelMb: Short = 1500,
    val bands: List<EqBand> = emptyList(),
    val presets: List<String> = emptyList(),
    val selectedPresetIndex: Int? = null,
    val preampGainDb: Float = 0f,
    val autoHeadroomCompensationDb: Float = 0f,
    val dynamicsSupported: Boolean = false,
    val bassBoostSupported: Boolean = false,
    val bassBoostStrength: Short = 0,
    val channelBalance: Float = 0f,
    val reverbSupported: Boolean = true,
    val reverbMix: Float = 0f,
    val reverbRoomSize: Float = 0.55f,
    val reverbDamping: Float = 0.45f,
    val reverbStereoWidth: Float = 0.85f,
    val playbackSpeed: Float = 1.0f,
)

class AudioEffectsManager private constructor() {

    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var dynamicsProcessing: DynamicsProcessing? = null

    private var toggleTransitionJob: Job? = null
    private var volumeDuckCallback: ((Float) -> Unit)? = null

    private val _state = MutableStateFlow(EqState())
    val state: StateFlow<EqState> = _state.asStateFlow()

    @Volatile
    private var liveFreeverbParams: FreeverbParams = FreeverbParams()

    fun currentFreeverbParams(): FreeverbParams = liveFreeverbParams

    fun setVolumeDuckCallback(callback: ((Float) -> Unit)?) {
        volumeDuckCallback = callback
        if (callback != null) {
            callback(computeFallbackLinearMultiplier(_state.value))
        }
    }

    @Synchronized
    fun attachToAudioSession(sessionId: Int) {
        if (sessionId == 0) return
        if (_state.value.audioSessionId == sessionId && equalizer != null) {
            return
        }

        val prev = _state.value
        releaseEffectsOnly()

        var newEq: Equalizer? = null
        var newBass: BassBoost? = null
        var newDp: DynamicsProcessing? = null

        val dspActive = !prev.directBypassEnabled

        runCatching {
            newEq = Equalizer(0, sessionId).apply {
                enabled = dspActive && prev.isEnabled
            }
        }

        runCatching {
            newBass = BassBoost(0, sessionId).apply {
                val activeStrength = if (dspActive && prev.isEnabled) prev.bassBoostStrength.coerceIn(0, 1000) else 0
                if (strengthSupported) {
                    setStrength(activeStrength.toShort())
                }
                enabled = activeStrength > 0
            }
        }

        runCatching {
            val cfg = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2,
                false,
                0,
                false,
                0,
                false,
                0,
                true,
            )
                .setPreferredFrameDuration(10.0f)
                .setInputGainAllChannelsTo(0.0f)
                .setLimiterAllChannelsTo(
                    DynamicsProcessing.Limiter(
                        true,
                        dspActive,
                        0,
                        1.0f,
                        60.0f,
                        10.0f,
                        LIMITER_THRESHOLD_DB,
                        0.0f,
                    )
                )
                .build()
            newDp = DynamicsProcessing(0, sessionId, cfg)
        }

        equalizer = newEq
        bassBoost = newBass
        dynamicsProcessing = newDp

        val eq = newEq
        val range = eq?.let { runCatching { it.bandLevelRange }.getOrNull() }
        val minLevel = range?.getOrNull(0) ?: (-1500).toShort()
        val maxLevel = range?.getOrNull(1) ?: 1500.toShort()
        val bandCount = eq?.let { runCatching { it.numberOfBands.toInt() }.getOrDefault(0) } ?: 0

        val bands = (0 until bandCount).map { idx ->
            val shortIdx = idx.toShort()
            val savedLevel = prev.bands.getOrNull(idx)?.levelMb
            val desiredUiLevel = savedLevel?.coerceIn(minLevel, maxLevel)
                ?: runCatching { eq?.getBandLevel(shortIdx) }.getOrNull()
                ?: 0.toShort()

            if (dspActive && prev.isEnabled) {
                if (savedLevel != null) {
                    runCatching { eq?.setBandLevel(shortIdx, desiredUiLevel) }
                }
            } else {
                runCatching { eq?.setBandLevel(shortIdx, 0.toShort()) }
            }

            val centerHz = runCatching { (eq?.getCenterFreq(shortIdx) ?: 1000_000) / 1000 }.getOrDefault(1000)
            EqBand(index = shortIdx, centerFreqHz = centerHz, levelMb = desiredUiLevel)
        }

        val presetCount = eq?.let { runCatching { it.numberOfPresets.toInt() }.getOrDefault(0) } ?: 0
        val presets = (0 until presetCount).mapNotNull { p ->
            runCatching { eq?.getPresetName(p.toShort()) }.getOrNull()
        }

        val updatedState = prev.copy(
            isSupported = eq != null,
            audioSessionId = sessionId,
            minBandLevelMb = minLevel,
            maxBandLevelMb = maxLevel,
            bands = bands,
            presets = presets,
            selectedPresetIndex = prev.selectedPresetIndex?.takeIf { it in presets.indices },
            dynamicsSupported = newDp != null,
            bassBoostSupported = newBass?.strengthSupported == true,
            reverbSupported = true,
            autoHeadroomCompensationDb = computeHeadroomCompensationDb(
                isEqEnabled = prev.isEnabled,
                directBypass = prev.directBypassEnabled,
                bands = bands,
            ),
        )
        _state.value = updatedState
        syncFreeverbParams(updatedState)
        applyDynamicsAndBalance(updatedState)
        volumeDuckCallback?.invoke(computeFallbackLinearMultiplier(updatedState))
    }

    fun setDirectBypassEnabled(bypass: Boolean) {
        toggleTransitionJob?.cancel()
        val updated = synchronized(this) {
            val s = _state.value.copy(directBypassEnabled = bypass)
            val withHeadroom = s.copy(
                autoHeadroomCompensationDb = computeHeadroomCompensationDb(
                    isEqEnabled = s.isEnabled,
                    directBypass = bypass,
                    bands = s.bands,
                )
            )
            _state.value = withHeadroom
            applyAllDspEffectsLocked(withHeadroom)
            withHeadroom
        }
        volumeDuckCallback?.invoke(computeFallbackLinearMultiplier(updated))
    }

    fun setEnabled(enabled: Boolean) {
        toggleTransitionJob?.cancel()
        val current = _state.value
        if (current.directBypassEnabled) {
            _state.update {
                it.copy(
                    isEnabled = enabled,
                    autoHeadroomCompensationDb = 0f,
                )
            }
            return
        }

        toggleTransitionJob = mainScope.launch {
            val startState = _state.value
            val nextHeadroom = computeHeadroomCompensationDb(
                isEqEnabled = enabled,
                directBypass = startState.directBypassEnabled,
                bands = startState.bands,
            )
            val nextState = startState.copy(
                isEnabled = enabled,
                autoHeadroomCompensationDb = nextHeadroom,
            )
            _state.value = nextState

            // Apply headroom + hardcoded limiter before flipping hardware Equalizer so HAL gain never jumps
            synchronized(this@AudioEffectsManager) {
                applyDynamicsAndBalance(nextState)
                if (!enabled) {
                    val zero: Short = 0
                    nextState.bands.forEach { band ->
                        runCatching { equalizer?.setBandLevel(band.index, zero) }
                    }
                    runCatching {
                        bassBoost?.let { bb ->
                            if (bb.strengthSupported) bb.setStrength(zero)
                            bb.enabled = false
                        }
                    }
                    runCatching { equalizer?.enabled = false }
                } else {
                    runCatching { equalizer?.enabled = true }
                    nextState.bands.forEach { band ->
                        val clamped = band.levelMb.coerceIn(nextState.minBandLevelMb, nextState.maxBandLevelMb)
                        runCatching { equalizer?.setBandLevel(band.index, clamped) }
                    }
                    runCatching {
                        bassBoost?.let { bb ->
                            val strength = nextState.bassBoostStrength.coerceIn(0, 1000)
                            if (bb.strengthSupported) bb.setStrength(strength)
                            bb.enabled = strength > 0
                        }
                    }
                }
            }

            if (dynamicsProcessing == null) {
                val targetLinear = computeFallbackLinearMultiplier(nextState)
                val steps = 4
                for (i in 1..steps) {
                    val t = i / steps.toFloat()
                    volumeDuckCallback?.invoke(1.0f + (targetLinear - 1.0f) * t)
                    delay(10L)
                }
            }
            volumeDuckCallback?.invoke(computeFallbackLinearMultiplier(nextState))
        }
    }

    @Synchronized
    fun setPreampGainDb(gainDb: Float) {
        val clamped = gainDb.coerceIn(-12f, 6f)
        val updated = _state.value.copy(preampGainDb = clamped)
        _state.value = updated
        applyDynamicsAndBalance(updated)
        volumeDuckCallback?.invoke(computeFallbackLinearMultiplier(updated))
    }

    @Synchronized
    fun setChannelBalance(balance: Float) {
        val snapped = if (abs(balance) < 0.03f) 0f else balance.coerceIn(-1f, 1f)
        val updated = _state.value.copy(channelBalance = snapped)
        _state.value = updated
        applyDynamicsAndBalance(updated)
    }

    @Synchronized
    fun setReverbMix(mix: Float) {
        val clamped = mix.coerceIn(0f, 1f).let { if (it < 0.01f) 0f else it }
        val updated = _state.value.copy(reverbMix = clamped)
        _state.value = updated
        syncFreeverbParams(updated)
    }

    @Synchronized
    fun setReverbRoomSize(roomSize: Float) {
        val clamped = roomSize.coerceIn(0f, 1f)
        val updated = _state.value.copy(reverbRoomSize = clamped)
        _state.value = updated
        syncFreeverbParams(updated)
    }

    @Synchronized
    fun setReverbDamping(damping: Float) {
        val clamped = damping.coerceIn(0f, 1f)
        val updated = _state.value.copy(reverbDamping = clamped)
        _state.value = updated
        syncFreeverbParams(updated)
    }

    @Synchronized
    fun setReverbStereoWidth(width: Float) {
        val clamped = width.coerceIn(0f, 1f)
        val updated = _state.value.copy(reverbStereoWidth = clamped)
        _state.value = updated
        syncFreeverbParams(updated)
    }

    @Synchronized
    fun setPlaybackSpeed(speed: Float) {
        val clamped = ((speed * 100f).roundToInt() / 100f).coerceIn(0.50f, 1.50f)
        _state.update { it.copy(playbackSpeed = clamped) }
    }

    @Synchronized
    fun setBandLevel(bandIndex: Short, levelMb: Short) {
        val current = _state.value
        val clamped = levelMb.coerceIn(current.minBandLevelMb, current.maxBandLevelMb)
        if (!current.directBypassEnabled && current.isEnabled) {
            runCatching { equalizer?.setBandLevel(bandIndex, clamped) }
        }
        val updatedBands = current.bands.map { band ->
            if (band.index == bandIndex) band.copy(levelMb = clamped) else band
        }
        val updated = current.copy(
            bands = updatedBands,
            selectedPresetIndex = null,
            autoHeadroomCompensationDb = computeHeadroomCompensationDb(
                isEqEnabled = current.isEnabled,
                directBypass = current.directBypassEnabled,
                bands = updatedBands,
            ),
        )
        _state.value = updated
        applyDynamicsAndBalance(updated)
        volumeDuckCallback?.invoke(computeFallbackLinearMultiplier(updated))
    }

    @Synchronized
    fun applyPreset(presetIndex: Int) {
        val eq = equalizer ?: return
        val current = _state.value
        if (presetIndex !in current.presets.indices) return

        runCatching { eq.usePreset(presetIndex.toShort()) }
        val refreshedBands = current.bands.map { band ->
            val lvl = runCatching { eq.getBandLevel(band.index) }.getOrDefault(band.levelMb)
            if (current.directBypassEnabled || !current.isEnabled) {
                runCatching { eq.setBandLevel(band.index, 0.toShort()) }
            }
            band.copy(levelMb = lvl)
        }
        val updated = current.copy(
            bands = refreshedBands,
            selectedPresetIndex = presetIndex,
            autoHeadroomCompensationDb = computeHeadroomCompensationDb(
                isEqEnabled = current.isEnabled,
                directBypass = current.directBypassEnabled,
                bands = refreshedBands,
            ),
        )
        _state.value = updated
        applyDynamicsAndBalance(updated)
        volumeDuckCallback?.invoke(computeFallbackLinearMultiplier(updated))
    }

    @Synchronized
    fun setBassBoostStrength(strength: Short) {
        val clamped = strength.coerceIn(0, 1000)
        val current = _state.value
        val dspEqActive = !current.directBypassEnabled && current.isEnabled
        runCatching {
            bassBoost?.let { bb ->
                if (dspEqActive) {
                    bb.enabled = clamped > 0
                    if (bb.strengthSupported) bb.setStrength(clamped)
                } else {
                    if (bb.strengthSupported) bb.setStrength(0)
                    bb.enabled = false
                }
            }
        }
        _state.update { it.copy(bassBoostStrength = clamped) }
    }

    @Synchronized
    fun resetFlat() {
        val current = _state.value
        val zero: Short = 0
        val resetBands = current.bands.map { band ->
            runCatching { equalizer?.setBandLevel(band.index, zero) }
            band.copy(levelMb = zero)
        }
        runCatching {
            bassBoost?.let { bb ->
                if (bb.strengthSupported) bb.setStrength(zero)
                bb.enabled = false
            }
        }
        val updated = current.copy(
            bands = resetBands,
            selectedPresetIndex = null,
            bassBoostStrength = zero,
            preampGainDb = 0f,
            autoHeadroomCompensationDb = 0f,
            channelBalance = 0f,
        )
        _state.value = updated
        applyDynamicsAndBalance(updated)
        volumeDuckCallback?.invoke(computeFallbackLinearMultiplier(updated))
    }

    @Synchronized
    fun release() {
        toggleTransitionJob?.cancel()
        volumeDuckCallback?.invoke(1.0f)
        releaseEffectsOnly()
        _state.update {
            it.copy(
                audioSessionId = 0,
                isSupported = false,
                dynamicsSupported = false,
                bassBoostSupported = false,
                reverbSupported = true,
            )
        }
    }

    private fun applyAllDspEffectsLocked(s: EqState) {
        val dspActive = !s.directBypassEnabled
        runCatching {
            equalizer?.let { eq ->
                if (dspActive && s.isEnabled) {
                    eq.enabled = true
                    s.bands.forEach { band ->
                        val clamped = band.levelMb.coerceIn(s.minBandLevelMb, s.maxBandLevelMb)
                        eq.setBandLevel(band.index, clamped)
                    }
                } else {
                    s.bands.forEach { band -> eq.setBandLevel(band.index, 0.toShort()) }
                    eq.enabled = false
                }
            }
        }
        runCatching {
            bassBoost?.let { bb ->
                if (dspActive && s.isEnabled && s.bassBoostStrength > 0) {
                    if (bb.strengthSupported) bb.setStrength(s.bassBoostStrength)
                    bb.enabled = true
                } else {
                    if (bb.strengthSupported) bb.setStrength(0)
                    bb.enabled = false
                }
            }
        }
        applyDynamicsAndBalance(s)
        syncFreeverbParams(s)
    }

    private fun syncFreeverbParams(s: EqState) {
        liveFreeverbParams = FreeverbParams(
            directBypass = s.directBypassEnabled,
            wetMix = s.reverbMix.coerceIn(0f, 1f),
            roomSize = s.reverbRoomSize.coerceIn(0f, 1f),
            damping = s.reverbDamping.coerceIn(0f, 1f),
            stereoWidth = s.reverbStereoWidth.coerceIn(0f, 1f),
        )
    }

    private fun applyDynamicsAndBalance(s: EqState) {
        val dp = dynamicsProcessing ?: return
        val bypass = s.directBypassEnabled
        val masterGainDb = if (bypass) {
            0f
        } else {
            (s.preampGainDb + s.autoHeadroomCompensationDb).coerceIn(-24f, 6f)
        }

        val bal = if (bypass) 0f else s.channelBalance.coerceIn(-1f, 1f)
        val leftAttenDb = if (bal > 0.01f) {
            val ratio = (1f - bal).coerceIn(0f, 1f)
            if (ratio <= 0.01f) -72f else (20f * log10(ratio)).coerceAtLeast(-72f)
        } else {
            0f
        }
        val rightAttenDb = if (bal < -0.01f) {
            val ratio = (1f + bal).coerceIn(0f, 1f)
            if (ratio <= 0.01f) -72f else (20f * log10(ratio)).coerceAtLeast(-72f)
        } else {
            0f
        }

        // Anti-Clipping Limiter is hardcoded ON whenever audio processing (non-bypass) is active
        val shouldEnableDp = !bypass

        runCatching {
            dp.setInputGainbyChannel(0, (masterGainDb + leftAttenDb).coerceIn(-72f, 6f))
            dp.setInputGainbyChannel(1, (masterGainDb + rightAttenDb).coerceIn(-72f, 6f))
            dp.setLimiterAllChannelsTo(
                DynamicsProcessing.Limiter(
                    true,
                    !bypass,
                    0,
                    1.0f,
                    60.0f,
                    10.0f,
                    LIMITER_THRESHOLD_DB,
                    0.0f,
                )
            )
            dp.enabled = shouldEnableDp
        }
    }

    private fun computeHeadroomCompensationDb(
        isEqEnabled: Boolean,
        directBypass: Boolean,
        bands: List<EqBand>,
    ): Float {
        if (directBypass || !isEqEnabled || bands.isEmpty()) return 0f
        val maxBoostMb = bands.maxOfOrNull { it.levelMb.toInt() }?.coerceAtLeast(0) ?: 0
        return -(maxBoostMb / 100f)
    }

    private fun computeFallbackLinearMultiplier(s: EqState): Float {
        if (s.directBypassEnabled || dynamicsProcessing != null) return 1.0f
        val totalDb = (s.preampGainDb + s.autoHeadroomCompensationDb).coerceIn(-24f, 0f)
        return 10f.pow(totalDb / 20f).coerceIn(0.06f, 1.0f)
    }

    private fun releaseEffectsOnly() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { dynamicsProcessing?.release() }
        equalizer = null
        bassBoost = null
        dynamicsProcessing = null
    }

    companion object {
        private const val LIMITER_THRESHOLD_DB = -0.5f

        @Volatile
        private var instance: AudioEffectsManager? = null

        fun getInstance(@Suppress("UNUSED_PARAMETER") context: Context): AudioEffectsManager {
            return instance ?: synchronized(this) {
                instance ?: AudioEffectsManager().also { instance = it }
            }
        }

        fun isIgnoringBatteryOptimizations(context: Context): Boolean {
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            return powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
        }

        fun createIgnoreBatteryOptimizationsIntent(context: Context): Intent {
            return Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:${context.packageName}")
                if (context !is android.app.Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
        }

        fun requestIgnoreBatteryOptimizations(context: Context): Boolean {
            if (isIgnoringBatteryOptimizations(context)) return true
            return runCatching {
                context.startActivity(createIgnoreBatteryOptimizationsIntent(context))
                true
            }.getOrElse {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                            if (context !is android.app.Activity) {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                        }
                    )
                    true
                }.getOrDefault(false)
            }
        }
    }
}
