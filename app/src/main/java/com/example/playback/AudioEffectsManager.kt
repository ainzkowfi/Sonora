package com.example.playback

import android.content.Context
import android.content.Intent
import android.media.audiofx.BassBoost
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

@Immutable
data class EqBand(
    val index: Short,
    val centerFreqHz: Int,
    val levelMb: Short,
)

@Immutable
data class EqState(
    val isEnabled: Boolean = false,
    val isSupported: Boolean = false,
    val audioSessionId: Int = 0,
    val minBandLevelMb: Short = -1500,
    val maxBandLevelMb: Short = 1500,
    val bands: List<EqBand> = emptyList(),
    val presets: List<String> = emptyList(),
    val selectedPresetIndex: Int? = null,
    val bassBoostSupported: Boolean = false,
    val bassBoostStrength: Short = 0,
)

class AudioEffectsManager private constructor() {

    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var toggleTransitionJob: Job? = null
    private var volumeDuckCallback: ((Float) -> Unit)? = null

    private val _state = MutableStateFlow(EqState())
    val state: StateFlow<EqState> = _state.asStateFlow()

    fun setVolumeDuckCallback(callback: ((Float) -> Unit)?) {
        volumeDuckCallback = callback
        if (callback != null) {
            callback(1.0f)
        }
    }

    @Synchronized
    fun attachToAudioSession(sessionId: Int) {
        if (sessionId == 0) return
        if (_state.value.audioSessionId == sessionId && equalizer != null) return

        val previousState = _state.value
        releaseEffectsOnly()

        var newEq: Equalizer? = null
        var newBass: BassBoost? = null

        runCatching {
            newEq = Equalizer(0, sessionId).apply {
                enabled = previousState.isEnabled
            }
        }

        runCatching {
            newBass = BassBoost(0, sessionId).apply {
                if (previousState.isEnabled && previousState.bassBoostStrength > 0) {
                    if (strengthSupported) {
                        setStrength(previousState.bassBoostStrength.coerceIn(0, 1000))
                    }
                    enabled = true
                } else {
                    if (strengthSupported) {
                        setStrength(0)
                    }
                    enabled = false
                }
            }
        }

        equalizer = newEq
        bassBoost = newBass

        val eq = newEq
        if (eq == null) {
            _state.update {
                it.copy(
                    isSupported = false,
                    audioSessionId = sessionId,
                    bassBoostSupported = newBass?.strengthSupported == true,
                )
            }
            return
        }

        val range = runCatching { eq.bandLevelRange }.getOrNull()
        val minLevel = range?.getOrNull(0) ?: (-1500).toShort()
        val maxLevel = range?.getOrNull(1) ?: 1500.toShort()
        val bandCount = runCatching { eq.numberOfBands.toInt() }.getOrDefault(0)

        val bands = (0 until bandCount).map { idx ->
            val shortIdx = idx.toShort()
            val savedLevel = previousState.bands.getOrNull(idx)?.levelMb
            val desiredUiLevel = savedLevel?.coerceIn(minLevel, maxLevel)
                ?: runCatching { eq.getBandLevel(shortIdx) }.getOrDefault(0.toShort())

            if (previousState.isEnabled) {
                if (savedLevel != null) {
                    runCatching { eq.setBandLevel(shortIdx, desiredUiLevel) }
                }
            } else {
                runCatching { eq.setBandLevel(shortIdx, 0.toShort()) }
            }

            val centerHz = runCatching { eq.getCenterFreq(shortIdx) / 1000 }.getOrDefault(1000)
            EqBand(index = shortIdx, centerFreqHz = centerHz, levelMb = desiredUiLevel)
        }

        val presetCount = runCatching { eq.numberOfPresets.toInt() }.getOrDefault(0)
        val presets = (0 until presetCount).mapNotNull { p ->
            runCatching { eq.getPresetName(p.toShort()) }.getOrNull()
        }

        _state.value = EqState(
            isEnabled = previousState.isEnabled,
            isSupported = true,
            audioSessionId = sessionId,
            minBandLevelMb = minLevel,
            maxBandLevelMb = maxLevel,
            bands = bands,
            presets = presets,
            selectedPresetIndex = previousState.selectedPresetIndex?.takeIf { it in presets.indices },
            bassBoostSupported = newBass?.strengthSupported == true,
            bassBoostStrength = previousState.bassBoostStrength,
        )
    }

