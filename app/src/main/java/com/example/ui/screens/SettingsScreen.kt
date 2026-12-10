package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesomeMotion
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LinearScale
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.BuildConfig
import com.example.data.AppUpdater
import com.example.data.MediaStoreScanner
import com.example.data.ReleaseInfo
import com.example.data.UpdateCheckResult
import com.example.ui.components.tactilePress
import com.example.ui.state.PlayerCallbacks
import com.example.ui.state.PlayerUiState
import com.example.ui.state.VisualizerStyle
import com.example.ui.theme.ThemeTokens
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

private enum class SettingsDestination(
    val title: String,
    val subtitle: String,
) {
    HUB("Settings", "Audio transitions, library & system preferences"),
    AUDIO_PLAYBACK("Audio & Playback", "Gapless, crossfade, visualizer & ReplayGain"),
    LIBRARY_FOLDERS("Library & Folders", "Excluded folders, auto-ignore & local storage"),
    SYSTEM_POWER("System & Power", "Background survival & lossless engine"),
    APP_UPDATES("App Updates & About", "Version info & in-app release installer"),
}

private data class FolderExclusionToggleItem(
    val path: String,
    val name: String,
    val trackCount: Int,
    val isExcluded: Boolean,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    bottomDockClearance: Dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var currentDestination by remember { mutableStateOf(SettingsDestination.HUB) }
    var showExcludedFoldersSheet by remember { mutableStateOf(false) }

    var isCheckingUpdate by remember { mutableStateOf(false) }
    var availableRelease by remember { mutableStateOf<ReleaseInfo?>(null) }
    var updateStatusText by remember { mutableStateOf("Current version v${BuildConfig.VERSION_NAME}") }
    var isDownloadingUpdate by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var downloadedApkFile by remember { mutableStateOf<File?>(null) }

    BackHandler(enabled = currentDestination != SettingsDestination.HUB) {
        currentDestination = SettingsDestination.HUB
    }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        val apk = downloadedApkFile
        if (apk != null && AppUpdater.canRequestPackageInstalls(context)) {
            AppUpdater.installApk(context, apk).onFailure { err ->
                updateStatusText = err.message ?: "Unable to launch installer."
            }
        }
    }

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
                name = deviceFolder?.name
                    ?: excludedEntity?.folderName?.ifBlank { null }
                    ?: path.substringAfterLast('/'),
                trackCount = deviceFolder?.trackCount ?: 0,
                isExcluded = path in excludedPaths,
            )
        }.sortedWith(
            compareByDescending<FolderExclusionToggleItem> { it.isExcluded }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        )
    }

    val excludedCount = folderToggleItems.count { it.isExcluded }

    var crossfadeSliderSec by remember(state.crossfadeDurationSec) {
        mutableFloatStateOf(state.crossfadeDurationSec.toFloat())
    }
    var playPauseFadeSliderMs by remember(state.playPauseFadeMs) {
        mutableFloatStateOf(state.playPauseFadeMs.toFloat())
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ThemeTokens.OledBlack)
            .statusBarsPadding()
            .testTag("settings_screen"),
    ) {
        AnimatedContent(
            targetState = currentDestination,
            transitionSpec = {
                if (targetState != SettingsDestination.HUB) {
                    (slideInHorizontally(animationSpec = tween(260)) { it / 3 } + fadeIn(tween(220)))
                        .togetherWith(
                            slideOutHorizontally(animationSpec = tween(240)) { -it / 6 } + fadeOut(tween(180))
                        )
                } else {
                    (slideInHorizontally(animationSpec = tween(260)) { -it / 4 } + fadeIn(tween(220)))
                        .togetherWith(
                            slideOutHorizontally(animationSpec = tween(240)) { it / 3 } + fadeOut(tween(180))
                        )
                }
            },
            label = "settings_category_navigation",
        ) { destination ->
            when (destination) {
                SettingsDestination.HUB -> {
                    SettingsCategoryHub(
                        state = state,
                        excludedCount = excludedCount,
                        availableRelease = availableRelease,
                        bottomDockClearance = bottomDockClearance,
                        onOpenCategory = { target -> currentDestination = target },
                    )
                }

                SettingsDestination.AUDIO_PLAYBACK -> {
                    AudioPlaybackSettingsPage(
                        state = state,
                        callbacks = callbacks,
                        crossfadeSliderSec = crossfadeSliderSec,
                        onCrossfadeSliderChange = { crossfadeSliderSec = it },
                        playPauseFadeSliderMs = playPauseFadeSliderMs,
                        onPlayPauseFadeSliderChange = { playPauseFadeSliderMs = it },
                        bottomDockClearance = bottomDockClearance,
                        onBack = { currentDestination = SettingsDestination.HUB },
                    )
                }

                SettingsDestination.LIBRARY_FOLDERS -> {
                    LibraryFoldersSettingsPage(
                        state = state,
                        callbacks = callbacks,
                        excludedCount = excludedCount,
                        bottomDockClearance = bottomDockClearance,
                        onOpenExcludedFolders = { showExcludedFoldersSheet = true },
                        onBack = { currentDestination = SettingsDestination.HUB },
                    )
                }

                SettingsDestination.SYSTEM_POWER -> {
                    SystemPowerSettingsPage(
                        state = state,
                        callbacks = callbacks,
                        bottomDockClearance = bottomDockClearance,
                        onBack = { currentDestination = SettingsDestination.HUB },
                    )
                }

                SettingsDestination.APP_UPDATES -> {
                    AppUpdatesAboutPage(
                        isCheckingUpdate = isCheckingUpdate,
                        availableRelease = availableRelease,
                        updateStatusText = updateStatusText,
                        isDownloadingUpdate = isDownloadingUpdate,
                        downloadProgress = downloadProgress,
                        downloadedApkFile = downloadedApkFile,
                        bottomDockClearance = bottomDockClearance,
                        onBack = { currentDestination = SettingsDestination.HUB },
                        onCheckForUpdates = {
                            scope.launch {
                                isCheckingUpdate = true
                                updateStatusText = "Checking GitHub Releases..."
                                when (val res = AppUpdater.checkLatestRelease()) {
                                    is UpdateCheckResult.UpToDate -> {
                                        availableRelease = null
                                        downloadedApkFile = null
                                        updateStatusText = "Up to date (v${res.currentVersion})"
                                    }
                                    is UpdateCheckResult.UpdateAvailable -> {
                                        availableRelease = res.release
                                        downloadedApkFile = null
                                        updateStatusText = "Update available: v${res.release.versionName}"
                                    }
                                    is UpdateCheckResult.Error -> {
                                        availableRelease = null
                                        updateStatusText = res.message
                                    }
                                }
                                isCheckingUpdate = false
                            }
                        },
                        onDownloadUpdate = { release ->
                            scope.launch {
                                isDownloadingUpdate = true
                                downloadProgress = 0.01f
                                updateStatusText = "Downloading v${release.versionName}..."
                                val dlResult = AppUpdater.downloadAndInstallApk(
                                    context = context,
                                    apkUrl = release.downloadUrl,
                                    expectedSizeBytes = release.apkSizeBytes,
                                    onProgress = { p -> downloadProgress = p },
                                )
                                isDownloadingUpdate = false
                                dlResult.onSuccess { file ->
                                    downloadedApkFile = file
                                    updateStatusText = "Ready to install v${release.versionName}"
                                    if (!AppUpdater.canRequestPackageInstalls(context)) {
                                        unknownSourcesLauncher.launch(AppUpdater.createUnknownSourcesIntent(context))
                                    } else {
                                        AppUpdater.installApk(context, file).onFailure { err ->
                                            updateStatusText = err.message ?: "Unable to launch installer."
                                        }
                                    }
                                }.onFailure { err ->
                                    updateStatusText = err.message ?: "APK download failed."
                                }
                            }
                        },
                        onInstallDownloadedApk = { apk ->
                            if (!AppUpdater.canRequestPackageInstalls(context)) {
                                unknownSourcesLauncher.launch(AppUpdater.createUnknownSourcesIntent(context))
                            } else {
                                AppUpdater.installApk(context, apk).onFailure { err ->
                                    updateStatusText = err.message ?: "Unable to launch installer."
                                }
                            }
                        },
                    )
                }
            }
        }
    }

    if (showExcludedFoldersSheet) {
        ModalBottomSheet(
            onDismissRequest = { showExcludedFoldersSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = ThemeTokens.ElevatedSurface,
            contentColor = ThemeTokens.TextPrimary,
        ) {
            ExcludedFoldersManagerSheet(
                items = folderToggleItems,
                onExcludeFolder = { item -> callbacks.excludeFolder(item.path, item.name) },
                onIncludeFolder = { item -> callbacks.includeFolder(item.path) },
            )
        }
    }
}

