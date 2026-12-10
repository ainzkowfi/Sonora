package com.example.playback

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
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
data class EqPresetDefinition(
    val name: String,
    val levelsMb: ShortArray,
)

@Immutable
data class EqState(
    val isEnabled: Boolean = false,
    val directBypassEnabled: Boolean = false,
    val isSupported: Boolean = false,
    val audioSessionId: Int = 0,
    val minBandLevelMb: Short = -1200,
    val maxBandLevelMb: Short = 1200,
    val bands: List<EqBand> = emptyList(),
    val presets: List<String> = emptyList(),
    val selectedPresetIndex: Int? = 0,
    val preampGainDb: Float = 0f,
    val bassToneDb: Float = 0f,
    val trebleToneDb: Float = 0f,
    val autoHeadroomCompensationDb: Float = 0f,
    val dynamicsSupported: Boolean = false,
    val reverbSupported: Boolean = true,
    val channelBalance: Float = 0f,
    val reverbMix: Float = 0f,
    val reverbRoomSize: Float = 0.55f,
    val reverbDamping: Float = 0.45f,
    val reverbStereoWidth: Float = 0.85f,
    val playbackSpeed: Float = 1.0f,
)

class AudioEffectsManager private constructor(appContext: Context) {

    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var equalizer: Equalizer? = null
    private var dynamicsProcessing: DynamicsProcessing? = null
    private var preEqSupported: Boolean = false
    private var postEqSupported: Boolean = false
    private var savedBandLevelsMb: List<Short> = loadSavedBandLevels(KEY_BAND_LEVELS)
    private var customBandLevelsMb: List<Short> = loadSavedBandLevels(KEY_CUSTOM_BAND_LEVELS)

    private var toggleTransitionJob: Job? = null
    private var volumeDuckCallback: ((Float) -> Unit)? = null
    private var currentVolumeMultiplier: Float = 1.0f

    private val _state = MutableStateFlow(loadInitialEqState())
    val state: StateFlow<EqState> = _state.asStateFlow()

    @Volatile
    private var liveFreeverbParams: FreeverbParams = FreeverbParams(
        directBypass = _state.value.directBypassEnabled,
        wetMix = _state.value.reverbMix,
        roomSize = _state.value.reverbRoomSize,
        damping = _state.value.reverbDamping,
        stereoWidth = _state.value.reverbStereoWidth,
    )

    fun currentFreeverbParams(): FreeverbParams = liveFreeverbParams

    fun setVolumeDuckCallback(callback: ((Float) -> Unit)?) {
        volumeDuckCallback = callback
        if (callback != null) {
            val target = computeTargetVolumeMultiplier(_state.value)
            currentVolumeMultiplier = target
            callback(target)
        }
    }

    private fun dispatchVolumeMultiplier(multiplier: Float) {
        val clamped = multiplier.coerceIn(0f, 1f)
        currentVolumeMultiplier = clamped
        volumeDuckCallback?.invoke(clamped)
    }