    fun setEnabled(enabled: Boolean) {
        _state.update { it.copy(isEnabled = enabled) }
        toggleTransitionJob?.cancel()
        toggleTransitionJob = mainScope.launch {
            if (!enabled) {
                // Smoothly duck volume, flatten hardware bands/bass first, disable DSP, then restore volume
                val duckSteps = 4
                for (i in 1..duckSteps) {
                    val t = i / duckSteps.toFloat()
                    volumeDuckCallback?.invoke(1.0f - (0.30f * t))
                    delay(12L)
                }

                synchronized(this@AudioEffectsManager) {
                    val current = _state.value
                    val zero: Short = 0
                    current.bands.forEach { band ->
                        runCatching { equalizer?.setBandLevel(band.index, zero) }
                    }
                    runCatching {
                        bassBoost?.let { bb ->
                            if (bb.strengthSupported) bb.setStrength(zero)
                            bb.enabled = false
                        }
                    }
                    runCatching { equalizer?.enabled = false }
                }

                val restoreSteps = 5
                for (i in 1..restoreSteps) {
                    val t = i / restoreSteps.toFloat()
                    volumeDuckCallback?.invoke(0.70f + (0.30f * t))
                    delay(14L)
                }
                volumeDuckCallback?.invoke(1.0f)
            } else {
                // Smoothly duck slightly, restore saved UI fader levels into hardware, enable DSP, then restore volume
                val duckSteps = 3
                for (i in 1..duckSteps) {
                    val t = i / duckSteps.toFloat()
                    volumeDuckCallback?.invoke(1.0f - (0.22f * t))
                    delay(10L)
                }

                synchronized(this@AudioEffectsManager) {
                    val current = _state.value
                    runCatching { equalizer?.enabled = true }
                    current.bands.forEach { band ->
                        val clamped = band.levelMb.coerceIn(current.minBandLevelMb, current.maxBandLevelMb)
                        runCatching { equalizer?.setBandLevel(band.index, clamped) }
                    }
                    runCatching {
                        bassBoost?.let { bb ->
                            val strength = current.bassBoostStrength.coerceIn(0, 1000)
                            if (bb.strengthSupported) bb.setStrength(strength)
                            bb.enabled = strength > 0
                        }
                    }
                }

                val restoreSteps = 4
                for (i in 1..restoreSteps) {
                    val t = i / restoreSteps.toFloat()
                    volumeDuckCallback?.invoke(0.78f + (0.22f * t))
                    delay(12L)
                }
                volumeDuckCallback?.invoke(1.0f)
            }
        }
    }

    @Synchronized
    fun setBandLevel(bandIndex: Short, levelMb: Short) {
        val current = _state.value
        val clamped = levelMb.coerceIn(current.minBandLevelMb, current.maxBandLevelMb)
        if (current.isEnabled) {
            runCatching { equalizer?.setBandLevel(bandIndex, clamped) }
        }
        val updatedBands = current.bands.map { band ->
            if (band.index == bandIndex) band.copy(levelMb = clamped) else band
        }
        _state.update {
            it.copy(
                bands = updatedBands,
                selectedPresetIndex = null,
            )
        }
    }

    @Synchronized
    fun applyPreset(presetIndex: Int) {
        val eq = equalizer ?: return
        val current = _state.value
        if (presetIndex !in current.presets.indices) return

        runCatching { eq.usePreset(presetIndex.toShort()) }
        val refreshedBands = current.bands.map { band ->
            val lvl = runCatching { eq.getBandLevel(band.index) }.getOrDefault(band.levelMb)
            if (!current.isEnabled) {
                runCatching { eq.setBandLevel(band.index, 0.toShort()) }
            }
            band.copy(levelMb = lvl)
        }
        _state.update {
            it.copy(
                bands = refreshedBands,
                selectedPresetIndex = presetIndex,
            )
        }
    }

    @Synchronized
    fun setBassBoostStrength(strength: Short) {
        val clamped = strength.coerceIn(0, 1000)
        val isEqOn = _state.value.isEnabled
        runCatching {
            bassBoost?.let { bb ->
                if (isEqOn) {
                    bb.enabled = clamped > 0
                    if (bb.strengthSupported) {
                        bb.setStrength(clamped)
                    }
                } else {
                    if (bb.strengthSupported) {
                        bb.setStrength(0)
                    }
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
        _state.update {
            it.copy(
                bands = resetBands,
                selectedPresetIndex = null,
                bassBoostStrength = zero,
            )
        }
    }

    @Synchronized
    fun release() {
        toggleTransitionJob?.cancel()
        volumeDuckCallback?.invoke(1.0f)
        releaseEffectsOnly()
        _state.update { it.copy(audioSessionId = 0, isSupported = false) }
    }

    private fun releaseEffectsOnly() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        equalizer = null
        bassBoost = null
    }

    companion object {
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
