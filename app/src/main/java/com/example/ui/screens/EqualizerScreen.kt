package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.playback.EqBand
import com.example.playback.ReverbPreset
import com.example.ui.components.tactilePress
import com.example.ui.state.PlayerCallbacks
import com.example.ui.state.PlayerUiState
import com.example.ui.theme.ThemeTokens
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EqualizerScreen(
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    bottomDockClearance: Dp,
    modifier: Modifier = Modifier,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                callbacks.onRefreshBatteryStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val eq = state.eqState

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ThemeTokens.OledBlack)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(bottom = bottomDockClearance + 16.dp)
            .testTag("equalizer_screen"),
    ) {
        // Header + Master Toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ThemeTokens.ScreenHorizontalPadding, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Equalizer",
                    color = ThemeTokens.TextPrimary,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp,
                )
                Text(
                    text = if (eq.isSupported) "Hardware DSP • Session ${eq.audioSessionId}" else "Start playback to bind DSP",
                    color = ThemeTokens.TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            Switch(
                checked = eq.isEnabled,
                onCheckedChange = callbacks::onSetEqEnabled,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = ThemeTokens.TextPrimary,
                    checkedTrackColor = ThemeTokens.CrimsonAccent,
                    uncheckedThumbColor = ThemeTokens.TextSecondary,
                    uncheckedTrackColor = ThemeTokens.ElevatedSurface,
                    uncheckedBorderColor = ThemeTokens.HairlineDivider,
                ),
                modifier = Modifier.testTag("eq_master_switch"),
            )
        }

        // Presets Carousel + Flat Reset
        if (eq.presets.isNotEmpty() || eq.bands.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ThemeTokens.ScreenHorizontalPadding, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Presets",
                    color = ThemeTokens.TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Reset Flat",
                    color = ThemeTokens.CrimsonAccent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .tactilePress { callbacks.onResetEqFlat() }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("eq_reset_flat_button"),
                )
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = ThemeTokens.ScreenHorizontalPadding, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(eq.presets) { index, name ->
                    val isSelected = eq.selectedPresetIndex == index
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(
                                if (isSelected) ThemeTokens.CrimsonAccent else ThemeTokens.ElevatedSurface
                            )
                            .tactilePress { callbacks.onApplyEqPreset(index) }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = name,
                            color = ThemeTokens.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Multi-Band Parametric Faders
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ThemeTokens.ScreenHorizontalPadding)
                .clip(RoundedCornerShape(18.dp))
                .background(ThemeTokens.ElevatedSurface)
                .padding(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = ThemeTokens.CrimsonAccent,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Frequency Bands",
                    color = ThemeTokens.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (eq.bands.isEmpty()) {
                Text(
                    text = "Play any track to initialize the hardware equalizer bands.",
                    color = ThemeTokens.TextSecondary,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    eq.bands.forEach { band ->
                        VerticalEqFader(
                            band = band,
                            minMb = eq.minBandLevelMb,
                            maxMb = eq.maxBandLevelMb,
                            enabled = eq.isEnabled,
                            onLevelChanged = { level -> callbacks.onSetEqBandLevel(band.index, level) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Bass Boost Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ThemeTokens.ScreenHorizontalPadding)
                .clip(RoundedCornerShape(18.dp))
                .background(ThemeTokens.ElevatedSurface)
                .padding(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Bass Boost",
                    color = ThemeTokens.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "${(eq.bassBoostStrength / 10)}%",
                    color = ThemeTokens.CrimsonAccent,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }

            Slider(
                value = eq.bassBoostStrength.toFloat(),
                onValueChange = { value -> callbacks.onSetBassBoost(value.roundToInt().toShort()) },
                valueRange = 0f..1000f,
                enabled = eq.isEnabled && eq.bassBoostSupported,
                colors = SliderDefaults.colors(
                    thumbColor = ThemeTokens.TextPrimary,
                    activeTrackColor = ThemeTokens.CrimsonAccent,
                    inactiveTrackColor = ThemeTokens.ElevatedSurfaceSecondary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bass_boost_slider"),
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Hardware Reverb Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ThemeTokens.ScreenHorizontalPadding)
                .clip(RoundedCornerShape(18.dp))
                .background(ThemeTokens.ElevatedSurface)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SurroundSound,
                        contentDescription = null,
                        tint = if (state.reverbPreset != ReverbPreset.NONE) {
                            ThemeTokens.CrimsonAccent
                        } else {
                            ThemeTokens.TextSecondary
                        },
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Reverb",
                        color = ThemeTokens.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    text = state.reverbPreset.label,
                    color = if (state.reverbPreset != ReverbPreset.NONE) {
                        ThemeTokens.CrimsonAccent
                    } else {
                        ThemeTokens.TextSecondary
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ReverbPreset.entries.forEach { preset ->
                    val isSelected = state.reverbPreset == preset
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (isSelected) ThemeTokens.CrimsonAccent
                                else ThemeTokens.ElevatedSurfaceSecondary
                            )
                            .tactilePress { callbacks.onSetReverbPreset(preset) }
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                            .testTag("reverb_preset_${preset.name.lowercase()}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = preset.label,
                            color = ThemeTokens.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                }
            }

            if (eq.audioSessionId != 0 && !eq.reverbSupported) {
                Text(
                    text = "Hardware reverb is unavailable on this audio output.",
                    color = ThemeTokens.TextSecondary,
                    fontSize = 12.sp,
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // OriginOS Background Survival Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ThemeTokens.ScreenHorizontalPadding)
                .clip(RoundedCornerShape(18.dp))
                .background(ThemeTokens.ElevatedSurface)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = if (state.isIgnoringBatteryOptimizations) {
                        Icons.Rounded.CheckCircle
                    } else {
                        Icons.Rounded.BatteryChargingFull
                    },
                    contentDescription = null,
                    tint = if (state.isIgnoringBatteryOptimizations) Color(0xFF32D74B) else ThemeTokens.CrimsonAccent,
                    modifier = Modifier.size(22.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "OriginOS Background Survival",
                        color = ThemeTokens.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (state.isIgnoringBatteryOptimizations) {
                            "Unrestricted battery mode enabled. Paused playback stays alive."
                        } else {
                            "Battery optimization is active. OriginOS may terminate paused audio sessions."
                        },
                        color = ThemeTokens.TextSecondary,
                        fontSize = 12.sp,
                    )
                }
            }

            if (!state.isIgnoringBatteryOptimizations) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ThemeTokens.CrimsonAccent)
                        .tactilePress { callbacks.onRequestIgnoreBatteryOptimizations() }
                        .padding(vertical = 11.dp)
                        .testTag("originos_battery_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Disable Battery Optimization",
                        color = ThemeTokens.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun VerticalEqFader(
    band: EqBand,
    minMb: Short,
    maxMb: Short,
    enabled: Boolean,
    onLevelChanged: (Short) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    var trackHeightPx by remember { mutableIntStateOf(1) }

    val range = (maxMb - minMb).toFloat().coerceAtLeast(1f)
    val fraction = ((band.levelMb - minMb) / range).coerceIn(0f, 1f)
    val dbLabel = String.format(Locale.US, "%+.0f", band.levelMb / 100f)

    fun updateFromY(yPx: Float) {
        val norm = 1f - (yPx / trackHeightPx.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
        val rawMb = minMb + (norm * range)
        val snappedMb = if (kotlin.math.abs(rawMb) < 75f) {
            if (band.levelMb != 0.toShort()) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            0.toShort()
        } else {
            rawMb.roundToInt().toShort()
        }
        onLevelChanged(snappedMb)
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "${dbLabel}dB",
            color = if (enabled) ThemeTokens.TextPrimary else ThemeTokens.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            style = TextStyle(fontFeatureSettings = "tnum"),
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .width(44.dp)
                .onSizeChanged { trackHeightPx = it.height.coerceAtLeast(1) }
                .pointerInput(enabled, minMb, maxMb) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { offset -> updateFromY(offset.y) }
                }
                .pointerInput(enabled, minMb, maxMb) {
                    if (!enabled) return@pointerInput
                    detectVerticalDragGestures { change, _ ->
                        change.consume()
                        updateFromY(change.position.y)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val trackW = 5.dp.toPx()
                val centerX = size.width / 2f
                val padY = 10.dp.toPx()
                val usableH = (size.height - padY * 2f).coerceAtLeast(1f)
                val thumbY = padY + (1f - fraction) * usableH
                val zeroY = padY + (1f - ((0f - minMb) / range).coerceIn(0f, 1f)) * usableH

                // Background rail
                drawRoundRect(
                    color = ThemeTokens.ElevatedSurfaceSecondary,
                    topLeft = Offset(centerX - trackW / 2f, padY),
                    size = Size(trackW, usableH),
                    cornerRadius = CornerRadius(trackW / 2f, trackW / 2f),
                )

                // Active span from 0 dB center line to thumb
                val topY = minOf(thumbY, zeroY)
                val spanH = kotlin.math.abs(thumbY - zeroY)
                drawRoundRect(
                    color = if (enabled) ThemeTokens.CrimsonAccent else ThemeTokens.TextSecondary,
                    topLeft = Offset(centerX - trackW / 2f, topY),
                    size = Size(trackW, spanH),
                    cornerRadius = CornerRadius(trackW / 2f, trackW / 2f),
                )

                // Thumb dot
                drawCircle(
                    color = if (enabled) ThemeTokens.TextPrimary else ThemeTokens.TextSecondary,
                    radius = 9.dp.toPx(),
                    center = Offset(centerX, thumbY),
                )
            }
        }

        Text(
            text = formatFreqLabel(band.centerFreqHz),
            color = ThemeTokens.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

private fun formatFreqLabel(freqHz: Int): String = when {
    freqHz >= 1000 -> {
        val khz = freqHz / 1000f
        if (khz % 1f == 0f) "${khz.toInt()}k" else String.format(Locale.US, "%.1fk", khz)
    }
    else -> "${freqHz}Hz"
}