    @Synchronized
    fun attachToAudioSession(sessionId: Int) {
        if (sessionId == 0) return
        if (_state.value.audioSessionId == sessionId && (dynamicsProcessing != null || equalizer != null)) {
            return
        }

        val prev = _state.value
        releaseEffectsOnly()

        var newEq: Equalizer? = null
        var newDp: DynamicsProcessing? = null
        var hasPreEq = false
        var hasPostEq = false

        val dspActive = !prev.directBypassEnabled

        // Tier 1: DynamicsProcessing with 10-band PreEq (31Hz..16kHz) + 4-band PostEq + Limiter
        runCatching {
            val preEq = buildPreEqConfig(enabled = dspActive && prev.isEnabled)
            val postEq = buildPostEqConfig(enabled = dspActive)
            val cfg = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2,
                true,
                TEN_BAND_COUNT,
                false,
                0,
                true,
                POST_EQ_BAND_COUNT,
                true,
            )
                .setPreferredFrameDuration(10.0f)
                .setInputGainAllChannelsTo(0.0f)
                .setPreEqAllChannelsTo(preEq)
                .setPostEqAllChannelsTo(postEq)
                .setLimiterAllChannelsTo(createAntiClippingLimiter(dspActive))
                .build()
            newDp = DynamicsProcessing(0, sessionId, cfg)
            hasPreEq = true
            hasPostEq = true
        }.onFailure {
            // Tier 2: 10-band PreEq + Limiter (omitting PostEq if HAL band budget is tight)
            runCatching {
                val preEq = buildPreEqConfig(enabled = dspActive && prev.isEnabled)
                val cfg = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    2,
                    true,
                    TEN_BAND_COUNT,
                    false,
                    0,
                    false,
                    0,
                    true,
                )
                    .setPreferredFrameDuration(10.0f)
                    .setInputGainAllChannelsTo(0.0f)
                    .setPreEqAllChannelsTo(preEq)
                    .setLimiterAllChannelsTo(createAntiClippingLimiter(dspActive))
                    .build()
                newDp = DynamicsProcessing(0, sessionId, cfg)
                hasPreEq = true
                hasPostEq = false
            }.onFailure {
                // Tier 3: PostEq + Limiter + legacy OS Equalizer fallback
                runCatching {
                    val postEq = buildPostEqConfig(enabled = dspActive)
                    val cfg = DynamicsProcessing.Config.Builder(
                        DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                        2,
                        false,
                        0,
                        false,
                        0,
                        true,
                        POST_EQ_BAND_COUNT,
                        true,
                    )
                        .setPreferredFrameDuration(10.0f)
                        .setInputGainAllChannelsTo(0.0f)
                        .setPostEqAllChannelsTo(postEq)
                        .setLimiterAllChannelsTo(createAntiClippingLimiter(dspActive))
                        .build()
                    newDp = DynamicsProcessing(0, sessionId, cfg)
                    hasPostEq = true
                }.onFailure {
                    // Tier 4: Limiter-only DynamicsProcessing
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
                            .setLimiterAllChannelsTo(createAntiClippingLimiter(dspActive))
                            .build()
                        newDp = DynamicsProcessing(0, sessionId, cfg)
                    }
                }
            }
        }

        // Only attach OS 5-band Equalizer when 10-band DynamicsProcessing PreEq is unavailable
        if (!hasPreEq) {
            runCatching {
                newEq = Equalizer(0, sessionId).apply {
                    enabled = dspActive && prev.isEnabled
                }
            }
        }

        equalizer = newEq
        dynamicsProcessing = newDp
        preEqSupported = hasPreEq
        postEqSupported = hasPostEq

        val bands = normalizeTenBands(prev.bands.map { it.levelMb })
        val updatedState = prev.copy(
            isSupported = hasPreEq || newDp != null || newEq != null,
            audioSessionId = sessionId,
            minBandLevelMb = MIN_BAND_LEVEL_MB,
            maxBandLevelMb = MAX_BAND_LEVEL_MB,
            bands = bands,
            presets = PRESET_NAMES,
            selectedPresetIndex = prev.selectedPresetIndex?.takeIf { it in EQ_PRESETS.indices } ?: 0,
            dynamicsSupported = newDp != null,
            reverbSupported = true,
            autoHeadroomCompensationDb = computeHeadroomCompensationDb(
                isEqEnabled = prev.isEnabled,
                directBypass = prev.directBypassEnabled,
                bands = bands,
                bassToneDb = prev.bassToneDb,
                trebleToneDb = prev.trebleToneDb,
            ),
        )
        _state.value = updatedState
        applyAllDspEffectsLocked(updatedState)
        dispatchVolumeMultiplier(computeTargetVolumeMultiplier(updatedState))
    }

    fun setDirectBypassEnabled(bypass: Boolean) {
        toggleTransitionJob?.cancel()
        val prevState = _state.value
        val nextState = synchronized(this) {
            val s = prevState.copy(directBypassEnabled = bypass)
            val withHeadroom = s.copy(
                autoHeadroomCompensationDb = computeHeadroomCompensationDb(
                    isEqEnabled = s.isEnabled,
                    directBypass = bypass,
                    bands = s.bands,
                    bassToneDb = s.bassToneDb,
                    trebleToneDb = s.trebleToneDb,
                )
            )
            _state.value = withHeadroom
            syncFreeverbParams(withHeadroom)
            persistEqState(withHeadroom)
            withHeadroom
        }

        toggleTransitionJob = mainScope.launch {
            val startVolume = currentVolumeMultiplier
            val targetVolume = computeTargetVolumeMultiplier(nextState)
            val steps = BYPASS_RAMP_STEPS
            val stepMs = BYPASS_RAMP_STEP_MS

            if (bypass) {
                val startMasterDb = (prevState.preampGainDb + prevState.autoHeadroomCompensationDb).coerceIn(-24f, 6f)
                val midpoint = steps / 2
                var hardwareDisabled = false

                for (step in 1..steps) {
                    val norm = step / steps.toFloat()
                    val ease = (1f - cos(norm * PI.toFloat())) * 0.5f
                    dispatchVolumeMultiplier(startVolume + (targetVolume - startVolume) * ease)

                    if (step < midpoint) {
                        val fadeOut = 1f - (step / midpoint.toFloat())
                        synchronized(this@AudioEffectsManager) {
                            applyRampedHardwareStateLocked(
                                s = prevState,
                                scale = fadeOut,
                                masterGainDb = startMasterDb * fadeOut,
                            )
                        }
                    } else if (!hardwareDisabled) {
                        hardwareDisabled = true
                        synchronized(this@AudioEffectsManager) {
                            applyAllDspEffectsLocked(nextState)
                        }
                    }
                    delay(stepMs)
                }
            } else {
                synchronized(this@AudioEffectsManager) {
                    prepareHardwareForDspEngageLocked(nextState)
                }

                val targetMasterDb = (nextState.preampGainDb + nextState.autoHeadroomCompensationDb).coerceIn(-24f, 6f)
                for (step in 1..steps) {
                    val norm = step / steps.toFloat()
                    val ease = (1f - cos(norm * PI.toFloat())) * 0.5f
                    dispatchVolumeMultiplier(startVolume + (targetVolume - startVolume) * ease)
                    synchronized(this@AudioEffectsManager) {
                        applyRampedHardwareStateLocked(
                            s = nextState,
                            scale = ease,
                            masterGainDb = targetMasterDb * ease,
                        )
                    }
                    delay(stepMs)
                }
            }

            synchronized(this@AudioEffectsManager) {
                applyAllDspEffectsLocked(_state.value)
            }
            dispatchVolumeMultiplier(computeTargetVolumeMultiplier(_state.value))
        }
    }

    fun setEnabled(enabled: Boolean) {
        toggleTransitionJob?.cancel()
        val current = _state.value
        if (current.directBypassEnabled) {
            _state.update {
                it.copy(
                    isEnabled = enabled,
                    autoHeadroomCompensationDb = 0f,
                ).also(::persistEqState)
            }
            return
        }

        toggleTransitionJob = mainScope.launch {
            val startState = _state.value
            val nextHeadroom = computeHeadroomCompensationDb(
                isEqEnabled = enabled,
                directBypass = startState.directBypassEnabled,
                bands = startState.bands,
                bassToneDb = startState.bassToneDb,
                trebleToneDb = startState.trebleToneDb,
            )
            val nextState = startState.copy(
                isEnabled = enabled,
                autoHeadroomCompensationDb = nextHeadroom,
            )
            _state.value = nextState
            persistEqState(nextState)

            synchronized(this@AudioEffectsManager) {
                applyAllDspEffectsLocked(nextState)
            }

            if (dynamicsProcessing == null) {
                val startLinear = currentVolumeMultiplier
                val targetLinear = computeTargetVolumeMultiplier(nextState)
                val steps = 4
                for (i in 1..steps) {
                    val t = i / steps.toFloat()
                    dispatchVolumeMultiplier(startLinear + (targetLinear - startLinear) * t)
                    delay(10L)
                }
            }
            dispatchVolumeMultiplier(computeTargetVolumeMultiplier(nextState))
        }
    }

    @Synchronized
    fun setPreampGainDb(gainDb: Float) {
        val clamped = gainDb.coerceIn(-12f, 6f)
        val updated = _state.value.copy(preampGainDb = clamped)
        _state.value = updated
        applyDynamicsToneAndBalance(updated)
        dispatchVolumeMultiplier(computeTargetVolumeMultiplier(updated))
        persistEqState(updated)
    }

    @Synchronized
    fun setBassToneDb(gainDb: Float) {
        val snapped = if (abs(gainDb) < 0.25f) 0f else gainDb.coerceIn(-12f, 12f)
        val current = _state.value
        val updated = current.copy(
            bassToneDb = snapped,
            autoHeadroomCompensationDb = computeHeadroomCompensationDb(
                isEqEnabled = current.isEnabled,
                directBypass = current.directBypassEnabled,
                bands = current.bands,
                bassToneDb = snapped,
                trebleToneDb = current.trebleToneDb,
            ),
        )
        _state.value = updated
        applyAllDspEffectsLocked(updated)
        dispatchVolumeMultiplier(computeTargetVolumeMultiplier(updated))
        persistEqState(updated)
    }

    @Synchronized
    fun setTrebleToneDb(gainDb: Float) {
        val snapped = if (abs(gainDb) < 0.25f) 0f else gainDb.coerceIn(-12f, 12f)
        val current = _state.value
        val updated = current.copy(
            trebleToneDb = snapped,
            autoHeadroomCompensationDb = computeHeadroomCompensationDb(
                isEqEnabled = current.isEnabled,
                directBypass = current.directBypassEnabled,
                bands = current.bands,
                bassToneDb = current.bassToneDb,
                trebleToneDb = snapped,
            ),
        )
        _state.value = updated
        applyAllDspEffectsLocked(updated)
        dispatchVolumeMultiplier(computeTargetVolumeMultiplier(updated))
        persistEqState(updated)
    }

    @Synchronized
    fun setChannelBalance(balance: Float) {
        val snapped = if (abs(balance) < 0.03f) 0f else balance.coerceIn(-1f, 1f)
        val updated = _state.value.copy(channelBalance = snapped)
        _state.value = updated
        applyDynamicsToneAndBalance(updated)
        persistEqState(updated)
    }

    @Synchronized
    fun setReverbMix(mix: Float) {
        val clamped = mix.coerceIn(0f, 1f).let { if (it < 0.01f) 0f else it }
        val updated = _state.value.copy(reverbMix = clamped)
        _state.value = updated
        syncFreeverbParams(updated)
        persistEqState(updated)
    }

    @Synchronized
    fun setReverbRoomSize(roomSize: Float) {
        val clamped = roomSize.coerceIn(0f, 1f)
        val updated = _state.value.copy(reverbRoomSize = clamped)
        _state.value = updated
        syncFreeverbParams(updated)
        persistEqState(updated)
    }

    @Synchronized
    fun setReverbDamping(damping: Float) {
        val clamped = damping.coerceIn(0f, 1f)
        val updated = _state.value.copy(reverbDamping = clamped)
        _state.value = updated
        syncFreeverbParams(updated)
        persistEqState(updated)
    }

    @Synchronized
    fun setReverbStereoWidth(width: Float) {
        val clamped = width.coerceIn(0f, 1f)
        val updated = _state.value.copy(reverbStereoWidth = clamped)
        _state.value = updated
        syncFreeverbParams(updated)
        persistEqState(updated)
    }

    @Synchronized
    fun setPlaybackSpeed(speed: Float) {
        val clamped = ((speed * 100f).roundToInt() / 100f).coerceIn(0.50f, 1.50f)
        _state.update { it.copy(playbackSpeed = clamped).also(::persistEqState) }
    }

    @Synchronized
    fun setBandLevel(bandIndex: Short, levelMb: Short) {
        val current = _state.value
        val clamped = levelMb.coerceIn(current.minBandLevelMb, current.maxBandLevelMb)
        val updatedBands = current.bands.map { band ->
            if (band.index == bandIndex) band.copy(levelMb = clamped) else band
        }
        customBandLevelsMb = updatedBands.map { it.levelMb }
        val updated = current.copy(
            bands = updatedBands,
            selectedPresetIndex = CUSTOM_PRESET_INDEX,
            autoHeadroomCompensationDb = computeHeadroomCompensationDb(
                isEqEnabled = current.isEnabled,
                directBypass = current.directBypassEnabled,
                bands = updatedBands,
                bassToneDb = current.bassToneDb,
                trebleToneDb = current.trebleToneDb,
            ),
        )
        _state.value = updated
        applyAllDspEffectsLocked(updated)
        dispatchVolumeMultiplier(computeTargetVolumeMultiplier(updated))
        persistEqState(updated)
    }

    @Synchronized
    fun applyPreset(presetIndex: Int) {
        val current = _state.value
        if (presetIndex !in EQ_PRESETS.indices) return

        val targetLevels: List<Short> = if (presetIndex == CUSTOM_PRESET_INDEX) {
            if (customBandLevelsMb.size == TEN_BAND_COUNT) {
                customBandLevelsMb
            } else {
                List(TEN_BAND_COUNT) { 0.toShort() }
            }
        } else {
            EQ_PRESETS[presetIndex].levelsMb.toList()
        }

        val updatedBands = normalizeTenBands(targetLevels)
        val updated = current.copy(
            bands = updatedBands,
            selectedPresetIndex = presetIndex,
            autoHeadroomCompensationDb = computeHeadroomCompensationDb(
                isEqEnabled = current.isEnabled,
                directBypass = current.directBypassEnabled,
                bands = updatedBands,
                bassToneDb = current.bassToneDb,
                trebleToneDb = current.trebleToneDb,
            ),
        )
        _state.value = updated
        applyAllDspEffectsLocked(updated)
        dispatchVolumeMultiplier(computeTargetVolumeMultiplier(updated))
        persistEqState(updated)
    }

    @Synchronized
    fun resetFlat() {
        val current = _state.value
        val resetBands = List(TEN_BAND_COUNT) { idx ->
            EqBand(index = idx.toShort(), centerFreqHz = TEN_BAND_CENTERS_HZ[idx], levelMb = 0.toShort())
        }
        val updated = current.copy(
            bands = resetBands,
            selectedPresetIndex = 0, // "Flat"
            preampGainDb = 0f,
            bassToneDb = 0f,
            trebleToneDb = 0f,
            autoHeadroomCompensationDb = 0f,
            channelBalance = 0f,
        )
        _state.value = updated
        applyAllDspEffectsLocked(updated)
        dispatchVolumeMultiplier(computeTargetVolumeMultiplier(updated))
        persistEqState(updated)
    }

    @Synchronized
    fun release() {
        toggleTransitionJob?.cancel()
        dispatchVolumeMultiplier(1.0f)
        releaseEffectsOnly()
        _state.update {
            it.copy(
                audioSessionId = 0,
                isSupported = false,
                dynamicsSupported = false,
                reverbSupported = true,
            )
        }
    }

    private fun prepareHardwareForDspEngageLocked(s: EqState) {
        runCatching {
            dynamicsProcessing?.let { dp ->
                dp.setInputGainAllChannelsTo(0f)
                dp.setLimiterAllChannelsTo(createAntiClippingLimiter(enabled = true))
                applyPreEqToDpLocked(
                    dp = dp,
                    bands = s.bands,
                    bassDb = 0f,
                    trebleDb = 0f,
                    includeFallbackTone = !postEqSupported,
                    enabled = s.isEnabled,
                    scale = 0f,
                )
                applyPostEqToDpLocked(dp, bassDb = 0f, trebleDb = 0f, enabled = true)
                dp.enabled = true
            }
        }
        runCatching {
            equalizer?.let { eq ->
                val count = runCatching { eq.numberOfBands.toInt() }.getOrDefault(0)
                for (i in 0 until count) {
                    eq.setBandLevel(i.toShort(), 0.toShort())
                }
                val hasFallbackTone = !postEqSupported && (abs(s.bassToneDb) > 0.05f || abs(s.trebleToneDb) > 0.05f)
                eq.enabled = s.isEnabled || hasFallbackTone
            }
        }
    }

    private fun applyRampedHardwareStateLocked(
        s: EqState,
        scale: Float,
        masterGainDb: Float,
    ) {
        val clampedScale = scale.coerceIn(0f, 1f)
        val hasFallbackTone = !postEqSupported && (abs(s.bassToneDb) > 0.05f || abs(s.trebleToneDb) > 0.05f)

        runCatching {
            equalizer?.let { eq ->
                if (!preEqSupported && (s.isEnabled || hasFallbackTone)) {
                    applyTenBandsToHardwareEqLocked(
                        eq = eq,
                        bands = s.bands,
                        isEqEnabled = s.isEnabled,
                        bassToneDb = s.bassToneDb * clampedScale,
                        trebleToneDb = s.trebleToneDb * clampedScale,
                        includeFallbackTone = !postEqSupported,
                        scale = clampedScale,
                    )
                }
            }
        }

        runCatching {
            dynamicsProcessing?.let { dp ->
                val bal = s.channelBalance.coerceIn(-1f, 1f) * clampedScale
                val (leftAttenDb, rightAttenDb) = computeBalanceAttenuationDb(bal)
                dp.setInputGainbyChannel(0, (masterGainDb + leftAttenDb).coerceIn(-72f, 6f))
                dp.setInputGainbyChannel(1, (masterGainDb + rightAttenDb).coerceIn(-72f, 6f))
                applyPreEqToDpLocked(
                    dp = dp,
                    bands = s.bands,
                    bassDb = s.bassToneDb * clampedScale,
                    trebleDb = s.trebleToneDb * clampedScale,
                    includeFallbackTone = !postEqSupported,
                    enabled = s.isEnabled || hasFallbackTone,
                    scale = clampedScale,
                )
                applyPostEqToDpLocked(
                    dp = dp,
                    bassDb = s.bassToneDb * clampedScale,
                    trebleDb = s.trebleToneDb * clampedScale,
                    enabled = true,
                )
            }
        }
    }

    private fun applyAllDspEffectsLocked(s: EqState) {
        val dspActive = !s.directBypassEnabled
        val hasToneBoost = abs(s.bassToneDb) > 0.05f || abs(s.trebleToneDb) > 0.05f
        val needEqForFallbackTone = dspActive && !postEqSupported && hasToneBoost

        runCatching {
            equalizer?.let { eq ->
                if (!preEqSupported && dspActive && (s.isEnabled || needEqForFallbackTone)) {
                    eq.enabled = true
                    applyTenBandsToHardwareEqLocked(
                        eq = eq,
                        bands = s.bands,
                        isEqEnabled = s.isEnabled,
                        bassToneDb = s.bassToneDb,
                        trebleToneDb = s.trebleToneDb,
                        includeFallbackTone = !postEqSupported,
                        scale = 1f,
                    )
                } else {
                    val count = runCatching { eq.numberOfBands.toInt() }.getOrDefault(0)
                    for (i in 0 until count) {
                        eq.setBandLevel(i.toShort(), 0.toShort())
                    }
                    eq.enabled = false
                }
            }
        }
        applyDynamicsToneAndBalance(s)
        syncFreeverbParams(s)
    }

    private fun applyTenBandsToHardwareEqLocked(
        eq: Equalizer,
        bands: List<EqBand>,
        isEqEnabled: Boolean,
        bassToneDb: Float,
        trebleToneDb: Float,
        includeFallbackTone: Boolean,
        scale: Float,
    ) {
        val hwCount = runCatching { eq.numberOfBands.toInt() }.getOrDefault(0)
        if (hwCount <= 0) return
        val range = runCatching { eq.bandLevelRange }.getOrNull()
        val hwMin = range?.getOrNull(0) ?: MIN_BAND_LEVEL_MB
        val hwMax = range?.getOrNull(1) ?: MAX_BAND_LEVEL_MB

        for (hwIdx in 0 until hwCount) {
            val shortIdx = hwIdx.toShort()
            val hwCenterHz = runCatching { (eq.getCenterFreq(shortIdx) / 1000).coerceAtLeast(20) }
                .getOrDefault(1000)
            val interpMb = if (isEqEnabled) interpolateBandMb(bands, hwCenterHz) else 0f
            val toneMb = if (includeFallbackTone) {
                computeToneFallbackMb(hwCenterHz, bassToneDb, trebleToneDb).toFloat()
            } else {
                0f
            }
            val scaledMb = ((interpMb + toneMb) * scale)
                .roundToInt()
                .coerceIn(hwMin.toInt(), hwMax.toInt())
                .toShort()
            runCatching { eq.setBandLevel(shortIdx, scaledMb) }
        }
    }

    private fun interpolateBandMb(bands: List<EqBand>, targetFreqHz: Int): Float {
        if (bands.isEmpty()) return 0f
        if (targetFreqHz <= bands.first().centerFreqHz) return bands.first().levelMb.toFloat()
        if (targetFreqHz >= bands.last().centerFreqHz) return bands.last().levelMb.toFloat()

        val logTarget = ln(targetFreqHz.toDouble())
        for (i in 0 until bands.lastIndex) {
            val left = bands[i]
            val right = bands[i + 1]
            if (targetFreqHz in left.centerFreqHz..right.centerFreqHz) {
                val logL = ln(left.centerFreqHz.toDouble())
                val logR = ln(right.centerFreqHz.toDouble())
                val t = ((logTarget - logL) / (logR - logL).coerceAtLeast(1e-6)).toFloat().coerceIn(0f, 1f)
                return left.levelMb + (right.levelMb - left.levelMb) * t
            }
        }
        return 0f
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

    private fun applyDynamicsToneAndBalance(s: EqState) {
        val dp = dynamicsProcessing ?: return
        val bypass = s.directBypassEnabled
        val masterGainDb = if (bypass) {
            0f
        } else {
            (s.preampGainDb + s.autoHeadroomCompensationDb).coerceIn(-24f, 6f)
        }

        val bal = if (bypass) 0f else s.channelBalance.coerceIn(-1f, 1f)
        val (leftAttenDb, rightAttenDb) = computeBalanceAttenuationDb(bal)
        val hasFallbackTone = !postEqSupported && (abs(s.bassToneDb) > 0.05f || abs(s.trebleToneDb) > 0.05f)
        val shouldEnablePreEq = !bypass && (s.isEnabled || hasFallbackTone)

        // Anti-Clipping Limiter stays engaged whenever audio processing (non-bypass) is active
        val shouldEnableDp = !bypass

        runCatching {
            dp.setInputGainbyChannel(0, (masterGainDb + leftAttenDb).coerceIn(-72f, 6f))
            dp.setInputGainbyChannel(1, (masterGainDb + rightAttenDb).coerceIn(-72f, 6f))
            applyPreEqToDpLocked(
                dp = dp,
                bands = s.bands,
                bassDb = if (bypass) 0f else s.bassToneDb,
                trebleDb = if (bypass) 0f else s.trebleToneDb,
                includeFallbackTone = !postEqSupported,
                enabled = shouldEnablePreEq,
                scale = 1f,
            )
            applyPostEqToDpLocked(
                dp = dp,
                bassDb = if (bypass) 0f else s.bassToneDb,
                trebleDb = if (bypass) 0f else s.trebleToneDb,
                enabled = !bypass,
            )
            dp.setLimiterAllChannelsTo(createAntiClippingLimiter(enabled = !bypass))
            dp.enabled = shouldEnableDp
        }
    }

    private fun applyPreEqToDpLocked(
        dp: DynamicsProcessing,
        bands: List<EqBand>,
        bassDb: Float,
        trebleDb: Float,
        includeFallbackTone: Boolean,
        enabled: Boolean,
        scale: Float,
    ) {
        if (!preEqSupported) return
        val clampedScale = scale.coerceIn(0f, 1f)
        runCatching {
            for (idx in 0 until TEN_BAND_COUNT) {
                val band = bands.getOrNull(idx)
                val eqDb = if (enabled && _state.value.isEnabled) {
                    (band?.levelMb?.toFloat() ?: 0f) / 100f
                } else {
                    0f
                }
                val toneDb = if (enabled && includeFallbackTone && band != null) {
                    computeToneFallbackMb(band.centerFreqHz, bassDb, trebleDb) / 100f
                } else {
                    0f
                }
                val totalDb = if (enabled) {
                    ((eqDb + toneDb) * clampedScale).coerceIn(-12f, 12f)
                } else {
                    0f
                }
                dp.setPreEqBandAllChannelsTo(
                    idx,
                    DynamicsProcessing.EqBand(enabled, PRE_EQ_CUTOFFS_HZ[idx], totalDb),
                )
            }
        }
    }

    private fun applyPostEqToDpLocked(
        dp: DynamicsProcessing,
        bassDb: Float,
        trebleDb: Float,
        enabled: Boolean,
    ) {
        if (!postEqSupported) return
        val clampedBass = bassDb.coerceIn(-12f, 12f)
        val clampedTreble = trebleDb.coerceIn(-12f, 12f)
        val gains = floatArrayOf(
            clampedBass,              // 0..200Hz (Bass shelf)
            0f,                       // 200Hz..6kHz (Flat midrange)
            clampedTreble,            // 6kHz..16kHz (Treble high-shelf)
            clampedTreble * 0.85f,    // 16kHz..20kHz (Air extension)
        )
        runCatching {
            for (idx in 0 until POST_EQ_BAND_COUNT) {
                dp.setPostEqBandAllChannelsTo(
                    idx,
                    DynamicsProcessing.EqBand(enabled, POST_EQ_CUTOFFS_HZ[idx], gains[idx]),
                )
            }
        }
    }

    private fun buildPreEqConfig(enabled: Boolean): DynamicsProcessing.Eq {
        return DynamicsProcessing.Eq(true, enabled, TEN_BAND_COUNT).apply {
            PRE_EQ_CUTOFFS_HZ.forEachIndexed { idx, cutoff ->
                getBand(idx).apply {
                    isEnabled = enabled
                    cutoffFrequency = cutoff
                    gain = 0f
                }
            }
        }
    }

    private fun buildPostEqConfig(enabled: Boolean): DynamicsProcessing.Eq {
        return DynamicsProcessing.Eq(true, enabled, POST_EQ_BAND_COUNT).apply {
            POST_EQ_CUTOFFS_HZ.forEachIndexed { idx, cutoff ->
                getBand(idx).apply {
                    isEnabled = enabled
                    cutoffFrequency = cutoff
                    gain = 0f
                }
            }
        }
    }

    private fun computeToneFallbackMb(
        centerFreqHz: Int,
        bassToneDb: Float,
        trebleToneDb: Float,
    ): Int {
        return when {
            centerFreqHz <= 125 -> (bassToneDb * 100f).roundToInt()
            centerFreqHz <= 250 -> (bassToneDb * 65f).roundToInt()
            centerFreqHz in 4_000..5_999 -> (trebleToneDb * 65f).roundToInt()
            centerFreqHz >= 6_000 -> (trebleToneDb * 100f).roundToInt()
            else -> 0
        }
    }

    private fun computeBalanceAttenuationDb(balance: Float): Pair<Float, Float> {
        val leftAttenDb = if (balance > 0.01f) {
            val ratio = (1f - balance).coerceIn(0f, 1f)
            if (ratio <= 0.01f) -72f else (20f * log10(ratio)).coerceAtLeast(-72f)
        } else {
            0f
        }
        val rightAttenDb = if (balance < -0.01f) {
            val ratio = (1f + balance).coerceIn(0f, 1f)
            if (ratio <= 0.01f) -72f else (20f * log10(ratio)).coerceAtLeast(-72f)
        } else {
            0f
        }
        return leftAttenDb to rightAttenDb
    }

    private fun computeHeadroomCompensationDb(
        isEqEnabled: Boolean,
        directBypass: Boolean,
        bands: List<EqBand>,
        bassToneDb: Float,
        trebleToneDb: Float,
    ): Float {
        if (directBypass) return 0f
        val eqBoostDb = if (isEqEnabled && bands.isNotEmpty()) {
            (bands.maxOfOrNull { it.levelMb.toInt() }?.coerceAtLeast(0) ?: 0) / 100f
        } else {
            0f
        }
        val toneBoostDb = maxOf(0f, bassToneDb, trebleToneDb) * 0.45f
        return -((eqBoostDb + toneBoostDb).coerceIn(0f, 14f))
    }

    private fun computeTargetVolumeMultiplier(s: EqState): Float {
        if (s.directBypassEnabled) {
            return BYPASS_HEADROOM_MULTIPLIER
        }
        if (dynamicsProcessing != null) {
            return 1.0f
        }
        val totalDb = (s.preampGainDb + s.autoHeadroomCompensationDb).coerceIn(-24f, 0f)
        return 10f.pow(totalDb / 20f).coerceIn(0.06f, 1.0f)
    }

    private fun createAntiClippingLimiter(enabled: Boolean): DynamicsProcessing.Limiter {
        return DynamicsProcessing.Limiter(
            true,
            enabled,
            0,
            1.0f,
            60.0f,
            10.0f,
            LIMITER_THRESHOLD_DB,
            0.0f,
        )
    }

    private fun releaseEffectsOnly() {
        runCatching { equalizer?.release() }
        runCatching { dynamicsProcessing?.release() }
        equalizer = null
        dynamicsProcessing = null
        preEqSupported = false
        postEqSupported = false
    }

    private fun normalizeTenBands(levelsMb: List<Short>): List<EqBand> {
        return List(TEN_BAND_COUNT) { idx ->
            val rawLevel = levelsMb.getOrNull(idx) ?: 0.toShort()
            EqBand(
                index = idx.toShort(),
                centerFreqHz = TEN_BAND_CENTERS_HZ[idx],
                levelMb = rawLevel.coerceIn(MIN_BAND_LEVEL_MB, MAX_BAND_LEVEL_MB),
            )
        }
    }

    private fun loadSavedBandLevels(key: String): List<Short> {
        val raw = prefs.getString(key, "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split(',').mapNotNull { it.trim().toShortOrNull() }
    }

    private fun loadInitialEqState(): EqState {
        val isEnabled = prefs.getBoolean(KEY_EQ_ENABLED, false)
        val directBypass = prefs.getBoolean(KEY_DIRECT_BYPASS, false)
        val storedPresetIdx = prefs.getInt(KEY_PRESET_INDEX, 0).takeIf { it in EQ_PRESETS.indices } ?: 0
        val bassToneDb = prefs.getFloat(KEY_BASS_TONE_DB, 0f).coerceIn(-12f, 12f)
        val trebleToneDb = prefs.getFloat(KEY_TREBLE_TONE_DB, 0f).coerceIn(-12f, 12f)

        val initialLevels: List<Short> = when {
            savedBandLevelsMb.size == TEN_BAND_COUNT -> savedBandLevelsMb
            storedPresetIdx != CUSTOM_PRESET_INDEX -> EQ_PRESETS[storedPresetIdx].levelsMb.toList()
            customBandLevelsMb.size == TEN_BAND_COUNT -> customBandLevelsMb
            else -> EQ_PRESETS[0].levelsMb.toList()
        }
        val bands = normalizeTenBands(initialLevels)
        if (customBandLevelsMb.size != TEN_BAND_COUNT) {
            customBandLevelsMb = bands.map { it.levelMb }
        }

        return EqState(
            isEnabled = isEnabled,
            directBypassEnabled = directBypass,
            minBandLevelMb = MIN_BAND_LEVEL_MB,
            maxBandLevelMb = MAX_BAND_LEVEL_MB,
            bands = bands,
            presets = PRESET_NAMES,
            selectedPresetIndex = storedPresetIdx,
            preampGainDb = prefs.getFloat(KEY_PREAMP_DB, 0f).coerceIn(-12f, 6f),
            bassToneDb = bassToneDb,
            trebleToneDb = trebleToneDb,
            autoHeadroomCompensationDb = computeHeadroomCompensationDb(
                isEqEnabled = isEnabled,
                directBypass = directBypass,
                bands = bands,
                bassToneDb = bassToneDb,
                trebleToneDb = trebleToneDb,
            ),
            channelBalance = prefs.getFloat(KEY_CHANNEL_BALANCE, 0f).coerceIn(-1f, 1f),
            reverbMix = prefs.getFloat(KEY_REVERB_MIX, 0f).coerceIn(0f, 1f),
            reverbRoomSize = prefs.getFloat(KEY_REVERB_ROOM, 0.55f).coerceIn(0f, 1f),
            reverbDamping = prefs.getFloat(KEY_REVERB_DAMPING, 0.45f).coerceIn(0f, 1f),
            reverbStereoWidth = prefs.getFloat(KEY_REVERB_WIDTH, 0.85f).coerceIn(0f, 1f),
            playbackSpeed = prefs.getFloat(KEY_PLAYBACK_SPEED, 1.0f).coerceIn(0.50f, 1.50f),
        )
    }

    private fun persistEqState(s: EqState) {
        if (s.bands.size == TEN_BAND_COUNT) {
            savedBandLevelsMb = s.bands.map { it.levelMb }
        }
        prefs.edit()
            .putBoolean(KEY_EQ_ENABLED, s.isEnabled)
            .putBoolean(KEY_DIRECT_BYPASS, s.directBypassEnabled)
            .putInt(KEY_PRESET_INDEX, s.selectedPresetIndex ?: 0)
            .putString(KEY_BAND_LEVELS, savedBandLevelsMb.joinToString(","))
            .putString(KEY_CUSTOM_BAND_LEVELS, customBandLevelsMb.joinToString(","))
            .putFloat(KEY_PREAMP_DB, s.preampGainDb)
            .putFloat(KEY_BASS_TONE_DB, s.bassToneDb)
            .putFloat(KEY_TREBLE_TONE_DB, s.trebleToneDb)
            .putFloat(KEY_CHANNEL_BALANCE, s.channelBalance)
            .putFloat(KEY_REVERB_MIX, s.reverbMix)
            .putFloat(KEY_REVERB_ROOM, s.reverbRoomSize)
            .putFloat(KEY_REVERB_DAMPING, s.reverbDamping)
            .putFloat(KEY_REVERB_WIDTH, s.reverbStereoWidth)
            .putFloat(KEY_PLAYBACK_SPEED, s.playbackSpeed)
            .apply()
    }

    companion object {
        const val TEN_BAND_COUNT = 10
        const val CUSTOM_PRESET_INDEX = 19
        const val MIN_BAND_LEVEL_MB: Short = -1200
        const val MAX_BAND_LEVEL_MB: Short = 1200

        val TEN_BAND_CENTERS_HZ = intArrayOf(
            31, 62, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000,
        )

        // Geometric midpoints up to 20kHz (safely below 44.1kHz Nyquist) for DynamicsProcessing PreEq
        private val PRE_EQ_CUTOFFS_HZ = floatArrayOf(
            44f, 88f, 177f, 355f, 710f, 1_420f, 2_840f, 5_680f, 11_360f, 20_000f,
        )

        val EQ_PRESETS: List<EqPresetDefinition> = listOf(
            EqPresetDefinition("Flat", shortArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0)),
            EqPresetDefinition("Acoustic", shortArrayOf(400, 400, 300, 100, 200, 200, 300, 400, 300, 200)),
            EqPresetDefinition("Bass Booster", shortArrayOf(650, 550, 400, 200, 50, 0, 0, 0, 0, 0)),
            EqPresetDefinition("Bass Reducer", shortArrayOf(-650, -550, -400, -200, -50, 0, 0, 0, 0, 0)),
            EqPresetDefinition("Classical", shortArrayOf(450, 350, 250, 150, -100, -100, 0, 200, 350, 450)),
            EqPresetDefinition("Deep", shortArrayOf(500, 400, 250, 100, 200, 100, 0, -200, -350, -450)),
            EqPresetDefinition("Electronic", shortArrayOf(550, 450, 150, 0, -200, 150, 100, 250, 450, 500)),
            EqPresetDefinition("Hip-Hop", shortArrayOf(600, 500, 200, 250, -100, -100, 100, -50, 200, 300)),
            EqPresetDefinition("Jazz", shortArrayOf(350, 250, 100, 200, -150, -150, 0, 150, 300, 400)),
            EqPresetDefinition("Latin", shortArrayOf(400, 250, 0, 0, -150, -150, -150, 100, 350, 450)),
            EqPresetDefinition("Loudness", shortArrayOf(600, 450, 0, 0, -200, 0, -100, -300, 450, 200)),
            EqPresetDefinition("Lounge", shortArrayOf(-250, -100, 0, 200, 350, 200, 0, -100, 150, 100)),
            EqPresetDefinition("Piano", shortArrayOf(300, 200, 0, 250, 300, 150, 350, 400, 300, 200)),
            EqPresetDefinition("Pop", shortArrayOf(-150, -100, 0, 200, 400, 400, 200, 0, -100, -150)),
            EqPresetDefinition("R&B", shortArrayOf(350, 600, 450, 100, -200, -100, 200, 250, 300, 350)),
            EqPresetDefinition("Rock", shortArrayOf(500, 350, 250, 100, -100, -100, 100, 300, 400, 450)),
            EqPresetDefinition("Small Speakers", shortArrayOf(-500, -400, -200, 100, 300, 450, 400, 300, 150, 0)),
            EqPresetDefinition("Treble Booster", shortArrayOf(0, 0, 0, 0, 0, 100, 250, 450, 600, 650)),
            EqPresetDefinition("Treble Reducer", shortArrayOf(0, 0, 0, 0, 0, -100, -250, -450, -600, -650)),
            EqPresetDefinition("Custom", shortArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0)),
        )

        val PRESET_NAMES: List<String> = EQ_PRESETS.map { it.name }

        private const val PREFS_NAME = "sonora_audio_effects"
        private const val KEY_EQ_ENABLED = "eq_enabled"
        private const val KEY_DIRECT_BYPASS = "direct_bypass"
        private const val KEY_PRESET_INDEX = "preset_index"
        private const val KEY_BAND_LEVELS = "band_levels_mb"
        private const val KEY_CUSTOM_BAND_LEVELS = "custom_band_levels_mb"
        private const val KEY_PREAMP_DB = "preamp_db"
        private const val KEY_BASS_TONE_DB = "bass_tone_db"
        private const val KEY_TREBLE_TONE_DB = "treble_tone_db"
        private const val KEY_CHANNEL_BALANCE = "channel_balance"
        private const val KEY_REVERB_MIX = "reverb_mix"
        private const val KEY_REVERB_ROOM = "reverb_room"
        private const val KEY_REVERB_DAMPING = "reverb_damping"
        private const val KEY_REVERB_WIDTH = "reverb_width"
        private const val KEY_PLAYBACK_SPEED = "playback_speed"

        private const val LIMITER_THRESHOLD_DB = -0.5f
        private const val BYPASS_HEADROOM_MULTIPLIER = 0.78f // -2.2 dB HAL DSP insertion match
        private const val BYPASS_RAMP_STEPS = 12
        private const val BYPASS_RAMP_STEP_MS = 15L // 12 * 15ms = 180ms smooth ramp
        private const val POST_EQ_BAND_COUNT = 4
        private val POST_EQ_CUTOFFS_HZ = floatArrayOf(200f, 6_000f, 16_000f, 20_000f)

        @Volatile
        private var instance: AudioEffectsManager? = null

        fun getInstance(context: Context): AudioEffectsManager {
            return instance ?: synchronized(this) {
                instance ?: AudioEffectsManager(context.applicationContext).also { instance = it }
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
