package com.example.playback

import android.content.Context
import android.content.Intent
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.EnvironmentalReverb
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.util.UnstableApi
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
    val limiterEnabled: Boolean = true,
    val dynamicsSupported: Boolean = false,
    val bassBoostSupported: Boolean = false,
    val bassBoostStrength: Short = 0,
    val stereoExpandSupported: Boolean = false,
    val stereoExpandStrength: Float = 0f,
    val channelBalance: Float = 0f,
    val reverbSupported: Boolean = false,
    val reverbMix: Float = 0f,
    val reverbDecaySec: Float = 1.5f,
    val reverbDiffusion: Float = 0.70f,
    val reverbWarmth: Float = 0.50f,
    val playbackSpeed: Float = 1.0f,
)

@OptIn(UnstableApi::class)
@Suppress("DEPRECATION")
class AudioEffectsManager private constructor() {

    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var environmentalReverb: EnvironmentalReverb? = null
    private var dynamicsProcessing: DynamicsProcessing? = null

    private var toggleTransitionJob: Job? = null
    private var volumeDuckCallback: ((Float) -> Unit)? = null
    private var auxEffectCallback: ((AuxEffectInfo) -> Unit)? = null

    private val _state = MutableStateFlow(EqState())
    val state: StateFlow<EqState> = _state.asStateFlow()

    fun setVolumeDuckCallback(callback: ((Float) -> Unit)?) {
        volumeDuckCallback = callback
        if (callback != null) {
            callback(computeFallbackLinearMultiplier(_state.value))
        }
    }

    fun setAuxEffectCallback(callback: ((AuxEffectInfo) -> Unit)?) {
        auxEffectCallback = callback
        if (callback != null) {
            callback(buildCurrentAuxEffectInfo(_state.value))
        }
    }

    private fun buildCurrentAuxEffectInfo(s: EqState): AuxEffectInfo {
        val reverb = environmentalReverb
        val activeMix = if (s.directBypassEnabled) 0f else s.reverbMix.coerceIn(0f, 1f)
        return if (reverb != null && activeMix > 0.005f) {
            AuxEffectInfo(reverb.id, activeMix)
        } else {
            AuxEffectInfo(AuxEffectInfo.NO_AUX_EFFECT_ID, 0f)
        }
    }

    @Synchronized
    fun attachToAudioSession(sessionId: Int) {
        if (sessionId == 0) return
        if (_state.value.audioSessionId == sessionId && equalizer != null) {
            auxEffectCallback?.invoke(buildCurrentAuxEffectInfo(_state.value))
            return
        }

        val prev = _state.value
        releaseEffectsOnly()

        var newEq: Equalizer? = null
        var newBass: BassBoost? = null
        var newVirt: Virtualizer? = null
        var newReverb: EnvironmentalReverb? = null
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
            newVirt = Virtualizer(0, sessionId).apply {
                val activeVirt = if (dspActive) (prev.stereoExpandStrength.coerceIn(0f, 1f) * 1000f).roundToInt().toShort() else 0
                if (strengthSupported) {
                    setStrength(activeVirt)
                }
                enabled = dspActive && activeVirt > 0
            }
        }

