package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.AppUpdater
import com.example.data.ReleaseInfo
import com.example.data.UpdateCheckResult
import com.example.ui.components.LiquidGlassNavBar
import com.example.ui.components.MorphingPlayerSheet
import com.example.ui.components.PlayerSheetBackController
import com.example.ui.components.rememberPlayerSheetBackController
import com.example.ui.screens.EqualizerScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.state.AppTab
import com.example.ui.state.PlayerCallbacks
import com.example.ui.state.PlayerUiState
import com.example.ui.state.PlayerViewModel
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.ThemeTokens
import com.styropyr0.prismal.sources.prismalGlassLayer
import com.styropyr0.prismal.sources.rememberPrismalGlassLayer
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

private var hasCheckedUpdateOnLaunch = false

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        configurePeakRefreshRate()

        setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                SonoraAppRoot()
            }
        }
    }

    private fun configurePeakRefreshRate() {
        val currentDisplay = display ?: return
        val peakMode = currentDisplay.supportedModes.maxByOrNull { it.refreshRate } ?: return
        window.attributes = window.attributes.apply {
            preferredDisplayModeId = peakMode.modeId
        }
    }
}

@Composable
private fun SonoraAppRoot(
    viewModel: PlayerViewModel = viewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var requestedPermissionOnce by remember { mutableStateOf(false) }

    var launchUpdateRelease by remember { mutableStateOf<ReleaseInfo?>(null) }
    var isDownloadingUpdate by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var downloadError by remember { mutableStateOf<String?>(null) }
    var downloadedApkFile by remember { mutableStateOf<File?>(null) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    val playerBackController = rememberPlayerSheetBackController()

    val showBackgroundPrompt = state.hasAudioPermission &&
        state.hasLoadedSettings &&
        !state.hasPromptedBackgroundUsage &&
        !state.isIgnoringBatteryOptimizations

    fun dismissLaunchUpdateDialog() {
        downloadJob?.cancel()
        downloadJob = null
        isDownloadingUpdate = false
        downloadProgress = 0f
        downloadError = null
        launchUpdateRelease = null
    }

    val hasActivePlayerOverlay = state.currentTrack != null && playerBackController.hasActiveOverlay
    val canNavigateBackInHistory = state.hasAudioPermission && state.navigationHistory.size > 1

    BackHandler(
        enabled = launchUpdateRelease != null ||
            showBackgroundPrompt ||
            hasActivePlayerOverlay ||
            canNavigateBackInHistory,
    ) {
        when {
            launchUpdateRelease != null -> {
                if (!isDownloadingUpdate) {
                    dismissLaunchUpdateDialog()
                }
            }
            showBackgroundPrompt -> {
                viewModel.markBackgroundUsagePrompted()
            }
            hasActivePlayerOverlay && playerBackController.onBackPressed() -> Unit
            canNavigateBackInHistory -> {
                viewModel.onNavigateBack()
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCheckedUpdateOnLaunch) {
            hasCheckedUpdateOnLaunch = true
            when (val result = AppUpdater.checkLatestRelease()) {
                is UpdateCheckResult.UpdateAvailable -> {
                    launchUpdateRelease = result.release
                }
                else -> Unit
            }
        }
    }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        val apk = downloadedApkFile
        if (apk != null && AppUpdater.canRequestPackageInstalls(context)) {
            AppUpdater.installApk(context, apk).onSuccess {
                launchUpdateRelease = null
            }.onFailure { err ->
                downloadError = err.message ?: "Unable to launch installer."
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.READ_MEDIA_AUDIO] == true ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
        viewModel.onAudioPermissionResult(granted)
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onAppResumed()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (!state.hasAudioPermission) {
        AudioPermissionGate(
            onRequestPermission = {
                val activity = context as? Activity
                val canShowRationale = activity != null && ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.READ_MEDIA_AUDIO,
                )
                if (requestedPermissionOnce && !canShowRationale) {
                    val intent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null),
                    ).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                } else {
                    requestedPermissionOnce = true
                    permissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.READ_MEDIA_AUDIO,
                            Manifest.permission.POST_NOTIFICATIONS,
                        )
                    )
                }
            },
        )
    } else {
        SonoraMainShell(
            state = state,
            callbacks = viewModel,
            positionProvider = viewModel::currentPlaybackPositionMs,
            playerBackController = playerBackController,
        )
    }

    launchUpdateRelease?.let { release ->
        LaunchUpdateAvailableDialog(
            release = release,
            isDownloading = isDownloadingUpdate,
            downloadProgress = downloadProgress,
            errorText = downloadError,
            onDownloadAndInstall = {
                if (isDownloadingUpdate) return@LaunchUpdateAvailableDialog
                downloadError = null
                isDownloadingUpdate = true
                downloadProgress = 0.01f
                downloadJob = scope.launch {
                    AppUpdater.downloadAndInstallApk(
                        context = context,
                        apkUrl = release.downloadUrl,
                        expectedSizeBytes = release.apkSizeBytes,
                        onProgress = { progress -> downloadProgress = progress },
                    ).onSuccess { apkFile ->
                        isDownloadingUpdate = false
                        downloadedApkFile = apkFile
                        if (AppUpdater.canRequestPackageInstalls(context)) {
                            AppUpdater.installApk(context, apkFile).onSuccess {
                                launchUpdateRelease = null
                            }.onFailure { err ->
                                downloadError = err.message ?: "Unable to launch installer."
                            }
                        } else {
                            unknownSourcesLauncher.launch(AppUpdater.createUnknownSourcesIntent(context))
                        }
                    }.onFailure { err ->
                        isDownloadingUpdate = false
                        downloadError = err.message ?: "Failed to download update."
                    }
                }
            },
            onDismiss = {
                dismissLaunchUpdateDialog()
            },
        )
    }
}

