package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.playback.EqBand
import com.example.ui.components.tactilePress
import com.example.ui.state.PlayerCallbacks
import com.example.ui.state.PlayerUiState
import com.example.ui.theme.ThemeTokens
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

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
    val dspInteractive = !eq.directBypassEnabled
    val dspDimAlpha by animateFloatAsState(
        targetValue = if (dspInteractive) 1.0f else 0.42f,
        animationSpec = ThemeTokens.fluidSpring(),
        label = "dsp_bypass_dim",
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ThemeTokens.OledBlack)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(bottom = bottomDockClearance + 20.dp)
            .testTag("equalizer_screen"),
    ) {
        // Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ThemeTokens.ScreenHorizontalPadding, vertical = 12.dp),
        ) {
            Text(
                text = "Audio DSP",
                color = ThemeTokens.TextPrimary,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
            )
            Text(
                text = when {
                    eq.directBypassEnabled -> "Bit-Perfect Direct Path • DSP & ReplayGain bypassed"
                    eq.isSupported -> "Hardware DSP • Session ${eq.audioSessionId}"
                    else -> "Start playback to bind hardware DSP"
                },
                color = if (eq.directBypassEnabled) ThemeTokens.CrimsonText else ThemeTokens.TextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }

        // Master Direct / Bit-Perfect Bypass Card
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ThemeTokens.ScreenHorizontalPadding)
                .clip(RoundedCornerShape(18.dp))
                .background(ThemeTokens.ElevatedSurface)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (eq.directBypassEnabled) ThemeTokens.CrimsonAccent.copy(alpha = 0.18f)
                        else ThemeTokens.ElevatedSurfaceSecondary
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.HighQuality,
                    contentDescription = null,
                    tint = if (eq.directBypassEnabled) ThemeTokens.CrimsonAccent else ThemeTokens.TextSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Direct / Bit-Perfect Bypass",
                    color = ThemeTokens.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (eq.directBypassEnabled) {
                        "Untouched lossless output • All DSP effects disabled"
                    } else {
                        "Bypass EQ, Reverb, Preamp & ReplayGain"
                    },
                    color = ThemeTokens.TextSecondary,
                    fontSize = 12.sp,
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Switch(
                checked = eq.directBypassEnabled,
                onCheckedChange = callbacks::onSetDirectBypassEnabled,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = ThemeTokens.TextPrimary,
                    checkedTrackColor = ThemeTokens.CrimsonAccent,
                    uncheckedThumbColor = ThemeTokens.TextSecondary,
                    uncheckedTrackColor = ThemeTokens.ElevatedSurfaceSecondary,
                    uncheckedBorderColor = ThemeTokens.HairlineDivider,
                ),
                modifier = Modifier.testTag("direct_bypass_switch"),
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Equalizer, Preamp, Reverb, and Channel Balance (dimmed cleanly when Direct Bypass is ON)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = dspDimAlpha },
        ) {
            // Parametric Equalizer Card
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
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = if (dspInteractive && eq.isEnabled) ThemeTokens.CrimsonAccent else ThemeTokens.TextSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "10-Band Equalizer",
                            color = ThemeTokens.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (eq.isEnabled) {
                                "31Hz–16kHz • Auto headroom compensation"
                            } else {
                                "31Hz–16kHz • Flat response"
                            },
                            color = ThemeTokens.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                    if (eq.bands.isNotEmpty()) {
                        Text(
                            text = "Reset",
                            color = ThemeTokens.CrimsonText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .tactilePress(enabled = dspInteractive) { callbacks.onResetEqFlat() }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("eq_reset_flat_button"),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Switch(
                        checked = eq.isEnabled,
                        onCheckedChange = callbacks::onSetEqEnabled,
                        enabled = dspInteractive,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ThemeTokens.TextPrimary,
                            checkedTrackColor = ThemeTokens.CrimsonAccent,
                            uncheckedThumbColor = ThemeTokens.TextSecondary,
                            uncheckedTrackColor = ThemeTokens.ElevatedSurfaceSecondary,
                            uncheckedBorderColor = ThemeTokens.HairlineDivider,
                        ),
                        modifier = Modifier.testTag("eq_master_switch"),
                    )
                }

                if (eq.presets.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    val presetListState = rememberLazyListState()
                    androidx.compose.runtime.LaunchedEffect(eq.selectedPresetIndex) {
                        val idx = eq.selectedPresetIndex ?: return@LaunchedEffect
                        if (idx in eq.presets.indices) {
                            presetListState.animateScrollToItem(idx)
                        }
                    }
                    LazyRow(
                        state = presetListState,
                        contentPadding = PaddingValues(vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.testTag("eq_presets_row"),
                    ) {
                        itemsIndexed(eq.presets) { index, name ->
                            val isSelected = eq.selectedPresetIndex == index
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        if (isSelected) ThemeTokens.CrimsonFill
                                        else ThemeTokens.ElevatedSurfaceSecondary
                                    )
                                    .tactilePress(enabled = dspInteractive) { callbacks.onApplyEqPreset(index) }
                                    .padding(horizontal = 13.dp, vertical = 7.dp)
                                    .testTag("eq_preset_chip_$index"),
                            ) {
                                Text(
                                    text = name,
                                    color = ThemeTokens.TextPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (eq.bands.isEmpty()) {
                    Text(
                        text = "Loading 10-band equalizer...",
                        color = ThemeTokens.TextSecondary,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                } else {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp),
                    ) {
                        val minPerBandWidth = 52.dp
                        val totalNeeded = minPerBandWidth * eq.bands.size
                        val useEvenFill = maxWidth >= totalNeeded
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(210.dp)
                                .then(
                                    if (!useEvenFill) Modifier.horizontalScroll(rememberScrollState())
                                    else Modifier
                                ),
                            horizontalArrangement = if (useEvenFill) Arrangement.SpaceEvenly else Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            eq.bands.forEach { band ->
                                VerticalEqFader(
                                    band = band,
                                    minMb = eq.minBandLevelMb,
                                    maxMb = eq.maxBandLevelMb,
                                    enabled = dspInteractive && eq.isEnabled,
                                    onLevelChanged = { level -> callbacks.onSetEqBandLevel(band.index, level) },
                                    modifier = (if (useEvenFill) Modifier.weight(1f) else Modifier.width(minPerBandWidth))
                                        .testTag("eq_band_fader_${band.index}"),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Dedicated Bass (60Hz–200Hz) & Treble (6kHz–16kHz) Tone Control Gauges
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
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            tint = if (dspInteractive && (abs(eq.bassToneDb) > 0.05f || abs(eq.trebleToneDb) > 0.05f)) {
                                ThemeTokens.CrimsonAccent
                            } else {
                                ThemeTokens.TextSecondary
                            },
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Tone Control",
                            color = ThemeTokens.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    if (abs(eq.bassToneDb) > 0.05f || abs(eq.trebleToneDb) > 0.05f) {
                        Text(
                            text = "Reset",
                            color = ThemeTokens.CrimsonText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .tactilePress(enabled = dspInteractive) {
                                    callbacks.onSetBassToneDb(0f)
                                    callbacks.onSetTrebleToneDb(0f)
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                .testTag("tone_reset_button"),
                        )
                    }
                }

                HorizontalLineGauge(
                    label = "Bass (60Hz–200Hz)",
                    readout = String.format(Locale.US, "%+.1f dB", eq.bassToneDb),
                    value = eq.bassToneDb,
                    valueRange = -12f..12f,
                    detentValue = 0f,
                    centerOrigin = true,
                    enabled = dspInteractive,
                    highlightWhenActive = abs(eq.bassToneDb) > 0.05f,
                    onValueChange = callbacks::onSetBassToneDb,
                    onResetTap = { callbacks.onSetBassToneDb(0f) },
                    testTag = "tone_bass_gauge",
                )

                HorizontalLineGauge(
                    label = "Treble (6kHz–16kHz)",
                    readout = String.format(Locale.US, "%+.1f dB", eq.trebleToneDb),
                    value = eq.trebleToneDb,
                    valueRange = -12f..12f,
                    detentValue = 0f,
                    centerOrigin = true,
                    enabled = dspInteractive,
                    highlightWhenActive = abs(eq.trebleToneDb) > 0.05f,
                    onValueChange = callbacks::onSetTrebleToneDb,
                    onResetTap = { callbacks.onSetTrebleToneDb(0f) },
                    testTag = "tone_treble_gauge",
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Preamp & Hardcoded Anti-Clipping Headroom Card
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = ThemeTokens.CrimsonAccent,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Preamp & Balance",
                        color = ThemeTokens.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                val compBadge = if (eq.autoHeadroomCompensationDb < -0.05f) {
                    String.format(Locale.US, "Auto %.1f dB", eq.autoHeadroomCompensationDb)
                } else {
                    null
                }
                HorizontalLineGauge(
                    label = "Preamp Gain",
                    readout = String.format(Locale.US, "%+.1f dB", eq.preampGainDb),
                    badge = compBadge,
                    value = eq.preampGainDb,
                    valueRange = -12f..6f,
                    detentValue = 0f,
                    centerOrigin = true,
                    enabled = dspInteractive,
                    highlightWhenActive = abs(eq.preampGainDb) > 0.05f,
                    onValueChange = callbacks::onSetPreampGainDb,
                    onResetTap = { callbacks.onSetPreampGainDb(0f) },
                    testTag = "preamp_gain_gauge",
                )

                val balanceLabel = when {
                    abs(eq.channelBalance) < 0.02f -> "Center (0)"
                    eq.channelBalance < 0f -> "L ${(abs(eq.channelBalance) * 100f).roundToInt()}%"
                    else -> "R ${(eq.channelBalance * 100f).roundToInt()}%"
                }
                HorizontalLineGauge(
                    label = "Channel Balance",
                    readout = balanceLabel,
                    value = eq.channelBalance,
                    valueRange = -1f..1f,
                    detentValue = 0f,
                    centerOrigin = true,
                    enabled = dspInteractive,
                    highlightWhenActive = abs(eq.channelBalance) >= 0.02f,
                    onValueChange = callbacks::onSetChannelBalance,
                    onResetTap = { callbacks.onSetChannelBalance(0f) },
                    testTag = "channel_balance_gauge",
                )

                Text(
                    text = if (eq.dynamicsSupported) {
                        "Anti-clipping limiter active (-0.5 dB ceiling, 10:1)"
                    } else {
                        "Software headroom protection active"
                    },
                    color = ThemeTokens.TextSecondary,
                    fontSize = 11.5.sp,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Pure-Kotlin Freeverb Stereo Reverb Line Gauges Card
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
                            tint = if (dspInteractive && eq.reverbMix > 0f) {
                                ThemeTokens.CrimsonAccent
                            } else {
                                ThemeTokens.TextSecondary
                            },
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Stereo Reverb (Freeverb)",
                            color = ThemeTokens.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = if (eq.reverbMix <= 0f) "Dry" else "${(eq.reverbMix * 100f).roundToInt()}% Wet",
                        color = if (eq.reverbMix > 0f) ThemeTokens.CrimsonText else ThemeTokens.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                }

                HorizontalLineGauge(
                    label = "Wet / Dry Mix",
                    readout = "${(eq.reverbMix * 100f).roundToInt()}%",
                    value = eq.reverbMix,
                    valueRange = 0f..1f,
                    enabled = dspInteractive,
                    highlightWhenActive = eq.reverbMix > 0f,
                    onValueChange = callbacks::onSetReverbMix,
                    onResetTap = { callbacks.onSetReverbMix(0f) },
                    testTag = "reverb_mix_gauge",
                )

                HorizontalLineGauge(
                    label = "Room Size",
                    readout = "${(eq.reverbRoomSize * 100f).roundToInt()}%",
                    value = eq.reverbRoomSize,
                    valueRange = 0f..1f,
                    enabled = dspInteractive,
                    highlightWhenActive = eq.reverbMix > 0f,
                    onValueChange = callbacks::onSetReverbRoomSize,
                    onResetTap = { callbacks.onSetReverbRoomSize(0.55f) },
                    testTag = "reverb_room_size_gauge",
                )

                HorizontalLineGauge(
                    label = "Warmth / Damping",
                    readout = "${(eq.reverbDamping * 100f).roundToInt()}%",
                    value = eq.reverbDamping,
                    valueRange = 0f..1f,
                    enabled = dspInteractive,
                    highlightWhenActive = eq.reverbMix > 0f,
                    onValueChange = callbacks::onSetReverbDamping,
                    onResetTap = { callbacks.onSetReverbDamping(0.45f) },
                    testTag = "reverb_damping_gauge",
                )

                HorizontalLineGauge(
                    label = "Stereo Width",
                    readout = "${(eq.reverbStereoWidth * 100f).roundToInt()}%",
                    value = eq.reverbStereoWidth,
                    valueRange = 0f..1f,
                    enabled = dspInteractive,
                    highlightWhenActive = eq.reverbMix > 0f,
                    onValueChange = callbacks::onSetReverbStereoWidth,
                    onResetTap = { callbacks.onSetReverbStereoWidth(0.85f) },
                    testTag = "reverb_stereo_width_gauge",
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Playback Speed Card (always interactive, independent of Direct Bypass)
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
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Speed,
                        contentDescription = null,
                        tint = if (abs(eq.playbackSpeed - 1.0f) > 0.01f) {
                            ThemeTokens.CrimsonAccent
                        } else {
                            ThemeTokens.TextSecondary
                        },
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Playback Speed",
                        color = ThemeTokens.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(ThemeTokens.ElevatedSurfaceSecondary)
                        .tactilePress { callbacks.onSetPlaybackSpeed(1.0f) }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .testTag("playback_speed_reset_chip"),
                ) {
                    Text(
                        text = if (abs(eq.playbackSpeed - 1.0f) < 0.01f) "1.00x" else "Reset 1.00x",
                        color = if (abs(eq.playbackSpeed - 1.0f) > 0.01f) {
                            ThemeTokens.CrimsonText
                        } else {
                            ThemeTokens.TextSecondary
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                }
            }

            HorizontalLineGauge(
                label = "Tempo",
                readout = String.format(Locale.US, "%.2fx", eq.playbackSpeed),
                value = eq.playbackSpeed,
                valueRange = 0.50f..1.50f,
                detentValue = 1.00f,
                centerOrigin = true,
                enabled = true,
                highlightWhenActive = abs(eq.playbackSpeed - 1.00f) > 0.01f,
                onValueChange = callbacks::onSetPlaybackSpeed,
                onResetTap = { callbacks.onSetPlaybackSpeed(1.00f) },
                testTag = "playback_speed_gauge",
            )
        }

        AnimatedVisibility(
            visible = !state.isIgnoringBatteryOptimizations,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Column {
                Spacer(modifier = Modifier.height(14.dp))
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
                            tint = ThemeTokens.CrimsonAccent,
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
                                text = "Battery optimization is active. OriginOS may terminate paused audio sessions.",
                                color = ThemeTokens.TextSecondary,
                                fontSize = 12.sp,
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(ThemeTokens.CrimsonFill)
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
}

@Composable
private fun HorizontalLineGauge(
    label: String,
    readout: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
    detentValue: Float? = null,
    centerOrigin: Boolean = false,
    enabled: Boolean = true,
    highlightWhenActive: Boolean = false,
    onResetTap: (() -> Unit)? = null,
    testTag: String = "",
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestValue by rememberUpdatedState(value)
    val latestRange by rememberUpdatedState(valueRange)
    val latestDetent by rememberUpdatedState(detentValue)

    var trackWidthPx by remember { mutableIntStateOf(1) }
    var lastHapticBucket by remember { mutableIntStateOf(-1) }
    var dragValue by remember { mutableFloatStateOf(value) }

    val minVal = valueRange.start
    val maxVal = valueRange.endInclusive
    val span = (maxVal - minVal).coerceAtLeast(0.0001f)
    val fraction = ((value - minVal) / span).coerceIn(0f, 1f)
    val detentFraction = detentValue?.let { ((it - minVal) / span).coerceIn(0f, 1f) }

    fun applyRelativeDelta(dragAmountX: Float) {
        val range = latestRange
        val rangeMin = range.start
        val rangeMax = range.endInclusive
        val rangeSpan = (rangeMax - rangeMin).coerceAtLeast(0.0001f)

        val padPx = with(density) { 10.dp.toPx() }
        val usable = (trackWidthPx.toFloat() - padPx * 2f).coerceAtLeast(1f)
        val deltaValue = (dragAmountX / usable) * rangeSpan
        dragValue = (dragValue + deltaValue).coerceIn(rangeMin, rangeMax)

        var emitted = dragValue
        val detent = latestDetent
        val norm = ((dragValue - rangeMin) / rangeSpan).coerceIn(0f, 1f)
        if (detent != null && abs(dragValue - detent) <= rangeSpan * 0.025f) {
            emitted = detent
            val detentBucket = 999
            if (lastHapticBucket != detentBucket) {
                lastHapticBucket = detentBucket
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        } else {
            val bucket = (norm * 20f).roundToInt()
            if (bucket != lastHapticBucket) {
                lastHapticBucket = bucket
                if (bucket == 0 || bucket == 20) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
        }
        latestOnValueChange(emitted.coerceIn(rangeMin, rangeMax))
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = label,
                    color = if (enabled) ThemeTokens.TextPrimary else ThemeTokens.TextSecondary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                )
                if (badge != null) {
                    Text(
                        text = badge,
                        color = ThemeTokens.CrimsonText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(ThemeTokens.CrimsonAccent.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }

            Text(
                text = readout,
                color = if (highlightWhenActive && enabled) ThemeTokens.CrimsonText else ThemeTokens.TextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                style = TextStyle(fontFeatureSettings = "tnum"),
                modifier = if (onResetTap != null && enabled) {
                    Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .tactilePress(onClick = onResetTap)
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                } else {
                    Modifier
                },
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1) }
                .semantics(mergeDescendants = true) {
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = value.coerceIn(minVal, maxVal),
                        range = minVal..maxVal,
                    )
                    stateDescription = readout
                    if (!enabled) {
                        disabled()
                    } else {
                        setProgress { targetFraction ->
                            val clamped = targetFraction.coerceIn(0f, 1f)
                            val range = latestRange
                            val rangeSpan = (range.endInclusive - range.start).coerceAtLeast(0.0001f)
                            latestOnValueChange((range.start + clamped * rangeSpan).coerceIn(range.start, range.endInclusive))
                            true
                        }
                    }
                }
                .pointerInput(enabled, minVal, maxVal) {
                    if (!enabled) return@pointerInput
                    detectTapGestures(
                        onDoubleTap = {
                            if (onResetTap != null) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onResetTap()
                            }
                        },
                    )
                }
                .pointerInput(enabled, minVal, maxVal) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = {
                            dragValue = latestValue
                            lastHapticBucket = -1
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            applyRelativeDelta(dragAmount)
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val padX = 10.dp.toPx()
                val usableW = (size.width - padX * 2f).coerceAtLeast(1f)
                val centerY = size.height / 2f
                val trackH = 4.dp.toPx()

                drawRoundRect(
                    color = ThemeTokens.ElevatedSurfaceSecondary,
                    topLeft = Offset(padX, centerY - trackH / 2f),
                    size = Size(usableW, trackH),
                    cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
                )

                detentFraction?.let { dFrac ->
                    val detentX = padX + dFrac * usableW
                    drawLine(
                        color = Color.White.copy(alpha = 0.25f),
                        start = Offset(detentX, centerY - 6.dp.toPx()),
                        end = Offset(detentX, centerY + 6.dp.toPx()),
                        strokeWidth = 1.5.dp.toPx(),
                    )
                }

                val thumbX = padX + fraction * usableW
                val originX = if (centerOrigin && detentFraction != null) {
                    padX + detentFraction * usableW
                } else {
                    padX
                }
                val activeLeft = minOf(originX, thumbX)
                val activeWidth = abs(thumbX - originX)
                if (activeWidth > 0.5f) {
                    drawRoundRect(
                        color = if (enabled) ThemeTokens.CrimsonAccent else ThemeTokens.TextSecondary,
                        topLeft = Offset(activeLeft, centerY - trackH / 2f),
                        size = Size(activeWidth, trackH),
                        cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
                    )
                }

                drawCircle(
                    color = Color.Black.copy(alpha = 0.35f),
                    radius = 10.dp.toPx(),
                    center = Offset(thumbX, centerY),
                )
                drawCircle(
                    color = if (enabled) ThemeTokens.TextPrimary else ThemeTokens.TextSecondary,
                    radius = 8.dp.toPx(),
                    center = Offset(thumbX, centerY),
                )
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
    val density = LocalDensity.current
    val latestOnLevelChanged by rememberUpdatedState(onLevelChanged)
    val latestLevelMb by rememberUpdatedState(band.levelMb)
    var trackHeightPx by remember { mutableIntStateOf(1) }
    var dragMb by remember(band.index) { mutableFloatStateOf(band.levelMb.toFloat()) }

    val range = (maxMb - minMb).toFloat().coerceAtLeast(1f)
    val fraction = ((band.levelMb - minMb) / range).coerceIn(0f, 1f)
    val dbLabel = String.format(Locale.US, "%+.0f", band.levelMb / 100f)

    fun applyRelativeVerticalDelta(dragAmountY: Float) {
        val padY = with(density) { 10.dp.toPx() }
        val usableH = (trackHeightPx.toFloat() - padY * 2f).coerceAtLeast(1f)
        val deltaMb = -(dragAmountY / usableH) * range
        dragMb = (dragMb + deltaMb).coerceIn(minMb.toFloat(), maxMb.toFloat())
        val snappedMb = if (abs(dragMb) < 75f) {
            if (latestLevelMb != 0.toShort()) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            0.toShort()
        } else {
            dragMb.roundToInt().coerceIn(minMb.toInt(), maxMb.toInt()).toShort()
        }
        latestOnLevelChanged(snappedMb)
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
                .width(48.dp)
                .onSizeChanged { trackHeightPx = it.height.coerceAtLeast(1) }
                .semantics(mergeDescendants = true) {
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = band.levelMb.toFloat().coerceIn(minMb.toFloat(), maxMb.toFloat()),
                        range = minMb.toFloat()..maxMb.toFloat(),
                    )
                    stateDescription = "${dbLabel}dB"
                    if (!enabled) {
                        disabled()
                    } else {
                        setProgress { targetFraction ->
                            val clamped = targetFraction.coerceIn(0f, 1f)
                            val targetMb = (minMb + clamped * range)
                                .roundToInt()
                                .coerceIn(minMb.toInt(), maxMb.toInt())
                                .toShort()
                            latestOnLevelChanged(targetMb)
                            true
                        }
                    }
                }
                .pointerInput(enabled, minMb, maxMb) {
                    if (!enabled) return@pointerInput
                    detectTapGestures(
                        onDoubleTap = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            latestOnLevelChanged(0.toShort())
                        },
                    )
                }
                .pointerInput(enabled, minMb, maxMb) {
                    if (!enabled) return@pointerInput
                    detectVerticalDragGestures(
                        onDragStart = { dragMb = latestLevelMb.toFloat() },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            applyRelativeVerticalDelta(dragAmount)
                        },
                    )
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

                drawRoundRect(
                    color = ThemeTokens.ElevatedSurfaceSecondary,
                    topLeft = Offset(centerX - trackW / 2f, padY),
                    size = Size(trackW, usableH),
                    cornerRadius = CornerRadius(trackW / 2f, trackW / 2f),
                )

                val topY = minOf(thumbY, zeroY)
                val spanH = abs(thumbY - zeroY)
                drawRoundRect(
                    color = if (enabled) ThemeTokens.CrimsonAccent else ThemeTokens.TextSecondary,
                    topLeft = Offset(centerX - trackW / 2f, topY),
                    size = Size(trackW, spanH),
                    cornerRadius = CornerRadius(trackW / 2f, trackW / 2f),
                )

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
