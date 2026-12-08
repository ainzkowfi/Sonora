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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
                color = if (eq.directBypassEnabled) ThemeTokens.CrimsonAccent else ThemeTokens.TextSecondary,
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
                        "Bypass EQ, Reverb, Stereo Expand & ReplayGain"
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

        // Equalizer + Preamp / Limiter + Parametric Bands + Bass Boost (dimmed cleanly when Direct Bypass is ON)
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
                            text = "Equalizer",
                            color = ThemeTokens.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (eq.isEnabled) "Active with auto headroom compensation" else "Flat response",
                            color = ThemeTokens.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                    if (eq.bands.isNotEmpty()) {
                        Text(
                            text = "Reset",
                            color = ThemeTokens.CrimsonAccent,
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
                    LazyRow(
                        contentPadding = PaddingValues(vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(eq.presets) { index, name ->
                            val isSelected = eq.selectedPresetIndex == index
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        if (isSelected) ThemeTokens.CrimsonAccent
                                        else ThemeTokens.ElevatedSurfaceSecondary
                                    )
                                    .tactilePress(enabled = dspInteractive) { callbacks.onApplyEqPreset(index) }
                                    .padding(horizontal = 13.dp, vertical = 7.dp),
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
                        text = "Play any track to initialize the hardware equalizer bands.",
                        color = ThemeTokens.TextSecondary,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(205.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        eq.bands.forEach { band ->
                            VerticalEqFader(
                                band = band,
                                minMb = eq.minBandLevelMb,
                                maxMb = eq.maxBandLevelMb,
                                enabled = dspInteractive && eq.isEnabled,
                                onLevelChanged = { level -> callbacks.onSetEqBandLevel(band.index, level) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = ThemeTokens.HairlineDivider, thickness = ThemeTokens.DividerThickness)
                Spacer(modifier = Modifier.height(10.dp))

                HorizontalLineGauge(
                    label = "Bass Boost",
                    readout = "${(eq.bassBoostStrength / 10)}%",
                    value = eq.bassBoostStrength.toFloat(),
                    valueRange = 0f..1000f,
                    enabled = dspInteractive && eq.isEnabled && eq.bassBoostSupported,
                    highlightWhenActive = eq.bassBoostStrength > 0,
                    onValueChange = { value -> callbacks.onSetBassBoost(value.roundToInt().toShort()) },
                    testTag = "bass_boost_gauge",
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Preamp & Anti-Clipping Limiter Card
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
                        text = "Preamp & Headroom",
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

                HorizontalDivider(color = ThemeTokens.HairlineDivider, thickness = ThemeTokens.DividerThickness)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Anti-Clipping Limiter",
                            color = ThemeTokens.TextPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = if (eq.dynamicsSupported) {
                                "Prevents volume jumps & digital peaks (-0.5 dB ceiling)"
                            } else {
                                "Software headroom fallback active"
                            },
                            color = ThemeTokens.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Switch(
                        checked = eq.limiterEnabled,
                        onCheckedChange = callbacks::onSetLimiterEnabled,
                        enabled = dspInteractive,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ThemeTokens.TextPrimary,
                            checkedTrackColor = ThemeTokens.CrimsonAccent,
                            uncheckedThumbColor = ThemeTokens.TextSecondary,
                            uncheckedTrackColor = ThemeTokens.ElevatedSurfaceSecondary,
                            uncheckedBorderColor = ThemeTokens.HairlineDivider,
                        ),
                        modifier = Modifier.testTag("anti_clipping_limiter_switch"),
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Environmental Reverb Line Gauges Card (Replaces old discrete Presets)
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
                            tint = if (dspInteractive && eq.reverbMix > 0.005f) {
                                ThemeTokens.CrimsonAccent
                            } else {
                                ThemeTokens.TextSecondary
                            },
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Environmental Reverb",
                            color = ThemeTokens.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = if (eq.reverbMix <= 0.005f) "Dry" else "${(eq.reverbMix * 100f).roundToInt()}% Wet",
                        color = if (eq.reverbMix > 0.005f) ThemeTokens.CrimsonAccent else ThemeTokens.TextSecondary,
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
                    enabled = dspInteractive && (eq.reverbSupported || eq.audioSessionId == 0),
                    highlightWhenActive = eq.reverbMix > 0.005f,
                    onValueChange = callbacks::onSetReverbMix,
                    onResetTap = { callbacks.onSetReverbMix(0f) },
                    testTag = "reverb_mix_gauge",
                )

                HorizontalLineGauge(
                    label = "Room Size / Decay",
                    readout = String.format(Locale.US, "%.1fs", eq.reverbDecaySec),
                    value = eq.reverbDecaySec,
                    valueRange = 0.1f..6.0f,
                    enabled = dspInteractive && (eq.reverbSupported || eq.audioSessionId == 0),
                    highlightWhenActive = eq.reverbMix > 0.005f,
                    onValueChange = callbacks::onSetReverbDecaySec,
                    testTag = "reverb_decay_gauge",
                )

                HorizontalLineGauge(
                    label = "Diffusion",
                    readout = "${(eq.reverbDiffusion * 100f).roundToInt()}%",
                    value = eq.reverbDiffusion,
                    valueRange = 0f..1f,
                    enabled = dspInteractive && (eq.reverbSupported || eq.audioSessionId == 0),
                    highlightWhenActive = eq.reverbMix > 0.005f,
                    onValueChange = callbacks::onSetReverbDiffusion,
                    testTag = "reverb_diffusion_gauge",
                )

                HorizontalLineGauge(
                    label = "Warmth / HF Damping",
                    readout = "${(eq.reverbWarmth * 100f).roundToInt()}%",
                    value = eq.reverbWarmth,
                    valueRange = 0f..1f,
                    enabled = dspInteractive && (eq.reverbSupported || eq.audioSessionId == 0),
                    highlightWhenActive = eq.reverbMix > 0.005f,
                    onValueChange = callbacks::onSetReverbWarmth,
                    testTag = "reverb_warmth_gauge",
                )

                if (eq.audioSessionId != 0 && !eq.reverbSupported) {
                    Text(
                        text = "Environmental reverb is unavailable on this audio output.",
                        color = ThemeTokens.TextSecondary,
                        fontSize = 12.sp,
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Stereo Expand & Channel Balance Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ThemeTokens.ScreenHorizontalPadding)
                    .clip(RoundedCornerShape(18.dp))
                    .background(ThemeTokens.ElevatedSurface)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Stereo & Balance",
                    color = ThemeTokens.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )

                HorizontalLineGauge(
                    label = "Stereo Expand",
                    readout = "${(eq.stereoExpandStrength * 100f).roundToInt()}%",
                    value = eq.stereoExpandStrength,
                    valueRange = 0f..1f,
                    enabled = dspInteractive && (eq.stereoExpandSupported || eq.audioSessionId == 0),
                    highlightWhenActive = eq.stereoExpandStrength > 0.01f,
                    onValueChange = callbacks::onSetStereoExpand,
                    onResetTap = { callbacks.onSetStereoExpand(0f) },
                    testTag = "stereo_expand_gauge",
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
                            ThemeTokens.CrimsonAccent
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
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestRange by rememberUpdatedState(valueRange)
    val latestDetent by rememberUpdatedState(detentValue)

    var trackWidthPx by remember { mutableIntStateOf(1) }
    var lastHapticBucket by remember { mutableIntStateOf(-1) }

    val minVal = valueRange.start
    val maxVal = valueRange.endInclusive
    val span = (maxVal - minVal).coerceAtLeast(0.0001f)
    val fraction = ((value - minVal) / span).coerceIn(0f, 1f)
    val detentFraction = detentValue?.let { ((it - minVal) / span).coerceIn(0f, 1f) }

    fun updateFromX(xPx: Float) {
        val range = latestRange
        val rangeMin = range.start
        val rangeMax = range.endInclusive
        val rangeSpan = (rangeMax - rangeMin).coerceAtLeast(0.0001f)

        val padPx = 12f
        val usable = (trackWidthPx.toFloat() - padPx * 2f).coerceAtLeast(1f)
        val norm = ((xPx - padPx) / usable).coerceIn(0f, 1f)
        var next = rangeMin + norm * rangeSpan

        val detent = latestDetent
        if (detent != null && abs(next - detent) <= rangeSpan * 0.03f) {
            next = detent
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
        latestOnValueChange(next.coerceIn(rangeMin, rangeMax))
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
                        color = ThemeTokens.CrimsonAccent,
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
                color = if (highlightWhenActive && enabled) ThemeTokens.CrimsonAccent else ThemeTokens.TextSecondary,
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
                .height(34.dp)
                .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1) }
                .pointerInput(enabled, minVal, maxVal) {
                    if (!enabled) return@pointerInput
                    detectTapGestures(
                        onDoubleTap = {
                            if (onResetTap != null) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onResetTap()
                            }
                        },
                        onTap = { offset -> updateFromX(offset.x) },
                    )
                }
                .pointerInput(enabled, minVal, maxVal) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { offset -> updateFromX(offset.x) },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            updateFromX(change.position.x)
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

                // Inactive rail
                drawRoundRect(
                    color = ThemeTokens.ElevatedSurfaceSecondary,
                    topLeft = Offset(padX, centerY - trackH / 2f),
                    size = Size(usableW, trackH),
                    cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
                )

                // Optional center / 1.0x detent tick mark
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

                // Thumb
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
    var trackHeightPx by remember { mutableIntStateOf(1) }

    val range = (maxMb - minMb).toFloat().coerceAtLeast(1f)
    val fraction = ((band.levelMb - minMb) / range).coerceIn(0f, 1f)
    val dbLabel = String.format(Locale.US, "%+.0f", band.levelMb / 100f)

    fun updateFromY(yPx: Float) {
        val norm = 1f - (yPx / trackHeightPx.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
        val rawMb = minMb + (norm * range)
        val snappedMb = if (abs(rawMb) < 75f) {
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