@Composable
internal fun LaunchUpdateAvailableDialog(
    release: ReleaseInfo,
    isDownloading: Boolean,
    downloadProgress: Float,
    errorText: String?,
    onDownloadAndInstall: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sizeLabel = remember(release.apkSizeBytes) {
        AppUpdater.formatApkSize(release.apkSizeBytes)
    }
    AlertDialog(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        containerColor = ThemeTokens.ElevatedSurface,
        titleContentColor = ThemeTokens.TextPrimary,
        textContentColor = ThemeTokens.TextSecondary,
        shape = RoundedCornerShape(20.dp),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Update Available",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                )
                val subtitle = if (sizeLabel.isNotBlank()) {
                    "${release.tagName} • $sizeLabel"
                } else {
                    release.tagName
                }
                Text(
                    text = subtitle,
                    color = ThemeTokens.CrimsonText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        text = release.releaseNotes.ifBlank {
                            "A newer version of Sonora is ready to download and install."
                        },
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                    )
                }

                if (isDownloading) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(
                            progress = { downloadProgress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("launch_update_progress"),
                            color = ThemeTokens.CrimsonAccent,
                            trackColor = ThemeTokens.ElevatedSurfaceSecondary,
                        )
                        Text(
                            text = "Downloading update… ${(downloadProgress.coerceIn(0f, 1f) * 100).toInt()}%",
                            color = ThemeTokens.TextSecondary,
                            fontSize = 12.sp,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                    }
                }

                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText,
                        color = ThemeTokens.CrimsonText,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDownloadAndInstall,
                enabled = !isDownloading,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ThemeTokens.CrimsonFill,
                    contentColor = ThemeTokens.TextPrimary,
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("launch_update_download_button"),
            ) {
                Text(
                    text = if (isDownloading) "Downloading…" else "Download & Install",
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("launch_update_later_button"),
            ) {
                Text(
                    text = "Later",
                    color = ThemeTokens.TextSecondary,
                    fontWeight = FontWeight.Medium,
                )
            }
        },
        modifier = Modifier.testTag("launch_update_dialog"),
    )
}

