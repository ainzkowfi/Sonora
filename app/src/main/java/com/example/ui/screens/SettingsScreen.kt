package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.MediaStoreScanner
import com.example.ui.components.tactilePress
import com.example.ui.state.PlayerCallbacks
import com.example.ui.state.PlayerUiState
import com.example.ui.theme.ThemeTokens
import java.util.Locale

private data class FolderExclusionToggleItem(
    val path: String,
    val name: String,
    val trackCount: Int,
    val isExcluded: Boolean,
)

@Composable
fun SettingsScreen(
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

    val folderToggleItems = remember(state.allDeviceFolders, state.excludedFolders) {
        val excludedPaths = state.excludedFolders.map {
            MediaStoreScanner.normalizeFolderPath(it.folderPath)
        }.toSet()
        val deviceByPath = state.allDeviceFolders.associateBy {
            MediaStoreScanner.normalizeFolderPath(it.path)
        }
        val combinedPaths = linkedSetOf<String>().apply {
            state.allDeviceFolders.forEach { add(MediaStoreScanner.normalizeFolderPath(it.path)) }
            state.excludedFolders.forEach { add(MediaStoreScanner.normalizeFolderPath(it.folderPath)) }
        }
        combinedPaths.map { path ->
            val deviceFolder = deviceByPath[path]
            val excludedEntity = state.excludedFolders.firstOrNull {
                MediaStoreScanner.normalizeFolderPath(it.folderPath) == path
            }
            FolderExclusionToggleItem(
                path = path,
                name = deviceFolder?.name ?: excludedEntity?.folderName?.ifBlank { null } ?: path.substringAfterLast('/'),
                trackCount = deviceFolder?.trackCount ?: 0,
                isExcluded = path in excludedPaths,
            )
        }.sortedWith(
            compareByDescending<FolderExclusionToggleItem> { it.isExcluded }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        )
    }

    val excludedCount = folderToggleItems.count { it.isExcluded }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ThemeTokens.OledBlack)
            .statusBarsPadding()
            .testTag("settings_screen"),
        contentPadding = PaddingValues(bottom = bottomDockClearance + 16.dp),
    ) {
        item(key = "settings_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ThemeTokens.ScreenHorizontalPadding, vertical = 12.dp),
            ) {
                Text(
                    text = "Settings",
                    color = ThemeTokens.TextPrimary,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp,
                )
                Text(
                    text = "Playback, library & OriginOS preferences",
                    color = ThemeTokens.TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        // Section 1: OriginOS Background Survival
        item(key = "originos_survival_section") {
            SettingsSectionLabel(title = "ORIGINOS BACKGROUND SURVIVAL")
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
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                            text = if (state.isIgnoringBatteryOptimizations) {
                                "Unrestricted Battery Active"
                            } else {
                                "Battery Optimization Enabled"
                            },
                            color = ThemeTokens.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (state.isIgnoringBatteryOptimizations) {
                                "OriginOS keeps paused lossless playback and lock-screen controls alive."
                            } else {
                                "OriginOS may kill paused audio services in the background."
                            },
                            color = ThemeTokens.TextSecondary,
                            fontSize = 13.sp,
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
                            .padding(vertical = 12.dp)
                            .testTag("settings_battery_optimization_button"),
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
            Spacer(modifier = Modifier.height(20.dp))
        }

        // Section 2: Playback & Audio (ReplayGain + BT/Wired Auto-Resume)
        item(key = "playback_audio_section") {
            SettingsSectionLabel(title = "PLAYBACK & AUDIO")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ThemeTokens.ScreenHorizontalPadding)
                    .clip(RoundedCornerShape(18.dp))
                    .background(ThemeTokens.ElevatedSurface),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Equalizer,
                        contentDescription = null,
                        tint = if (state.replayGainEnabled) ThemeTokens.CrimsonAccent else ThemeTokens.TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "ReplayGain Normalization",
                            color = ThemeTokens.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        val rgSubtitle = when {
                            !state.replayGainEnabled -> "Disabled • Play tracks at native master level"
                            state.activeReplayGainDb != null -> String.format(
                                Locale.US,
                                "Active track: %+.2f dB gain tag",
                                state.activeReplayGainDb,
                            )
                            else -> "Automatically balances loudness from FLAC & ID3 tags"
                        }
                        Text(
                            text = rgSubtitle,
                            color = ThemeTokens.TextSecondary,
                            fontSize = 12.sp,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Switch(
                        checked = state.replayGainEnabled,
                        onCheckedChange = callbacks::setReplayGainEnabled,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ThemeTokens.TextPrimary,
                            checkedTrackColor = ThemeTokens.CrimsonAccent,
                            uncheckedThumbColor = ThemeTokens.TextPrimary,
                            uncheckedTrackColor = ThemeTokens.ElevatedSurfaceSecondary,
                            uncheckedBorderColor = ThemeTokens.HairlineDivider,
                        ),
                        modifier = Modifier.testTag("settings_replay_gain_switch"),
                    )
                }

                SettingsInfoDivider()

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BluetoothAudio,
                        contentDescription = null,
                        tint = if (state.bluetoothAutoResumeEnabled) ThemeTokens.CrimsonAccent else ThemeTokens.TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Bluetooth / Wired Auto-Resume",
                            color = ThemeTokens.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Resume paused queue when headphones or USB DAC reconnect",
                            color = ThemeTokens.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Switch(
                        checked = state.bluetoothAutoResumeEnabled,
                        onCheckedChange = callbacks::setBluetoothAutoResumeEnabled,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ThemeTokens.TextPrimary,
                            checkedTrackColor = ThemeTokens.CrimsonAccent,
                            uncheckedThumbColor = ThemeTokens.TextPrimary,
                            uncheckedTrackColor = ThemeTokens.ElevatedSurfaceSecondary,
                            uncheckedBorderColor = ThemeTokens.HairlineDivider,
                        ),
                        modifier = Modifier.testTag("settings_bluetooth_autoresume_switch"),
                    )
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
        }

        // Section 3: Local Storage Library Rescan
        item(key = "storage_rescan_section") {
            SettingsSectionLabel(title = "LOCAL LIBRARY")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ThemeTokens.ScreenHorizontalPadding)
                    .clip(RoundedCornerShape(18.dp))
                    .background(ThemeTokens.ElevatedSurface),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Local Storage",
                            color = ThemeTokens.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (state.isScanning) {
                                "Scanning audio files across device storage..."
                            } else {
                                "${state.tracks.size} songs across ${state.folders.size} folders (15s+)"
                            },
                            color = ThemeTokens.TextSecondary,
                            fontSize = 13.sp,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .background(ThemeTokens.ElevatedSurfaceSecondary)
                            .tactilePress(enabled = !state.isScanning) { callbacks.onRefreshLibrary() }
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                            .testTag("settings_rescan_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (state.isScanning) {
                            CircularProgressIndicator(
                                color = ThemeTokens.CrimsonAccent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    tint = ThemeTokens.CrimsonAccent,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Rescan",
                                    color = ThemeTokens.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
        }

        // Section 3: Excluded Folders (Folder Auto-Exclusion Blacklist)
        item(key = "excluded_folders_section") {
            SettingsSectionLabel(
                title = if (excludedCount == 0) {
                    "EXCLUDED FOLDERS"
                } else {
                    "EXCLUDED FOLDERS ($excludedCount BLACKLISTED)"
                },
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ThemeTokens.ScreenHorizontalPadding)
                    .clip(RoundedCornerShape(18.dp))
                    .background(ThemeTokens.ElevatedSurface),
            ) {
                if (folderToggleItems.isEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOff,
                            contentDescription = null,
                            tint = ThemeTokens.TextSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "No Audio Folders Discovered",
                                color = ThemeTokens.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "Toggle folders on to exclude unwanted audio from scans and library refreshes.",
                                color = ThemeTokens.TextSecondary,
                                fontSize = 13.sp,
                            )
                        }
                    }
                } else {
                    Text(
                        text = "Turn on to auto-exclude a folder during scans and refreshes.",
                        color = ThemeTokens.TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
                    )
                    folderToggleItems.forEachIndexed { index, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (item.isExcluded) Icons.Rounded.FolderOff else Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = if (item.isExcluded) ThemeTokens.CrimsonAccent else ThemeTokens.TextSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.name,
                                    color = ThemeTokens.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val subtitle = if (item.isExcluded) {
                                    "Excluded • ${item.path}"
                                } else {
                                    "${item.trackCount} ${if (item.trackCount == 1) "song" else "songs"} • ${item.path}"
                                }
                                Text(
                                    text = subtitle,
                                    color = if (item.isExcluded) ThemeTokens.CrimsonAccent else ThemeTokens.TextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Switch(
                                checked = item.isExcluded,
                                onCheckedChange = { shouldExclude ->
                                    if (shouldExclude) {
                                        callbacks.excludeFolder(item.path, item.name)
                                    } else {
                                        callbacks.includeFolder(item.path)
                                    }
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ThemeTokens.TextPrimary,
                                    checkedTrackColor = ThemeTokens.CrimsonAccent,
                                    uncheckedThumbColor = ThemeTokens.TextPrimary,
                                    uncheckedTrackColor = ThemeTokens.ElevatedSurfaceSecondary,
                                    uncheckedBorderColor = ThemeTokens.HairlineDivider,
                                ),
                                modifier = Modifier.testTag("exclude_folder_switch_${item.name}"),
                            )
                        }
                        if (index < folderToggleItems.lastIndex) {
                            SettingsInfoDivider()
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
        }

        // Section 4: Audio Engine Info
        item(key = "audio_engine_info_section") {
            SettingsSectionLabel(title = "AUDIO ENGINE INFO")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ThemeTokens.ScreenHorizontalPadding)
                    .clip(RoundedCornerShape(18.dp))
                    .background(ThemeTokens.ElevatedSurface),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = ThemeTokens.CrimsonAccent,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "Sonora Lossless Core",
                        color = ThemeTokens.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                SettingsInfoDivider()
                SettingsInfoRow(label = "Media Engine", value = "AndroidX Media3 1.9.0")
                SettingsInfoDivider()
                SettingsInfoRow(
                    label = "FFmpeg Decoder",
                    value = "FLAC • ALAC • WAV • AIFF • APE • WV • OGG • Opus • AAC • MP3",
                )
                SettingsInfoDivider()
                SettingsInfoRow(
                    label = "Output Pipeline",
                    value = "Gapless • Audio Offload • Extension Preferred",
                )
                SettingsInfoDivider()
                SettingsInfoRow(
                    label = "DSP Session",
                    value = if (state.eqState.isSupported) {
                        "Session ${state.eqState.audioSessionId} • ${if (state.eqState.isEnabled) "EQ Active" else "Bypassed"}"
                    } else {
                        "Idle (binds on playback)"
                    },
                )
                SettingsInfoDivider()
                SettingsInfoRow(
                    label = "Active Stream",
                    value = state.activeAudioSpec?.toDisplayLabel() ?: "No track playing",
                )
            }
        }
    }
}

@Composable
private fun SettingsSectionLabel(title: String) {
    Text(
        text = title,
        color = ThemeTokens.TextSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.6.sp,
        modifier = Modifier.padding(
            start = ThemeTokens.ScreenHorizontalPadding + 4.dp,
            end = ThemeTokens.ScreenHorizontalPadding,
            bottom = 8.dp,
        ),
    )
}

@Composable
private fun SettingsInfoRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            color = ThemeTokens.TextSecondary,
            fontSize = 13.sp,
            modifier = Modifier.padding(end = 16.dp),
        )
        Text(
            text = value,
            color = ThemeTokens.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            style = TextStyle(fontFeatureSettings = "tnum"),
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

@Composable
private fun SettingsInfoDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 16.dp),
        thickness = ThemeTokens.DividerThickness,
        color = ThemeTokens.HairlineDivider,
    )
}
