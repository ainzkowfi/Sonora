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
    val bassToneDb: Float = 0f,
    val trebleToneDb: Float = 0f,
    val autoHeadroomCompensationDb: Float = 0f,
    val dynamicsSupported: Boolean = false,
    val channelBalance: Float = 0f,
    val reverbSupported: Boolean = true,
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
    private var postEqSupported: Boolean = false
    private var savedBandLevelsMb: List<Short> = loadSavedBandLevels()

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
        if (_state.value.audioSessionId == sessionId && equalizer != null) {
            return
        }

        val prev = _state.value
        releaseEffectsOnly()

        var newEq: Equalizer? = null
        var newDp: DynamicsProcessing? = null
        var hasPostEq = false

        val dspActive = !prev.directBypassEnabled

        runCatching {
            newEq = Equalizer(0, sessionId).apply {
                enabled = dspActive && prev.isEnabled
            }
        }

        // Prefer DynamicsProcessing with 4-band PostEq (Bass 60-200Hz & Treble 6kHz-16kHz shelves) + Limiter
        runCatching {
            val postEq = DynamicsProcessing.Eq(true, true, POST_EQ_BAND_COUNT).apply {
                POST_EQ_CUTOFFS_HZ.forEachIndexed { idx, cutoff ->
                    getBand(idx).apply {
                        isEnabled = true
                        cutoffFrequency = cutoff
                        gain = 0f
                    }
                }
            }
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
            // Fallback to Limiter-only DynamicsProcessing if vendor HAL omits PostEq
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
                hasPostEq = false
            }
        }

        equalizer = newEq
        dynamicsProcessing = newDp
        postEqSupported = hasPostEq

        val eq = newEq
        val range = eq?.let { runCatching { it.bandLevelRange }.getOrNull() }
        val minLevel = range?.getOrNull(0) ?: (-1500).toShort()
        val maxLevel = range?.getOrNull(1) ?: 1500.toShort()
        val bandCount = eq?.let { runCatching { it.numberOfBands.toInt() }.getOrDefault(0) } ?: 0

        val bands = (0 until bandCount).map { idx ->
            val shortIdx = idx.toShort()
            val savedLevel = prev.bands.getOrNull(idx)?.levelMb
                ?: savedBandLevelsMb.getOrNull(idx)
            val desiredUiLevel = savedLevel?.coerceIn(minLevel, maxLevel)
                ?: runCatching { eq?.getBandLevel(shortIdx) }.getOrNull()
                ?: 0.toShort()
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
                // Turning Direct Bypass ON:
                // Ease exoPlayer.volume smoothly down to 0.78f (-2.2 dB HAL headroom offset) over 180ms
                // while fading active DSP gain to flat and disabling hardware effects cleanly at midpoint.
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
                // Turning Direct Bypass OFF:
                // Engage DynamicsProcessing (-0.5 dB anti-clipping limiter) immediately at flat 0 dB gain,
                // then smoothly ramp volume and DSP effects back in over 180ms.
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
        val updated = current.copy(
            bands = updatedBands,
            selectedPresetIndex = null,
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
        val eq = equalizer ?: return
        val current = _state.value
        if (presetIndex !in current.presets.indices) return

        runCatching { eq.usePreset(presetIndex.toShort()) }
        val refreshedBands = current.bands.map { band ->
            val lvl = runCatching { eq.getBandLevel(band.index) }.getOrDefault(band.levelMb)
            band.copy(levelMb = lvl)
        }
        val updated = current.copy(
            bands = refreshedBands,
            selectedPresetIndex = presetIndex,
            autoHeadroomCompensationDb = computeHeadroomCompensationDb(
                isEqEnabled = current.isEnabled,
                directBypass = current.directBypassEnabled,
                bands = refreshedBands,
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
        val zero: Short = 0
        val resetBands = current.bands.map { band ->
            runCatching { equalizer?.setBandLevel(band.index, zero) }
            band.copy(levelMb = zero)
        }
        val updated = current.copy(
            bands = resetBands,
            selectedPresetIndex = null,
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
                applyPostEqToDpLocked(dp, bassDb = 0f, trebleDb = 0f, enabled = true)
                dp.enabled = true
            }
        }
        runCatching {
            equalizer?.let { eq ->
                s.bands.forEach { band -> eq.setBandLevel(band.index, 0.toShort()) }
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
                if (s.isEnabled || hasFallbackTone) {
                    s.bands.forEach { band ->
                        val effectiveMb = computeEffectiveBandMb(
                            band = band,
                            isEqEnabled = s.isEnabled,
                            bassToneDb = s.bassToneDb,
                            trebleToneDb = s.trebleToneDb,
                            includeFallbackTone = !postEqSupported,
                            minMb = s.minBandLevelMb,
                            maxMb = s.maxBandLevelMb,
                        )
                        val scaledMb = (effectiveMb * clampedScale).roundToInt()
                            .toShort()
                            .coerceIn(s.minBandLevelMb, s.maxBandLevelMb)
                        eq.setBandLevel(band.index, scaledMb)
                    }
                }
            }
        }

        runCatching {
            dynamicsProcessing?.let { dp ->
                val bal = s.channelBalance.coerceIn(-1f, 1f) * clampedScale
                val (leftAttenDb, rightAttenDb) = computeBalanceAttenuationDb(bal)
                dp.setInputGainbyChannel(0, (masterGainDb + leftAttenDb).coerceIn(-72f, 6f))
                dp.setInputGainbyChannel(1, (masterGainDb + rightAttenDb).coerceIn(-72f, 6f))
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
                if (dspActive && (s.isEnabled || needEqForFallbackTone)) {
                    eq.enabled = true
                    s.bands.forEach { band ->
                        val levelMb = computeEffectiveBandMb(
                            band = band,
                            isEqEnabled = s.isEnabled,
                            bassToneDb = s.bassToneDb,
                            trebleToneDb = s.trebleToneDb,
                            includeFallbackTone = !postEqSupported,
                            minMb = s.minBandLevelMb,
                            maxMb = s.maxBandLevelMb,
                        )
                        eq.setBandLevel(band.index, levelMb)
                    }
                } else {
                    s.bands.forEach { band -> eq.setBandLevel(band.index, 0.toShort()) }
                    eq.enabled = false
                }
            }
        }
        applyDynamicsToneAndBalance(s)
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

        // Anti-Clipping Limiter is hardcoded ON whenever audio processing (non-bypass) is active
        val shouldEnableDp = !bypass

        runCatching {
            dp.setInputGainbyChannel(0, (masterGainDb + leftAttenDb).coerceIn(-72f, 6f))
            dp.setInputGainbyChannel(1, (masterGainDb + rightAttenDb).coerceIn(-72f, 6f))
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
            clampedTreble * 0.85f,    // 16kHz..22kHz (Air extension)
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

    private fun computeEffectiveBandMb(
        band: EqBand,
        isEqEnabled: Boolean,
        bassToneDb: Float,
        trebleToneDb: Float,
        includeFallbackTone: Boolean,
        minMb: Short,
        maxMb: Short,
    ): Short {
        val baseMb = if (isEqEnabled) band.levelMb.toInt() else 0
        val toneMb = if (includeFallbackTone) {
            when {
                band.centerFreqHz <= 120 -> (bassToneDb * 100f).roundToInt()
                band.centerFreqHz <= 260 -> (bassToneDb * 75f).roundToInt()
                band.centerFreqHz in 4_000..5_999 -> (trebleToneDb * 65f).roundToInt()
                band.centerFreqHz >= 6_000 -> (trebleToneDb * 100f).roundToInt()
                else -> 0
            }
        } else {
            0
        }
        return (baseMb + toneMb).coerceIn(minMb.toInt(), maxMb.toInt()).toShort()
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
        postEqSupported = false
    }

    private fun loadSavedBandLevels(): List<Short> {
        val raw = prefs.getString(KEY_BAND_LEVELS, "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split(',').mapNotNull { it.trim().toShortOrNull() }
    }

    private fun loadInitialEqState(): EqState {
        return EqState(
            isEnabled = prefs.getBoolean(KEY_EQ_ENABLED, false),
            directBypassEnabled = prefs.getBoolean(KEY_DIRECT_BYPASS, false),
            selectedPresetIndex = prefs.getInt(KEY_PRESET_INDEX, -1).takeIf { it >= 0 },
            preampGainDb = prefs.getFloat(KEY_PREAMP_DB, 0f).coerceIn(-12f, 6f),
            bassToneDb = prefs.getFloat(KEY_BASS_TONE_DB, 0f).coerceIn(-12f, 12f),
            trebleToneDb = prefs.getFloat(KEY_TREBLE_TONE_DB, 0f).coerceIn(-12f, 12f),
            channelBalance = prefs.getFloat(KEY_CHANNEL_BALANCE, 0f).coerceIn(-1f, 1f),
            reverbMix = prefs.getFloat(KEY_REVERB_MIX, 0f).coerceIn(0f, 1f),
            reverbRoomSize = prefs.getFloat(KEY_REVERB_ROOM, 0.55f).coerceIn(0f, 1f),
            reverbDamping = prefs.getFloat(KEY_REVERB_DAMPING, 0.45f).coerceIn(0f, 1f),
            reverbStereoWidth = prefs.getFloat(KEY_REVERB_WIDTH, 0.85f).coerceIn(0f, 1f),
            playbackSpeed = prefs.getFloat(KEY_PLAYBACK_SPEED, 1.0f).coerceIn(0.50f, 1.50f),
        )
    }

    private fun persistEqState(s: EqState) {
        if (s.bands.isNotEmpty()) {
            savedBandLevelsMb = s.bands.map { it.levelMb }
        }
        prefs.edit()
            .putBoolean(KEY_EQ_ENABLED, s.isEnabled)
            .putBoolean(KEY_DIRECT_BYPASS, s.directBypassEnabled)
            .putInt(KEY_PRESET_INDEX, s.selectedPresetIndex ?: -1)
            .putString(KEY_BAND_LEVELS, savedBandLevelsMb.joinToString(","))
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
        private const val PREFS_NAME = "sonora_audio_effects"
        private const val KEY_EQ_ENABLED = "eq_enabled"
        private const val KEY_DIRECT_BYPASS = "direct_bypass"
        private const val KEY_PRESET_INDEX = "preset_index"
        private const val KEY_BAND_LEVELS = "band_levels_mb"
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
        // Keep highest shelf safely below 44.1kHz Nyquist (22,050Hz) so strict HALs enable PostEq reliably.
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