@Composable
private fun AudioPermissionGate(
    onRequestPermission: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ThemeTokens.OledBlack)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 32.dp)
                .testTag("audio_permission_prompt"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.LibraryMusic,
                contentDescription = null,
                tint = ThemeTokens.CrimsonAccent,
                modifier = Modifier.size(56.dp),
            )
            Text(
                text = stringResource(R.string.permission_audio_title),
                color = ThemeTokens.TextPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.permission_audio_rationale),
                color = ThemeTokens.TextSecondary,
                fontSize = 15.sp,
                textAlign = TextAlign.Center,
            )
            Button(
                onClick = onRequestPermission,
                shape = RoundedCornerShape(ThemeTokens.ControlCornerRadius),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ThemeTokens.CrimsonFill,
                    contentColor = ThemeTokens.TextPrimary,
                ),
                modifier = Modifier.testTag("grant_audio_permission_button"),
            ) {
                Text(
                    text = stringResource(R.string.permission_grant_action),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun SonoraMainShell(
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    positionProvider: () -> Long,
    playerBackController: PlayerSheetBackController,
) {
    val density = LocalDensity.current
    val glassLayer = rememberPrismalGlassLayer()
    val expandProgressState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(state.currentTrack == null) {
        if (state.currentTrack == null) {
            expandProgressState.floatValue = 0f
        }
    }

    val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val navBarSlideHeightPx = with(density) {
        (ThemeTokens.NavBarHeight + ThemeTokens.BottomDockGap + navBottomPadding + 16.dp).toPx()
    }
    val miniPlayerSpace = if (state.currentTrack != null) {
        ThemeTokens.MiniPlayerHeight + ThemeTokens.BottomDockGap + 8.dp
    } else {
        0.dp
    }
    val bottomDockClearance =
        navBottomPadding + ThemeTokens.NavBarHeight + ThemeTokens.BottomDockGap + miniPlayerSpace + 8.dp

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ThemeTokens.OledBlack),
    ) {
        // Directional AnimatedContent wrapped with prismalGlassLayer for live AGSL refraction
        AnimatedContent(
            targetState = state.selectedTab,
            modifier = Modifier
                .fillMaxSize()
                .prismalGlassLayer(glassLayer),
            transitionSpec = {
                val forward = targetState.index >= initialState.index
                if (forward) {
                    (slideInHorizontally(animationSpec = ThemeTokens.fluidIntOffsetSpring()) { it / 3 } + fadeIn())
                        .togetherWith(slideOutHorizontally(animationSpec = ThemeTokens.fluidIntOffsetSpring()) { -it / 4 } + fadeOut())
                } else {
                    (slideInHorizontally(animationSpec = ThemeTokens.fluidIntOffsetSpring()) { -it / 3 } + fadeIn())
                        .togetherWith(slideOutHorizontally(animationSpec = ThemeTokens.fluidIntOffsetSpring()) { it / 4 } + fadeOut())
                }
            },
            label = "tab_navigation_content",
        ) { tab ->
            when (tab) {
                AppTab.HOME -> HomeScreen(
                    state = state,
                    callbacks = callbacks,
                    bottomDockClearance = bottomDockClearance,
                )
                AppTab.LIBRARY -> LibraryScreen(
                    state = state,
                    callbacks = callbacks,
                    bottomDockClearance = bottomDockClearance,
                )
                AppTab.EQUALIZER -> EqualizerScreen(
                    state = state,
                    callbacks = callbacks,
                    bottomDockClearance = bottomDockClearance,
                )
                AppTab.SETTINGS -> SettingsScreen(
                    state = state,
                    callbacks = callbacks,
                    bottomDockClearance = bottomDockClearance,
                )
            }
        }

        // Liquid Glass Floating Pill Navbar — slides downward cleanly as the player expands
        LiquidGlassNavBar(
            selectedTab = state.selectedTab,
            glassLayer = glassLayer,
            onSelectTab = callbacks::onSelectTab,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = ThemeTokens.BottomDockGap)
                .graphicsLayer {
                    val p = expandProgressState.floatValue
                    alpha = (1f - p * 2.2f).coerceIn(0f, 1f)
                    translationY = p * navBarSlideHeightPx
                },
        )

        // True Shared-Coordinate Morphing Mini-Player <-> Full-Screen Now Playing Sheet
        if (state.currentTrack != null) {
            MorphingPlayerSheet(
                state = state,
                callbacks = callbacks,
                positionProvider = positionProvider,
                backdrop = glassLayer,
                onExpandProgressChanged = { p -> expandProgressState.floatValue = p },
                backController = playerBackController,
            )
        }

        // First-use prompt to allow unrestricted background usage for uninterrupted lossless playback
        if (state.hasAudioPermission &&
            state.hasLoadedSettings &&
            !state.hasPromptedBackgroundUsage &&
            !state.isIgnoringBatteryOptimizations
        ) {
            AlertDialog(
                onDismissRequest = { callbacks.markBackgroundUsagePrompted() },
                containerColor = ThemeTokens.ElevatedSurface,
                titleContentColor = ThemeTokens.TextPrimary,
                textContentColor = ThemeTokens.TextSecondary,
                shape = RoundedCornerShape(20.dp),
                title = {
                    Text(
                        text = "Allow Background Playback",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                    )
                },
                text = {
                    Text(
                        text = "Allow unrestricted background usage so Android won't pause lossless playback or kill lock-screen controls while your screen is off.",
                        fontSize = 14.sp,
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            callbacks.markBackgroundUsagePrompted()
                            callbacks.onRequestIgnoreBatteryOptimizations()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ThemeTokens.CrimsonFill,
                            contentColor = ThemeTokens.TextPrimary,
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("background_usage_allow_button"),
                    ) {
                        Text(
                            text = "Allow",
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { callbacks.markBackgroundUsagePrompted() },
                        modifier = Modifier.testTag("background_usage_later_button"),
                    ) {
                        Text(
                            text = "Not Now",
                            color = ThemeTokens.TextSecondary,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                },
                modifier = Modifier.testTag("background_usage_prompt_dialog"),
            )
        }
    }
}