        newReverb = runCatching {
            EnvironmentalReverb(0, sessionId)
        }.getOrNull() ?: runCatching {
            EnvironmentalReverb(0, 0)
        }.getOrNull()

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
                        dspActive && prev.limiterEnabled,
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
        virtualizer = newVirt
        environmentalReverb = newReverb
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
            stereoExpandSupported = newVirt?.strengthSupported == true,
            reverbSupported = newReverb != null,
            autoHeadroomCompensationDb = computeHeadroomCompensationDb(
                isEqEnabled = prev.isEnabled,
                directBypass = prev.directBypassEnabled,
                bands = bands,
            ),
        )
        _state.value = updatedState

        applyDynamicsAndBalance(updatedState)
        applyEnvironmentalReverbParameters(updatedState)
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

            // Apply headroom + limiter first before flipping hardware Equalizer so HAL gain never spikes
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

            // Smoothly blend fallback linear gain if DynamicsProcessing isn't available on the HAL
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
    fun setLimiterEnabled(enabled: Boolean) {
        val updated = _state.value.copy(limiterEnabled = enabled)
        _state.value = updated
        applyDynamicsAndBalance(updated)
    }

    @Synchronized
    fun setStereoExpand(strength: Float) {
        val clamped = strength.coerceIn(0f, 1f)
        val updated = _state.value.copy(stereoExpandStrength = clamped)
        _state.value = updated
        applyStereoExpandLocked(updated)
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
        applyEnvironmentalReverbParameters(updated)
    }

    @Synchronized
    fun setReverbDecaySec(decaySec: Float) {
        val clamped = decaySec.coerceIn(0.1f, 6.0f)
        val updated = _state.value.copy(reverbDecaySec = clamped)
        _state.value = updated
        applyEnvironmentalReverbParameters(updated)
    }

    @Synchronized
    fun setReverbDiffusion(diffusion: Float) {
        val clamped = diffusion.coerceIn(0f, 1f)
        val updated = _state.value.copy(reverbDiffusion = clamped)
        _state.value = updated
        applyEnvironmentalReverbParameters(updated)
    }

    @Synchronized
    fun setReverbWarmth(warmth: Float) {
        val clamped = warmth.coerceIn(0f, 1f)
        val updated = _state.value.copy(reverbWarmth = clamped)
        _state.value = updated
        applyEnvironmentalReverbParameters(updated)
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
            stereoExpandStrength = 0f,
        )
        _state.value = updated
        applyStereoExpandLocked(updated)
        applyDynamicsAndBalance(updated)
        volumeDuckCallback?.invoke(computeFallbackLinearMultiplier(updated))
    }

    @Synchronized
    fun release() {
        toggleTransitionJob?.cancel()
        volumeDuckCallback?.invoke(1.0f)
        auxEffectCallback?.invoke(AuxEffectInfo(AuxEffectInfo.NO_AUX_EFFECT_ID, 0f))
        releaseEffectsOnly()
        _state.update {
            it.copy(
                audioSessionId = 0,
                isSupported = false,
                dynamicsSupported = false,
                bassBoostSupported = false,
                stereoExpandSupported = false,
                reverbSupported = false,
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
        applyStereoExpandLocked(s)
        applyDynamicsAndBalance(s)
        applyEnvironmentalReverbParameters(s)
    }

    private fun applyStereoExpandLocked(s: EqState) {
        val activeVirt = if (!s.directBypassEnabled) {
            (s.stereoExpandStrength.coerceIn(0f, 1f) * 1000f).roundToInt().toShort().coerceIn(0, 1000)
        } else {
            0.toShort()
        }
        runCatching {
            virtualizer?.let { virt ->
                if (virt.strengthSupported) {
                    virt.setStrength(activeVirt)
                }
                virt.enabled = activeVirt > 0
            }
        }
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

        val shouldEnableDp = !bypass && (
            s.isEnabled ||
                s.limiterEnabled ||
                abs(s.preampGainDb) > 0.05f ||
                abs(bal) > 0.01f
            )

        runCatching {
            dp.setInputGainbyChannel(0, (masterGainDb + leftAttenDb).coerceIn(-72f, 6f))
            dp.setInputGainbyChannel(1, (masterGainDb + rightAttenDb).coerceIn(-72f, 6f))
            dp.setLimiterAllChannelsTo(
                DynamicsProcessing.Limiter(
                    true,
                    !bypass && s.limiterEnabled,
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

    private fun applyEnvironmentalReverbParameters(s: EqState) {
        val reverb = environmentalReverb
        val activeMix = if (s.directBypassEnabled) 0f else s.reverbMix.coerceIn(0f, 1f)
        if (reverb == null || activeMix <= 0.005f) {
            runCatching { reverb?.enabled = false }
            auxEffectCallback?.invoke(AuxEffectInfo(AuxEffectInfo.NO_AUX_EFFECT_ID, 0f))
            return
        }

        runCatching {
            reverb.decayTime = (s.reverbDecaySec.coerceIn(0.1f, 6.0f) * 1000f)
                .roundToInt()
                .coerceIn(100, 20_000)
            val diffPermille = (s.reverbDiffusion.coerceIn(0f, 1f) * 1000f)
                .roundToInt()
                .toShort()
                .coerceIn(0, 1000)
            reverb.diffusion = diffPermille
            reverb.density = diffPermille
            reverb.roomLevel = lerpShort(-2400, 0, activeMix)
            reverb.reverbLevel = lerpShort(-1800, 200, activeMix)
            val warmth = s.reverbWarmth.coerceIn(0f, 1f)
            reverb.roomHFLevel = lerpShort(0, -3500, warmth)
            reverb.decayHFRatio = lerpShort(1000, 200, warmth)
            reverb.enabled = true
            auxEffectCallback?.invoke(AuxEffectInfo(reverb.id, activeMix))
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

    private fun lerpShort(start: Int, end: Int, t: Float): Short {
        val clamped = t.coerceIn(0f, 1f)
        return (start + (end - start) * clamped).roundToInt().toShort()
    }

    private fun releaseEffectsOnly() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        runCatching { environmentalReverb?.release() }
        runCatching { dynamicsProcessing?.release() }
        equalizer = null
        bassBoost = null
        virtualizer = null
        environmentalReverb = null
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