@Composable
private fun SettingsCategoryHub(
    state: PlayerUiState,
    excludedCount: Int,
    availableRelease: ReleaseInfo?,
    bottomDockClearance: Dp,
    onOpenCategory: (SettingsDestination) -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_category_hub"),
        contentPadding = PaddingValues(bottom = bottomDockClearance + 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "settings_hub_header") {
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
                    text = "Audio transitions, library & system preferences",
                    color = ThemeTokens.TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        item(key = "cat_audio") {
            val crossfadeTag = if (state.crossfadeDurationSec > 0) "Crossfade ${state.crossfadeDurationSec}s" else "Gapless"
            val visTag = if (state.coverVisualizerEnabled) state.visualizerStyle.label else "Visualizer Off"
            SettingsCategoryCard(
                icon = Icons.Rounded.Tune,
                title = "Audio & Playback",
                subtitle = "$crossfadeTag • $visTag • Fade & Bluetooth",
                onClick = { onOpenCategory(SettingsDestination.AUDIO_PLAYBACK) },
                testTag = "settings_category_audio",
            )
        }

        item(key = "cat_library") {
            val folderSummary = if (excludedCount > 0) {
                "${state.tracks.size} songs • $excludedCount excluded"
            } else {
                "${state.tracks.size} songs • ${state.folders.size} folders"
            }
            SettingsCategoryCard(
                icon = Icons.Rounded.Folder,
                title = "Library & Folders",
                subtitle = "$folderSummary • Filters & rescan",
                onClick = { onOpenCategory(SettingsDestination.LIBRARY_FOLDERS) },
                testTag = "settings_category_library",
            )
        }

        item(key = "cat_system") {
            val batteryStatus = if (state.isIgnoringBatteryOptimizations) {
                "Unrestricted battery"
            } else {
                "Optimization active"
            }
            SettingsCategoryCard(
                icon = Icons.Rounded.BatteryChargingFull,
                title = "System & Power",
                subtitle = "$batteryStatus • Media3 & FFmpeg core",
                onClick = { onOpenCategory(SettingsDestination.SYSTEM_POWER) },
                testTag = "settings_category_system",
            )
        }

        item(key = "cat_updates") {
            val releaseTag = if (availableRelease != null) {
                "Update v${availableRelease.versionName} available"
            } else {
                "Version v${BuildConfig.VERSION_NAME} • GitHub Releases"
            }
            SettingsCategoryCard(
                icon = Icons.Rounded.SystemUpdate,
                title = "App Updates & About",
                subtitle = releaseTag,
                highlightSubtitle = availableRelease != null,
                onClick = { onOpenCategory(SettingsDestination.APP_UPDATES) },
                testTag = "settings_category_updates",
            )
        }
    }
}

