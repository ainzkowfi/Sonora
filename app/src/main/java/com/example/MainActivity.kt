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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
import com.example.ui.components.LiquidGlassNavBar
import com.example.ui.components.MorphingPlayerSheet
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
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var requestedPermissionOnce by remember { mutableStateOf(false) }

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
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_MEDIA_AUDIO,
                ) == PackageManager.PERMISSION_GRANTED
                viewModel.onAudioPermissionResult(granted)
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
        )
    }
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
                    containerColor = ThemeTokens.CrimsonAccent,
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
                            containerColor = ThemeTokens.CrimsonAccent,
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