@Composable
private fun SettingsCategoryCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    highlightSubtitle: Boolean = false,
    onClick: () -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ThemeTokens.ScreenHorizontalPadding)
            .clip(RoundedCornerShape(18.dp))
            .background(ThemeTokens.ElevatedSurface)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 18.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(ThemeTokens.CrimsonAccent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ThemeTokens.CrimsonAccent,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = ThemeTokens.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = if (highlightSubtitle) ThemeTokens.CrimsonText else ThemeTokens.TextSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = "Open $title",
            tint = ThemeTokens.TextSecondary,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun SettingsSubPageHeader(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ThemeTokens.ScreenHorizontalPadding, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(10.dp))
                .tactilePress(onClick = onBack)
                .padding(end = 10.dp, top = 4.dp, bottom = 4.dp)
                .testTag("settings_back_button"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                contentDescription = "Back to Settings",
                tint = ThemeTokens.CrimsonAccent,
                modifier = Modifier.size(24.dp),
            )
            Text(
                text = "Settings",
                color = ThemeTokens.CrimsonText,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = title,
            color = ThemeTokens.TextPrimary,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.4).sp,
        )
        Text(
            text = subtitle,
            color = ThemeTokens.TextSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun AudioPlaybackSettingsPage(
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    crossfadeSliderSec: Float,
    onCrossfadeSliderChange: (Float) -> Unit,
    playPauseFadeSliderMs: Float,
    onPlayPauseFadeSliderChange: (Float) -> Unit,
    bottomDockClearance: Dp,
    onBack: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_audio_page"),
        contentPadding = PaddingValues(bottom = bottomDockClearance + 20.dp),
    ) {
        item(key = "header") {
            SettingsSubPageHeader(
                title = SettingsDestination.AUDIO_PLAYBACK.title,
                subtitle = SettingsDestination.AUDIO_PLAYBACK.subtitle,
                onBack = onBack,
            )
        }

        item(key = "audio_card") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ThemeTokens.ScreenHorizontalPadding)
                    .clip(RoundedCornerShape(18.dp))
                    .background(ThemeTokens.ElevatedSurface),
            ) {
                val directBypassActive = state.eqState.directBypassEnabled
                val crossfadeActive = crossfadeSliderSec.roundToInt() > 0

                SettingsToggleRow(
                    icon = Icons.Rounded.LinearScale,
                    iconActive = state.gaplessPlaybackEnabled,
                    title = "Gapless Playback",
                    subtitle = when {
                        crossfadeActive -> "Blended by ${crossfadeSliderSec.roundToInt()}s Crossfade"
                        state.gaplessPlaybackEnabled -> "Zero-gap PCM handoff between consecutive tracks"
                        else -> "Standard decoder handoff between tracks"
                    },
                    checked = state.gaplessPlaybackEnabled,
                    onCheckedChange = callbacks::setGaplessPlaybackEnabled,
                    testTag = "settings_gapless_switch",
                )

                SettingsInfoDivider()

                SettingsToggleRow(
                    icon = Icons.Rounded.SkipNext,
                    iconActive = state.skipSilenceEnabled && !directBypassActive && !crossfadeActive,
                    title = "Skip Track Silence (Start & End)",
                    subtitle = when {
                        !state.skipSilenceEnabled -> "Play tracks with original leading and trailing silence"
                        directBypassActive -> "Paused while Direct / Bit-Perfect Bypass is enabled"
                        crossfadeActive -> "Paused while Crossfade is active"
                        else -> "Media3 silence compression + 8s start / 4.5s end trim (< -55 dBFS)"
                    },
                    checked = state.skipSilenceEnabled,
                    onCheckedChange = callbacks::setSkipSilenceEnabled,
                    testTag = "settings_skip_silence_switch",
                )

                SettingsInfoDivider()

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesomeMotion,
                            contentDescription = null,
                            tint = if (crossfadeSliderSec.roundToInt() > 0) ThemeTokens.CrimsonAccent else ThemeTokens.TextSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Crossfade",
                                color = ThemeTokens.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "Blend outgoing and incoming tracks smoothly",
                                color = ThemeTokens.TextSecondary,
                                fontSize = 12.sp,
                            )
                        }
                        val secDisplay = crossfadeSliderSec.roundToInt()
                        Text(
                            text = if (secDisplay == 0) "Off" else "${secDisplay}s",
                            color = if (secDisplay > 0) ThemeTokens.CrimsonText else ThemeTokens.TextSecondary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                    }
                    Slider(
                        value = crossfadeSliderSec,
                        onValueChange = onCrossfadeSliderChange,
                        onValueChangeFinished = {
                            callbacks.setCrossfadeDurationSec(crossfadeSliderSec.roundToInt())
                        },
                        valueRange = 0f..12f,
                        steps = 11,
                        colors = SliderDefaults.colors(
                            thumbColor = ThemeTokens.TextPrimary,
                            activeTrackColor = ThemeTokens.CrimsonAccent,
                            inactiveTrackColor = ThemeTokens.ElevatedSurfaceSecondary,
                            activeTickColor = Color.Transparent,
                            inactiveTickColor = Color.Transparent,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_crossfade_slider"),
                    )
                }

                SettingsInfoDivider()

                SettingsToggleRow(
                    icon = Icons.Rounded.Tune,
                    iconActive = state.playPauseFadeEnabled,
                    title = "Play / Pause Smooth Fade",
                    subtitle = if (state.playPauseFadeEnabled) {
                        "Softly ramps audio volume over ${playPauseFadeSliderMs.roundToInt()}ms"
                    } else {
                        "Instant hard play/pause switching"
                    },
                    checked = state.playPauseFadeEnabled,
                    onCheckedChange = callbacks::setPlayPauseFadeEnabled,
                    testTag = "settings_play_pause_fade_switch",
                )

                AnimatedVisibility(
                    visible = state.playPauseFadeEnabled,
                    enter = expandVertically(animationSpec = ThemeTokens.fluidSpring()) + fadeIn(),
                    exit = shrinkVertically(animationSpec = ThemeTokens.fluidSpring()) + fadeOut(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 48.dp, end = 16.dp, bottom = 10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Fade Duration",
                                color = ThemeTokens.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "${playPauseFadeSliderMs.roundToInt()} ms",
                                color = ThemeTokens.CrimsonText,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                            )
                        }
                        Slider(
                            value = playPauseFadeSliderMs,
                            onValueChange = onPlayPauseFadeSliderChange,
                            onValueChangeFinished = {
                                val snapped = ((playPauseFadeSliderMs / 50f).roundToInt() * 50).coerceIn(0, 800)
                                onPlayPauseFadeSliderChange(snapped.toFloat())
                                callbacks.setPlayPauseFadeMs(snapped)
                            },
                            valueRange = 0f..800f,
                            steps = 15,
                            colors = SliderDefaults.colors(
                                thumbColor = ThemeTokens.TextPrimary,
                                activeTrackColor = ThemeTokens.CrimsonAccent,
                                inactiveTrackColor = ThemeTokens.ElevatedSurfaceSecondary,
                                activeTickColor = Color.Transparent,
                                inactiveTickColor = Color.Transparent,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_play_pause_fade_slider"),
                        )
                    }
                }

                SettingsInfoDivider()

                val rgSubtitle = when {
                    !state.replayGainEnabled -> "Disabled • Play tracks at native master level"
                    state.activeReplayGainDb != null -> String.format(
                        Locale.US,
                        "Active track: %+.2f dB gain tag",
                        state.activeReplayGainDb,
                    )
                    else -> "Automatically balances loudness from FLAC, MP3, OGG & M4A tags"
                }
                SettingsToggleRow(
                    icon = Icons.Rounded.Equalizer,
                    iconActive = state.replayGainEnabled,
                    title = "ReplayGain Normalization",
                    subtitle = rgSubtitle,
                    checked = state.replayGainEnabled,
                    onCheckedChange = callbacks::setReplayGainEnabled,
                    testTag = "settings_replay_gain_switch",
                )

                SettingsInfoDivider()

                SettingsToggleRow(
                    icon = Icons.Rounded.BluetoothAudio,
                    iconActive = state.bluetoothAutoResumeEnabled,
                    title = "Bluetooth / Wired Auto-Resume",
                    subtitle = "Resume paused queue when headphones or USB DAC reconnect",
                    checked = state.bluetoothAutoResumeEnabled,
                    onCheckedChange = callbacks::setBluetoothAutoResumeEnabled,
                    testTag = "settings_bluetooth_autoresume_switch",
                )
            }
        }

        item(key = "visualizer_card") {
            val visContext = LocalContext.current
            var hasRecordPermission by remember {
                mutableStateOf(
                    ContextCompat.checkSelfPermission(
                        visContext,
                        Manifest.permission.RECORD_AUDIO,
                    ) == PackageManager.PERMISSION_GRANTED
                )
            }
            val recordPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission(),
            ) { granted ->
                hasRecordPermission = granted
            }

            Spacer(modifier = Modifier.height(14.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ThemeTokens.ScreenHorizontalPadding)
                    .clip(RoundedCornerShape(18.dp))
                    .background(ThemeTokens.ElevatedSurface),
            ) {
                SettingsToggleRow(
                    icon = Icons.Rounded.GraphicEq,
                    iconActive = state.coverVisualizerEnabled,
                    title = "Cover Art Audio Visualizer",
                    subtitle = when {
                        !state.coverVisualizerEnabled -> "Disabled • Cover art stays at full brightness"
                        hasRecordPermission -> "Zero-latency speaker visualizer • ${state.visualizerStyle.label}"
                        else -> "PCM spectrum mode • ${state.visualizerStyle.label}"
                    },
                    checked = state.coverVisualizerEnabled,
                    onCheckedChange = { enabled ->
                        callbacks.setCoverVisualizerEnabled(enabled)
                        if (enabled && !hasRecordPermission && visContext is android.app.Activity) {
                            runCatching { recordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                        }
                    },
                    testTag = "settings_cover_visualizer_switch",
                )

                AnimatedVisibility(
                    visible = state.coverVisualizerEnabled,
                    enter = expandVertically(animationSpec = ThemeTokens.fluidSpring()) + fadeIn(),
                    exit = shrinkVertically(animationSpec = ThemeTokens.fluidSpring()) + fadeOut(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        SettingsInfoDivider()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Visualizer Style",
                                color = ThemeTokens.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                VisualizerStyle.entries.forEach { style ->
                                    val selected = state.visualizerStyle == style
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                if (selected) ThemeTokens.CrimsonAccent.copy(alpha = 0.22f)
                                                else ThemeTokens.ElevatedSurfaceSecondary
                                            )
                                            .border(
                                                width = if (selected) 1.dp else 0.5.dp,
                                                color = if (selected) ThemeTokens.CrimsonAccent else ThemeTokens.HairlineDivider,
                                                shape = RoundedCornerShape(12.dp),
                                            )
                                            .tactilePress { callbacks.setVisualizerStyle(style) }
                                            .padding(horizontal = 8.dp, vertical = 8.dp)
                                            .testTag("settings_visualizer_style_${style.id.lowercase()}"),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = style.label,
                                            color = if (selected) ThemeTokens.TextPrimary else ThemeTokens.TextSecondary,
                                            fontSize = 12.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                            textAlign = TextAlign.Center,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryFoldersSettingsPage(
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    excludedCount: Int,
    bottomDockClearance: Dp,
    onOpenExcludedFolders: () -> Unit,
    onBack: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_library_page"),
        contentPadding = PaddingValues(bottom = bottomDockClearance + 20.dp),
    ) {
        item(key = "header") {
            SettingsSubPageHeader(
                title = SettingsDestination.LIBRARY_FOLDERS.title,
                subtitle = SettingsDestination.LIBRARY_FOLDERS.subtitle,
                onBack = onBack,
            )
        }

        item(key = "library_card") {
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
                        val minLenLabel = if (state.autoIgnoreSystemAudioEnabled) "30s+" else "15s+"
                        Text(
                            text = if (state.isScanning) {
                                "Scanning audio files across device storage..."
                            } else {
                                "${state.tracks.size} songs across ${state.folders.size} folders ($minLenLabel)"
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

                SettingsInfoDivider()

                SettingsToggleRow(
                    icon = Icons.Rounded.AutoFixHigh,
                    iconActive = state.autoIgnoreSystemAudioEnabled,
                    title = "Auto-Ignore System & App Audio",
                    subtitle = "Automatically hides .nomedia, Android/data, WhatsApp, Messenger, Recordings, Alerts & clips < 30s",
                    checked = state.autoIgnoreSystemAudioEnabled,
                    onCheckedChange = callbacks::setAutoIgnoreSystemAudioEnabled,
                    testTag = "settings_auto_ignore_switch",
                )

                SettingsInfoDivider()

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenExcludedFolders)
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("settings_excluded_folders_row"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOff,
                        contentDescription = null,
                        tint = if (excludedCount > 0) ThemeTokens.CrimsonAccent else ThemeTokens.TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Excluded Folders",
                            color = ThemeTokens.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Manage blacklisted directories",
                            color = ThemeTokens.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                    Text(
                        text = "$excludedCount hidden",
                        color = if (excludedCount > 0) ThemeTokens.CrimsonText else ThemeTokens.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Manage excluded folders",
                        tint = ThemeTokens.TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SystemPowerSettingsPage(
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    bottomDockClearance: Dp,
    onBack: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_system_page"),
        contentPadding = PaddingValues(bottom = bottomDockClearance + 20.dp),
    ) {
        item(key = "header") {
            SettingsSubPageHeader(
                title = SettingsDestination.SYSTEM_POWER.title,
                subtitle = SettingsDestination.SYSTEM_POWER.subtitle,
                onBack = onBack,
            )
        }

        item(key = "battery_survival") {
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
                                "OriginOS Background Survival"
                            },
                            color = ThemeTokens.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (state.isIgnoringBatteryOptimizations) {
                                "OriginOS keeps paused lossless playback and lock-screen controls alive."
                            } else {
                                "Battery optimization may kill paused audio services in the background."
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
                            .background(ThemeTokens.CrimsonFill)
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
            Spacer(modifier = Modifier.height(14.dp))
        }

        item(key = "audio_engine_info") {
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
                    value = when {
                        state.crossfadeDurationSec > 0 -> "Crossfade ${state.crossfadeDurationSec}s • Dual Player"
                        state.eqState.directBypassEnabled && state.gaplessPlaybackEnabled ->
                            "Gapless • Direct Bit-Perfect • PCM"
                        state.eqState.directBypassEnabled -> "Standard • Direct Bit-Perfect • PCM"
                        state.gaplessPlaybackEnabled -> "Gapless • DSP Active • Extension On"
                        else -> "Standard • Extension On"
                    },
                )
                SettingsInfoDivider()
                SettingsInfoRow(
                    label = "DSP Session",
                    value = if (state.eqState.isSupported) {
                        val dspMode = when {
                            state.eqState.directBypassEnabled -> "Direct Bypass"
                            state.eqState.isEnabled -> "EQ Active"
                            else -> "EQ Off"
                        }
                        val reverbPct = (state.eqState.reverbMix * 100f).roundToInt()
                        "Session ${state.eqState.audioSessionId} • $dspMode • Reverb $reverbPct%"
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
private fun AppUpdatesAboutPage(
    isCheckingUpdate: Boolean,
    availableRelease: ReleaseInfo?,
    updateStatusText: String,
    isDownloadingUpdate: Boolean,
    downloadProgress: Float,
    downloadedApkFile: File?,
    bottomDockClearance: Dp,
    onBack: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onDownloadUpdate: (ReleaseInfo) -> Unit,
    onInstallDownloadedApk: (File) -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_updates_page"),
        contentPadding = PaddingValues(bottom = bottomDockClearance + 20.dp),
    ) {
        item(key = "header") {
            SettingsSubPageHeader(
                title = SettingsDestination.APP_UPDATES.title,
                subtitle = SettingsDestination.APP_UPDATES.subtitle,
                onBack = onBack,
            )
        }

        item(key = "updates_card") {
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
                        imageVector = Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = ThemeTokens.CrimsonAccent,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "App Updates",
                            color = ThemeTokens.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = updateStatusText,
                            color = if (availableRelease != null) ThemeTokens.CrimsonText else ThemeTokens.TextSecondary,
                            fontSize = 12.5.sp,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                    }

                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .background(ThemeTokens.ElevatedSurfaceSecondary)
                            .tactilePress(enabled = !isCheckingUpdate && !isDownloadingUpdate, onClick = onCheckForUpdates)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("settings_check_updates_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isCheckingUpdate) {
                            CircularProgressIndicator(
                                color = ThemeTokens.CrimsonAccent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp),
                            )
                        } else {
                            Text(
                                text = "Check for Updates",
                                color = ThemeTokens.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                availableRelease?.let { release ->
                    if (release.releaseNotes.isNotBlank()) {
                        Text(
                            text = release.releaseNotes.trim(),
                            color = ThemeTokens.TextSecondary,
                            fontSize = 12.5.sp,
                            maxLines = 6,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (isDownloadingUpdate) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LinearProgressIndicator(
                                progress = { downloadProgress },
                                color = ThemeTokens.CrimsonAccent,
                                trackColor = ThemeTokens.ElevatedSurfaceSecondary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                            )
                            Text(
                                text = "Downloading APK... ${(downloadProgress * 100f).roundToInt()}%",
                                color = ThemeTokens.TextSecondary,
                                fontSize = 12.sp,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                            )
                        }
                    } else if (downloadedApkFile != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(ThemeTokens.CrimsonFill)
                                .tactilePress { onInstallDownloadedApk(downloadedApkFile) }
                                .padding(vertical = 12.dp)
                                .testTag("settings_install_update_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Install v${release.versionName}",
                                color = ThemeTokens.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(ThemeTokens.CrimsonFill)
                                .tactilePress { onDownloadUpdate(release) }
                                .padding(vertical = 12.dp)
                                .testTag("settings_download_update_button"),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloudDownload,
                                contentDescription = null,
                                tint = ThemeTokens.TextPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Download & Install v${release.versionName}",
                                color = ThemeTokens.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        item(key = "about_card") {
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
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = ThemeTokens.CrimsonAccent,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "About Sonora",
                        color = ThemeTokens.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                SettingsInfoDivider()
                SettingsInfoRow(label = "Version", value = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                SettingsInfoDivider()
                SettingsInfoRow(label = "Release Source", value = BuildConfig.GITHUB_REPO.trimStart('/'))
                SettingsInfoDivider()
                SettingsInfoRow(label = "Tag Engine", value = "Jaudiotagger 3.0.1 (FLAC / ID3v2)")
                SettingsInfoDivider()
                SettingsInfoRow(label = "UI Renderer", value = "Jetpack Compose • Prismal AGSL")
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    iconActive: Boolean,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (iconActive) ThemeTokens.CrimsonAccent else ThemeTokens.TextSecondary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = ThemeTokens.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                color = ThemeTokens.TextSecondary,
                fontSize = 12.sp,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ThemeTokens.TextPrimary,
                checkedTrackColor = ThemeTokens.CrimsonAccent,
                uncheckedThumbColor = ThemeTokens.TextPrimary,
                uncheckedTrackColor = ThemeTokens.ElevatedSurfaceSecondary,
                uncheckedBorderColor = ThemeTokens.HairlineDivider,
            ),
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
private fun ExcludedFoldersManagerSheet(
    items: List<FolderExclusionToggleItem>,
    onExcludeFolder: (FolderExclusionToggleItem) -> Unit,
    onIncludeFolder: (FolderExclusionToggleItem) -> Unit,
) {
    var filterQuery by remember { mutableStateOf("") }
    val filteredItems = remember(items, filterQuery) {
        val q = filterQuery.trim().lowercase()
        if (q.isEmpty()) {
            items
        } else {
            items.filter {
                it.name.lowercase().contains(q) || it.path.lowercase().contains(q)
            }
        }
    }
    val excludedCount = remember(items) { items.count { it.isExcluded } }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 20.dp)
            .testTag("excluded_folders_modal"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = "Excluded Folders",
                    color = ThemeTokens.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "$excludedCount hidden • ${items.size} total folders",
                    color = ThemeTokens.TextSecondary,
                    fontSize = 13.sp,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(ThemeTokens.ElevatedSurfaceSecondary)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = ThemeTokens.TextSecondary,
                modifier = Modifier.size(18.dp),
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (filterQuery.isEmpty()) {
                    Text(
                        text = "Filter folders by name or path",
                        color = ThemeTokens.TextSecondary,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = filterQuery,
                    onValueChange = { filterQuery = it },
                    singleLine = true,
                    cursorBrush = SolidColor(ThemeTokens.CrimsonAccent),
                    textStyle = TextStyle(
                        color = ThemeTokens.TextPrimary,
                        fontSize = 15.sp,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("excluded_folders_search_input"),
                )
            }
            if (filterQuery.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .tactilePress { filterQuery = "" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear filter",
                        tint = ThemeTokens.TextSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (filteredItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOff,
                        contentDescription = null,
                        tint = ThemeTokens.TextSecondary,
                        modifier = Modifier.size(36.dp),
                    )
                    Text(
                        text = "No Matching Folders",
                        color = ThemeTokens.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 440.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(ThemeTokens.ElevatedSurfaceSecondary),
            ) {
                itemsIndexed(
                    items = filteredItems,
                    key = { _, item -> item.path },
                ) { index, item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 11.dp),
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
                                color = if (item.isExcluded) ThemeTokens.CrimsonText else ThemeTokens.TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        if (item.isExcluded) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ThemeTokens.CrimsonAccent.copy(alpha = 0.18f))
                                    .tactilePress { onIncludeFolder(item) }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                                    .testTag("restore_folder_button_${item.name}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Restore,
                                    contentDescription = "Restore folder",
                                    tint = ThemeTokens.CrimsonAccent,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Restore",
                                    color = ThemeTokens.CrimsonText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        } else {
                            Switch(
                                checked = false,
                                onCheckedChange = { shouldExclude ->
                                    if (shouldExclude) onExcludeFolder(item)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ThemeTokens.TextPrimary,
                                    checkedTrackColor = ThemeTokens.CrimsonAccent,
                                    uncheckedThumbColor = ThemeTokens.TextPrimary,
                                    uncheckedTrackColor = ThemeTokens.ElevatedSurface,
                                    uncheckedBorderColor = ThemeTokens.HairlineDivider,
                                ),
                                modifier = Modifier.testTag("exclude_folder_switch_${item.name}"),
                            )
                        }
                    }
                    if (index < filteredItems.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 16.dp),
                            thickness = ThemeTokens.DividerThickness,
                            color = ThemeTokens.HairlineDivider,
                        )
                    }
                }
            }
        }
    }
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
