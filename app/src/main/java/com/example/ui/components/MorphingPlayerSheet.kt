package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp as lerpFloat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.AudioTrack
import com.example.data.LyricsContent
import com.example.playback.AudioSpec
import com.example.playback.SleepTimerOption
import com.example.ui.state.AppTab
import com.example.ui.state.LibrarySubTab
import com.example.ui.state.PlayerCallbacks
import com.example.ui.state.PlayerUiState
import com.example.ui.state.RepeatModeState
import com.example.ui.state.TrackTransitionState
import com.example.ui.theme.ThemeTokens
import com.styropyr0.prismal.PrismalBackdrop
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

enum class PlayerSheetState {
    Collapsed,
    Expanded,
}

private const val SILKY_MORPH_DAMPING = 0.90f
private const val SILKY_MORPH_STIFFNESS = 75f
private const val MAX_CLAMPED_FLICK_VELOCITY = 500f

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MorphingPlayerSheet(
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    positionProvider: () -> Long,
    @Suppress("UNUSED_PARAMETER") backdrop: PrismalBackdrop? = null,
    onExpandProgressChanged: (Float) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val activeTrack = state.currentTrack ?: return
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val latestOnProgress by rememberUpdatedState(onExpandProgressChanged)

    var showQueueSheet by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showAudioSpecPopover by remember { mutableStateOf(false) }
    var showEditMetadataSheet by remember { mutableStateOf(false) }
    var showLyricOffsetBar by remember { mutableStateOf(false) }

    var coverHeartBurstTrigger by remember { mutableIntStateOf(0) }
    var titleHeartBurstTrigger by remember { mutableIntStateOf(0) }

    val decaySpec = rememberSplineBasedDecay<Float>()
    val silkyMorphSpring: SpringSpec<Float> = remember {
        spring(
            dampingRatio = SILKY_MORPH_DAMPING,
            stiffness = SILKY_MORPH_STIFFNESS,
        )
    }
    val anchoredState = remember(density) {
        AnchoredDraggableState(
            initialValue = PlayerSheetState.Collapsed,
            positionalThreshold = { totalDistance: Float -> totalDistance * 0.35f },
            velocityThreshold = { with(density) { 100.dp.toPx() }.coerceAtMost(350f) },
            snapAnimationSpec = silkyMorphSpring,
            decayAnimationSpec = decaySpec,
        )
    }

    val statusTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val collapsedBottomOffset =
        navBottomPadding + ThemeTokens.NavBarHeight + ThemeTokens.BottomDockGap + 8.dp

    LaunchedEffect(state.isLyricsExpanded, activeTrack.id) {
        if (!state.isLyricsExpanded) {
            showLyricOffsetBar = false
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val totalHeight = maxHeight
        val totalWidth = maxWidth
        val dragRangePx = with(density) {
            (totalHeight - collapsedBottomOffset - ThemeTokens.MiniPlayerHeight)
                .toPx()
                .coerceAtLeast(1f)
        }

        LaunchedEffect(dragRangePx) {
            anchoredState.updateAnchors(
                DraggableAnchors {
                    PlayerSheetState.Collapsed at dragRangePx
                    PlayerSheetState.Expanded at 0f
                }
            )
        }

        val rawOffset = anchoredState.offset
        val progress = if (rawOffset.isNaN() || dragRangePx <= 1f) {
            if (anchoredState.currentValue == PlayerSheetState.Expanded) 1f else 0f
        } else {
            (1f - (rawOffset / dragRangePx)).coerceIn(0f, 1f)
        }

        LaunchedEffect(anchoredState, dragRangePx) {
            snapshotFlow {
                val off = anchoredState.offset
                if (off.isNaN() || dragRangePx <= 1f) {
                    if (anchoredState.currentValue == PlayerSheetState.Expanded) 1f else 0f
                } else {
                    (1f - (off / dragRangePx)).coerceIn(0f, 1f)
                }
            }.collect { p ->
                latestOnProgress(p)
            }
        }

        BackHandler(enabled = progress > 0.05f || anchoredState.targetValue == PlayerSheetState.Expanded) {
            if (state.isLyricsExpanded) {
                callbacks.onCloseLyrics()
            } else {
                scope.launch {
                    anchoredState.animateTo(PlayerSheetState.Collapsed)
                }
            }
        }

        val lyricsFraction by animateFloatAsState(
            targetValue = if (state.isLyricsExpanded) 1f else 0f,
            animationSpec = ThemeTokens.morphSheetSpring(),
            label = "lyrics_mode_fraction",
        )

        // Mini-player horizontal swipe-to-skip (active ONLY when strictly collapsed)
        var miniSwipeTranslationPx by remember { mutableFloatStateOf(0f) }
        var swipeHapticFired by remember { mutableStateOf(false) }
        val swipeThresholdPx = with(density) { ThemeTokens.MiniPlayerSwipeThreshold.toPx() }
        val animatedMiniSwipe by animateFloatAsState(
            targetValue = miniSwipeTranslationPx,
            animationSpec = ThemeTokens.fluidSpring(),
            label = "mini_swipe_x",
        )
        val isStrictlyCollapsed = progress <= 0.01f

        // --- Full-Width Rectangle Geometry (0.dp margins, 0.dp corners) ---
        val containerHeight = lerp(ThemeTokens.MiniPlayerHeight, totalHeight, progress)
        val bottomOffset = lerp(collapsedBottomOffset, 0.dp, progress)

        // --- Opacity Curves ---
        val miniControlsAlpha = (1f - progress / 0.25f).coerceIn(0f, 1f)
        val miniBarSurfaceAlpha = (1f - progress * 2.2f).coerceIn(0f, 1f)
        val ambientAlpha = (progress * 1.8f).coerceIn(0f, 1f)
        val fullControlsAlpha = ((progress - 0.65f) / 0.35f).coerceIn(0f, 1f)
        val fullControlsScale = 0.95f + 0.05f * fullControlsAlpha

        // --- Shared Coordinate Target Positions (2 / 4 / 8 / 16 / 32 dp Grid) ---
        val topHandleBottomY = statusTopPadding + 8.dp + 4.dp
        val heroTopY = topHandleBottomY + 32.dp
        val bottomNavSafePad = navBottomPadding + 16.dp
        val lowerStackHeight = 276.dp // 16dp + 20dp lyric + 16dp + 40dp scrubber + 32dp + 72dp transport + 32dp + 48dp utilities
        val expandedTitleRowHeight = 52.dp
        val expandedTitleY = (totalHeight - bottomNavSafePad - lowerStackHeight - expandedTitleRowHeight)
            .coerceAtLeast(heroTopY + 160.dp + 32.dp)

        val availableHeroVertical = (expandedTitleY - heroTopY - 32.dp).coerceAtLeast(160.dp)
        val heroTargetSize = minOf(totalWidth - 48.dp, availableHeroVertical)
        val heroTargetX = (totalWidth - heroTargetSize) / 2f
        val heroTargetY = heroTopY + ((availableHeroVertical - heroTargetSize) / 2f).coerceAtLeast(0.dp)

        val lyricsCoverSize = ThemeTokens.DockedLyricsCoverSize // 44.dp
        val lyricsCoverX = 24.dp
        val lyricsCoverY = topHandleBottomY + 8.dp

        val expandedCoverSize = lerp(heroTargetSize, lyricsCoverSize, lyricsFraction)
        val expandedCoverX = lerp(heroTargetX, lyricsCoverX, lyricsFraction)
        val expandedCoverY = lerp(heroTargetY, lyricsCoverY, lyricsFraction)
        val expandedCoverRadius = lerp(14.dp, 8.dp, lyricsFraction)

        // Cover Art Interpolated Coordinates (0f Mini 48.dp -> 1f Hero/Lyrics)
        val miniCoverSize = 48.dp
        val miniCoverX = 16.dp
        val miniCoverY = (ThemeTokens.MiniPlayerHeight - miniCoverSize) / 2f
        val coverSize = lerp(miniCoverSize, expandedCoverSize, progress)
        val coverX = lerp(miniCoverX, expandedCoverX, progress)
        val coverY = lerp(miniCoverY, expandedCoverY, progress)
        val coverCornerRadius = lerp(8.dp, expandedCoverRadius, progress)

        // Animated Sliding & Spinning Vinyl Record (33 1/3 RPM = 200°/s, ~20% right crescent peek)
        val isVinylDeployed = state.isPlaying && progress > 0.6f && !state.isLyricsExpanded
        val vinylSlideSpring = remember {
            spring<Dp>(dampingRatio = 0.85f, stiffness = 140f)
        }
        val rawCoverSlideDp by animateDpAsState(
            targetValue = if (isVinylDeployed) (-20).dp else 0.dp,
            animationSpec = vinylSlideSpring,
            label = "cover_vinyl_slide_x",
        )
        val rawVinylSlideDp by animateDpAsState(
            targetValue = if (isVinylDeployed) 26.dp else 0.dp,
            animationSpec = vinylSlideSpring,
            label = "vinyl_disc_slide_x",
        )
        val vinylActiveScale = (((progress - 0.45f) / 0.55f).coerceIn(0f, 1f)) * (1f - lyricsFraction)
        val coverVinylOffsetX = rawCoverSlideDp * vinylActiveScale
        val vinylDiscOffsetX = rawVinylSlideDp * vinylActiveScale

        var vinylRotationDeg by remember { mutableFloatStateOf(0f) }
        var vinylAngularVelDegPerSec by remember { mutableFloatStateOf(0f) }
        val targetAngularVel = if (isVinylDeployed) 200f else 0f

        LaunchedEffect(targetAngularVel) {
            var lastNanos = 0L
            while (targetAngularVel > 0f || vinylAngularVelDegPerSec > 0.25f) {
                withFrameNanos { frameNanos ->
                    if (lastNanos != 0L) {
                        val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                        val responseRate = if (targetAngularVel > vinylAngularVelDegPerSec) 6.5f else 3.2f
                        vinylAngularVelDegPerSec += (targetAngularVel - vinylAngularVelDegPerSec) *
                            (responseRate * dt).coerceIn(0f, 1f)
                        if (targetAngularVel == 0f && vinylAngularVelDegPerSec < 0.25f) {
                            vinylAngularVelDegPerSec = 0f
                        }
                        vinylRotationDeg = (vinylRotationDeg + vinylAngularVelDegPerSec * dt) % 360f
                    }
                    lastNanos = frameNanos
                }
            }
            vinylAngularVelDegPerSec = 0f
        }

        // Title & Artist/Album Interpolated Coordinates
        val miniTitleX = miniCoverX + miniCoverSize + 12.dp // 76.dp
        val miniTitleY = (ThemeTokens.MiniPlayerHeight - 42.dp) / 2f
        val miniTitleWidth = (totalWidth - miniTitleX - 110.dp).coerceAtLeast(96.dp)

        val heroTitleX = 24.dp
        val heroTitleWidth = (totalWidth - 48.dp - 40.dp - 16.dp).coerceAtLeast(140.dp)
        val lyricsTitleX = lyricsCoverX + lyricsCoverSize + 12.dp
        val lyricsTitleY = topHandleBottomY + 8.dp
        val lyricsTitleWidth = (totalWidth - lyricsTitleX - 24.dp - 64.dp).coerceAtLeast(120.dp)

        val titleX = lerp(miniTitleX, lerp(heroTitleX, lyricsTitleX, lyricsFraction), progress)
        val titleY = lerp(miniTitleY, lerp(expandedTitleY, lyricsTitleY, lyricsFraction), progress)
        val titleWidth = lerp(miniTitleWidth, lerp(heroTitleWidth, lyricsTitleWidth, lyricsFraction), progress)
        val titleBoxHeight = lerp(42.dp, lerp(expandedTitleRowHeight, 44.dp, lyricsFraction), progress)

        val titleFontSp = lerpFloat(14.5f, lerpFloat(22f, 16f, lyricsFraction), progress)
        val subtitleFontSp = lerpFloat(12f, lerpFloat(16f, 13f, lyricsFraction), progress)

        val isFavorite = activeTrack.id in state.favoriteTrackIds
        val swipeDeltaDp = with(density) { (animatedMiniSwipe * (1f - progress)).toDp() }

        val verticalDragState = rememberDraggableState { delta ->
            anchoredState.dispatchRawDelta(delta)
        }

        // ONE Unified Morphing Rectangle Container (0.dp margins, 0.dp radius)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset { IntOffset(0, -with(density) { bottomOffset.roundToPx() }) }
                .fillMaxWidth()
                .height(containerHeight)
                .clip(RectangleShape)
                .draggable(
                    orientation = Orientation.Vertical,
                    state = verticalDragState,
                    onDragStopped = { velocity ->
                        val clampedVelocity = velocity.coerceIn(
                            -MAX_CLAMPED_FLICK_VELOCITY,
                            MAX_CLAMPED_FLICK_VELOCITY,
                        )
                        scope.launch {
                            anchoredState.settle(clampedVelocity)
                        }
                    },
                )
                .then(
                    if (progress < 0.1f) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            scope.launch {
                                anchoredState.animateTo(PlayerSheetState.Expanded)
                            }
                        }
                    } else {
                        Modifier
                    }
                )
                .pointerInput(activeTrack.id, isStrictlyCollapsed) {
                    if (!isStrictlyCollapsed) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { swipeHapticFired = false },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val next = (miniSwipeTranslationPx + dragAmount)
                                .coerceIn(-swipeThresholdPx * 1.4f, swipeThresholdPx * 1.4f)
                            miniSwipeTranslationPx = next
                            if (!swipeHapticFired && abs(next) >= swipeThresholdPx) {
                                swipeHapticFired = true
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        },
                        onDragEnd = {
                            when {
                                miniSwipeTranslationPx <= -swipeThresholdPx -> callbacks.onSkipNext()
                                miniSwipeTranslationPx >= swipeThresholdPx -> callbacks.onSkipPrevious()
                            }
                            miniSwipeTranslationPx = 0f
                            swipeHapticFired = false
                        },
                        onDragCancel = {
                            miniSwipeTranslationPx = 0f
                            swipeHapticFired = false
                        },
                    )
                }
                .testTag(if (progress > 0.5f) "full_player_screen" else "mini_player_bar"),
        ) {
            // Layer 0: Solid OLED base fading in rapidly as sheet lifts
            if (ambientAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = ambientAlpha }
                        .background(ThemeTokens.OledBlack),
                )
            }

            // Layer 1: Live 4-color cover-extracted orbital background
            if (ambientAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = ambientAlpha },
                ) {
                    MovingAmbientBackground(
                        track = activeTrack,
                        isPlaying = state.isPlaying,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            // Layer 2: Edge-to-Edge Rectangle Mini-Player Surface
            if (miniBarSurfaceAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = miniBarSurfaceAlpha }
                        .background(Color(0xEE141416)),
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(6.dp)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = 0.36f),
                                        Color.Transparent,
                                    )
                                )
                            ),
                    )
                    HorizontalDivider(
                        modifier = Modifier.align(Alignment.TopCenter),
                        thickness = 0.5.dp,
                        color = Color.White.copy(alpha = 0.14f),
                    )
                    HorizontalDivider(
                        modifier = Modifier.align(Alignment.BottomCenter),
                        thickness = 0.5.dp,
                        color = Color.White.copy(alpha = 0.08f),
                    )
                }
            }

            // Layer 3: Full-Screen Chrome & Controls
            if (fullControlsAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = fullControlsAlpha
                        },
                ) {
                    // Subtle Top Drag-Handle Pill (32dp x 4dp, 8dp below statusBarsPadding)
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = statusTopPadding + 8.dp)
                            .width(32.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.36f))
                            .testTag("player_drag_handle"),
                    )

                    // Lyrics Mode -> Offset Chip in Top-Right
                    if (state.isLyricsExpanded && state.lyrics?.isSynced == true) {
                        val offsetSec = state.activeLyricOffsetMs / 1000f
                        val offsetButtonText = when {
                            state.activeLyricOffsetMs > 0L -> String.format(Locale.US, "+%.1fs", offsetSec)
                            state.activeLyricOffsetMs < 0L -> String.format(Locale.US, "%.1fs", offsetSec)
                            else -> "0.0s"
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = topHandleBottomY + 16.dp, end = 24.dp),
                        ) {
                            Text(
                                text = offsetButtonText,
                                color = if (showLyricOffsetBar || state.activeLyricOffsetMs != 0L) {
                                    ThemeTokens.CrimsonAccent
                                } else {
                                    ThemeTokens.TextSecondary
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (showLyricOffsetBar) Color.White.copy(alpha = 0.16f)
                                        else Color.White.copy(alpha = 0.08f)
                                    )
                                    .border(
                                        width = 0.5.dp,
                                        color = Color.White.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(14.dp),
                                    )
                                    .tactilePress { showLyricOffsetBar = !showLyricOffsetBar }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .testTag("lyric_offset_toggle_button"),
                            )
                        }
                    }

                    // Synced Lyrics Viewport with Smooth Fade + Scale Entry
                    AnimatedVisibility(
                        visible = state.isLyricsExpanded,
                        enter = fadeIn(animationSpec = tween(durationMillis = 380)) +
                            scaleIn(initialScale = 0.96f, animationSpec = tween(durationMillis = 380)),
                        exit = fadeOut(animationSpec = tween(durationMillis = 240)),
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                top = topHandleBottomY + 68.dp,
                                bottom = bottomNavSafePad + 240.dp,
                                start = 24.dp,
                                end = 24.dp,
                            ),
                    ) {
                        LyricsView(
                            currentTrackId = activeTrack.id,
                            lyrics = state.lyrics,
                            isLoading = state.isLoadingLyrics,
                            isPlaying = state.isPlaying,
                            positionProvider = positionProvider,
                            onSeekToLine = { ts -> callbacks.onSeekTo(ts) },
                            lyricOffsetMs = state.activeLyricOffsetMs,
                            showOffsetControls = showLyricOffsetBar && state.lyrics?.isSynced == true,
                            onAdjustOffset = { deltaMs -> callbacks.adjustLyricOffset(activeTrack.id, deltaMs) },
                            onResetOffset = { callbacks.resetLyricOffset(activeTrack.id) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    // Bottom Controls Column: Title/Heart Row + 16dp + Scrubber + 32dp + Transport + 32dp + Utilities + 16dp bottom
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(start = 24.dp, end = 24.dp, bottom = 16.dp)
                            .graphicsLayer {
                                scaleX = fullControlsScale
                                scaleY = fullControlsScale
                            },
                    ) {
                        if (!state.isLyricsExpanded) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(expandedTitleRowHeight),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                Spacer(modifier = Modifier.weight(1f))
                                AnimatedFavoriteHeartButton(
                                    isFavorite = isFavorite,
                                    burstTrigger = titleHeartBurstTrigger,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        if (!isFavorite) {
                                            titleHeartBurstTrigger++
                                        }
                                        callbacks.onToggleFavorite(activeTrack.id)
                                    },
                                    modifier = Modifier.testTag("full_player_favorite_button"),
                                )
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                            InlineActiveLyricPreview(
                                trackId = activeTrack.id,
                                lyrics = state.lyrics,
                                isLoading = state.isLoadingLyrics,
                                isPlaying = state.isPlaying,
                                positionProvider = positionProvider,
                                lyricOffsetMs = state.activeLyricOffsetMs,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    callbacks.onToggleLyrics()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(20.dp),
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                        }

                        // 120Hz / 144Hz Frame-Synced Thicker Scrubber (6.dp -> 10.dp) with 8.dp timestamp gap
                        FrameSyncedScrubber(
                            trackId = activeTrack.id,
                            durationMs = state.durationMs,
                            isPlaying = state.isPlaying,
                            positionProvider = positionProvider,
                            onSeekTo = callbacks::onSeekTo,
                        )

                        Spacer(modifier = Modifier.height(32.dp))

                        // 5-Button Transport Row: [Shuffle] — [Previous] — [Morphing Play/Pause] — [Next] — [Repeat]
                        val repeatActive = state.repeatMode != RepeatModeState.OFF
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .tactilePress {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        callbacks.onToggleShuffle()
                                    }
                                    .testTag("full_shuffle_button"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shuffle,
                                    contentDescription = "Shuffle",
                                    tint = if (state.shuffleEnabled) ThemeTokens.CrimsonAccent else ThemeTokens.TextPrimary.copy(alpha = 0.8f),
                                    modifier = Modifier.size(23.dp),
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .tactilePress { callbacks.onSkipPrevious() }
                                    .testTag("full_prev_button"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SkipPrevious,
                                    contentDescription = "Previous",
                                    tint = ThemeTokens.TextPrimary,
                                    modifier = Modifier.size(38.dp),
                                )
                            }

                            val playPauseInteraction = remember { MutableInteractionSource() }
                            val isPlayPausePressed by playPauseInteraction.collectIsPressedAsState()
                            val playPauseScale by animateFloatAsState(
                                targetValue = if (isPlayPausePressed) 0.92f else 1.0f,
                                animationSpec = spring(dampingRatio = 0.65f, stiffness = 520f),
                                label = "play_pause_press_scale",
                            )
                            val playPauseGlowAlpha by animateFloatAsState(
                                targetValue = if (isPlayPausePressed) 0.42f else 0f,
                                animationSpec = tween(durationMillis = if (isPlayPausePressed) 90 else 260),
                                label = "play_pause_glow_alpha",
                            )
                            val playPauseGlowRadiusScale by animateFloatAsState(
                                targetValue = if (isPlayPausePressed) 1.24f else 1.0f,
                                animationSpec = spring(dampingRatio = 0.72f, stiffness = 340f),
                                label = "play_pause_glow_radius",
                            )

                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .drawBehind {
                                        if (playPauseGlowAlpha > 0.01f) {
                                            val ringRadius = (size.minDimension / 2f) * playPauseGlowRadiusScale
                                            drawCircle(
                                                brush = Brush.radialGradient(
                                                    colors = listOf(
                                                        Color.White.copy(alpha = playPauseGlowAlpha),
                                                        Color.White.copy(alpha = playPauseGlowAlpha * 0.35f),
                                                        Color.Transparent,
                                                    ),
                                                    center = center,
                                                    radius = ringRadius,
                                                ),
                                                radius = ringRadius,
                                                center = center,
                                            )
                                        }
                                    }
                                    .graphicsLayer {
                                        scaleX = playPauseScale
                                        scaleY = playPauseScale
                                    }
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.16f))
                                    .clickable(
                                        interactionSource = playPauseInteraction,
                                        indication = null,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            callbacks.onTogglePlayPause()
                                        },
                                    )
                                    .testTag("full_play_pause_button"),
                                contentAlignment = Alignment.Center,
                            ) {
                                MorphingPlayPauseIcon(
                                    isPlaying = state.isPlaying,
                                    color = ThemeTokens.TextPrimary,
                                    contentDescription = if (state.isPlaying) "Pause" else "Play",
                                    modifier = Modifier.size(36.dp),
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .tactilePress { callbacks.onSkipNext() }
                                    .testTag("full_next_button"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SkipNext,
                                    contentDescription = "Next",
                                    tint = ThemeTokens.TextPrimary,
                                    modifier = Modifier.size(38.dp),
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .tactilePress {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        callbacks.onCycleRepeatMode()
                                    }
                                    .testTag("full_repeat_button"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (state.repeatMode == RepeatModeState.ONE) {
                                        Icons.Rounded.RepeatOne
                                    } else {
                                        Icons.Rounded.Repeat
                                    },
                                    contentDescription = "Repeat mode",
                                    tint = if (repeatActive) ThemeTokens.CrimsonAccent else ThemeTokens.TextPrimary.copy(alpha = 0.8f),
                                    modifier = Modifier.size(23.dp),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(32.dp))

                        // 3 Equal 48dp Icon-Only Utility Touch Targets: [Lyrics] | [Sleep Timer] | [Queue]
                        val sleepActive = state.sleepTimerOption != SleepTimerOption.OFF
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (state.isLyricsExpanded) Color.White.copy(alpha = 0.16f)
                                            else Color.Transparent
                                        )
                                        .tactilePress { callbacks.onToggleLyrics() }
                                        .testTag("lyrics_toggle_button"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lyrics,
                                        contentDescription = "Toggle lyrics",
                                        tint = if (state.isLyricsExpanded) ThemeTokens.CrimsonAccent else ThemeTokens.TextPrimary.copy(alpha = 0.85f),
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (sleepActive) Color.White.copy(alpha = 0.16f)
                                            else Color.Transparent
                                        )
                                        .tactilePress { showSleepTimerSheet = true }
                                        .testTag("sleep_timer_button"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Bedtime,
                                        contentDescription = "Sleep timer",
                                        tint = if (sleepActive) ThemeTokens.CrimsonAccent else ThemeTokens.TextPrimary.copy(alpha = 0.85f),
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .tactilePress { showQueueSheet = true }
                                        .testTag("queue_trigger_button"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                        contentDescription = "Playing queue",
                                        tint = ThemeTokens.TextPrimary.copy(alpha = 0.85f),
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Layer 3.5: Spinning Vinyl Record Disc (94% size, ~20% right crescent peek when playing)
            val isVinylVisible = vinylActiveScale > 0.01f && (
                isVinylDeployed ||
                    abs(rawVinylSlideDp.value) > 0.4f ||
                    abs(rawCoverSlideDp.value) > 0.4f ||
                    vinylAngularVelDegPerSec > 0.5f
                )
            if (isVinylVisible) {
                val vinylSize = coverSize * 0.94f
                val centerLabelSize = vinylSize * 0.37f
                val vinylBaseX = coverX + swipeDeltaDp + (coverSize - vinylSize) / 2f
                val vinylBaseY = coverY + (coverSize - vinylSize) / 2f
                VinylRecordDisc(
                    track = activeTrack,
                    discSize = vinylSize,
                    centerLabelSize = centerLabelSize,
                    rotationDeg = vinylRotationDeg,
                    alpha = vinylActiveScale,
                    modifier = Modifier
                        .offset(x = vinylBaseX, y = vinylBaseY)
                        .graphicsLayer {
                            translationX = with(density) { vinylDiscOffsetX.toPx() }
                        }
                        .testTag("hero_vinyl_disc"),
                )
            }

            // Layer 4: Unblurred Foreground Cover Art at Full 1.0f Scale with Directional Slide Transition & Double-Tap Heart Burst
            val isHeroDoubleTapEnabled = progress > 0.72f && !state.isLyricsExpanded
            val transitionState = state.trackTransitionState ?: TrackTransitionState(
                track = activeTrack,
                sequenceId = state.trackTransitionSequence,
                direction = state.trackTransitionDirection,
            )

            Box(
                modifier = Modifier
                    .offset(x = coverX + swipeDeltaDp, y = coverY)
                    .graphicsLayer {
                        translationX = with(density) { coverVinylOffsetX.toPx() }
                    }
                    .size(coverSize)
                    .then(
                        if (progress > 0.25f && !state.isLyricsExpanded) {
                            Modifier.shadow(
                                elevation = (22f * progress).dp,
                                shape = RoundedCornerShape(coverCornerRadius),
                                ambientColor = Color.Black.copy(alpha = 0.65f),
                                spotColor = Color.Black.copy(alpha = 0.65f),
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clip(RoundedCornerShape(coverCornerRadius))
                    .then(
                        if (isHeroDoubleTapEnabled) {
                            Modifier.pointerInput(activeTrack.id, isHeroDoubleTapEnabled) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        if (!isFavorite) {
                                            callbacks.onAddFavorite(activeTrack.id)
                                        }
                                        coverHeartBurstTrigger++
                                        titleHeartBurstTrigger++
                                    },
                                )
                            }
                        } else {
                            Modifier
                        }
                    ),
            ) {
                AnimatedContent(
                    targetState = transitionState,
                    contentKey = { "${it.track.id}_${it.sequenceId}" },
                    transitionSpec = {
                        val dir = if (targetState.direction >= 0) 1 else -1
                        (slideInHorizontally(
                            animationSpec = spring(dampingRatio = 0.88f, stiffness = 280f)
                        ) { fullWidth -> dir * fullWidth } + fadeIn(tween(240)))
                            .togetherWith(
                                slideOutHorizontally(
                                    animationSpec = spring(dampingRatio = 0.88f, stiffness = 280f)
                                ) { fullWidth -> -dir * fullWidth } +
                                    scaleOut(targetScale = 0.88f, animationSpec = tween(220)) +
                                    fadeOut(tween(200))
                            )
                            .using(SizeTransform(clip = true))
                    },
                    label = "hero_cover_directional_transition",
                ) { renderedTransition ->
                    CrispForegroundCoverArt(
                        track = renderedTransition.track,
                        displaySize = coverSize,
                        cornerRadius = coverCornerRadius,
                    )
                }

                // Floating Heart Burst Overlay when Hero Cover Art is Double-Tapped
                HeroCoverHeartBurstOverlay(
                    triggerCount = coverHeartBurstTrigger,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Layer 5: SINGLE Shared Title & Interactive Artist / Album Block with Sequential Fade (150ms out -> 220ms in)
            Box(
                modifier = Modifier
                    .offset(x = titleX + swipeDeltaDp, y = titleY)
                    .width(titleWidth)
                    .height(titleBoxHeight),
                contentAlignment = Alignment.CenterStart,
            ) {
                AnimatedContent(
                    targetState = transitionState,
                    contentKey = { "${it.track.id}_${it.sequenceId}" },
                    transitionSpec = {
                        fadeIn(
                            animationSpec = tween(durationMillis = 220, delayMillis = 150)
                        ) togetherWith fadeOut(
                            animationSpec = tween(durationMillis = 150)
                        )
                    },
                    label = "track_title_sequential_fade",
                ) { renderedTransition ->
                    val renderedTrack = renderedTransition.track
                    val isTitleInteractive = progress > 0.55f && !state.isLyricsExpanded
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(if (isTitleInteractive) 4.dp else 2.dp),
                    ) {
                        Text(
                            text = renderedTrack.title,
                            color = ThemeTokens.TextPrimary,
                            fontSize = titleFontSp.sp,
                            lineHeight = if (isTitleInteractive) 26.sp else 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = if (isTitleInteractive) {
                                Modifier
                                    .tactilePress { showAudioSpecPopover = true }
                                    .testTag("player_title_metadata_trigger")
                            } else {
                                Modifier
                            },
                        )

                        if (isTitleInteractive) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = renderedTrack.artist,
                                    color = ThemeTokens.TextSecondary,
                                    fontSize = subtitleFontSp.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .tactilePress {
                                            scope.launch {
                                                anchoredState.animateTo(PlayerSheetState.Collapsed)
                                            }
                                            callbacks.onSelectTab(AppTab.LIBRARY)
                                            callbacks.onSelectLibrarySubTab(LibrarySubTab.ARTISTS)
                                            callbacks.onOpenArtist(renderedTrack.artist)
                                        }
                                        .testTag("player_artist_link"),
                                )
                                if (renderedTrack.album.isNotBlank()) {
                                    Text(
                                        text = " — ",
                                        color = ThemeTokens.TextSecondary.copy(alpha = 0.7f),
                                        fontSize = subtitleFontSp.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = renderedTrack.album,
                                        color = ThemeTokens.TextSecondary,
                                        fontSize = subtitleFontSp.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .weight(1f, fill = false)
                                            .tactilePress {
                                                scope.launch {
                                                    anchoredState.animateTo(PlayerSheetState.Collapsed)
                                                }
                                                callbacks.onSelectTab(AppTab.LIBRARY)
                                                callbacks.onSelectLibrarySubTab(LibrarySubTab.ALBUMS)
                                                callbacks.onOpenAlbum(renderedTrack.album)
                                            }
                                            .testTag("player_album_link"),
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = renderedTrack.artist,
                                color = ThemeTokens.TextSecondary,
                                fontSize = subtitleFontSp.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // Layer 6: Mini-Player Right-Side Buttons (fade out smoothly 0f..0.25f)
            if (miniControlsAlpha > 0.01f) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .height(ThemeTokens.MiniPlayerHeight)
                        .padding(end = 10.dp)
                        .graphicsLayer { alpha = miniControlsAlpha },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .tactilePress { callbacks.onTogglePlayPause() }
                            .testTag("mini_play_pause_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        MorphingPlayPauseIcon(
                            isPlaying = state.isPlaying,
                            color = ThemeTokens.TextPrimary,
                            contentDescription = if (state.isPlaying) "Pause" else "Play",
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .tactilePress { callbacks.onSkipNext() }
                            .testTag("mini_next_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Next track",
                            tint = ThemeTokens.TextPrimary,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }
        }
    }

    if (showAudioSpecPopover) {
        SongInfoSheet(
            track = activeTrack,
            spec = state.activeAudioSpec,
            playCount = state.trackPlayCounts[activeTrack.id] ?: 0,
            replayGainDb = state.activeReplayGainDb,
            onDismiss = { showAudioSpecPopover = false },
            onEditMetadata = { showEditMetadataSheet = true },
        )
    }

    if (showEditMetadataSheet) {
        EditMetadataSheet(
            track = activeTrack,
            onDismiss = { showEditMetadataSheet = false },
            onMetadataSaved = { trackId, edited ->
                callbacks.onTrackMetadataUpdated(trackId, edited)
            },
        )
    }

    if (showQueueSheet) {
        ModalBottomSheet(
            onDismissRequest = { showQueueSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = ThemeTokens.ElevatedSurface,
            contentColor = ThemeTokens.TextPrimary,
        ) {
            QueueAndModesSheet(
                state = state,
                callbacks = callbacks,
                onDismiss = { showQueueSheet = false },
            )
        }
    }

    if (showSleepTimerSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSleepTimerSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = ThemeTokens.ElevatedSurface,
            contentColor = ThemeTokens.TextPrimary,
        ) {
            SleepTimerSheet(
                activeOption = state.sleepTimerOption,
                remainingMs = state.sleepTimerRemainingMs,
                onSelectOption = { option ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    callbacks.setSleepTimer(option)
                    showSleepTimerSheet = false
                },
            )
        }
    }
}

@Composable
private fun MorphingPlayPauseIcon(
    isPlaying: Boolean,
    color: Color,
    @Suppress("UNUSED_PARAMETER") contentDescription: String,
    modifier: Modifier = Modifier,
) {
    // Driven strictly by isPlaying Boolean so track skips never trigger spurious morphs
    val morphFraction by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 320f),
        label = "play_pause_canvas_morph",
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val t = morphFraction.coerceIn(0f, 1f)

        // Left quad: Play triangle left half -> Pause left bar
        val l1x = lerpFloat(0.24f, 0.22f, t) * w
        val l1y = lerpFloat(0.14f, 0.18f, t) * h
        val l2x = lerpFloat(0.54f, 0.40f, t) * w
        val l2y = lerpFloat(0.315f, 0.18f, t) * h
        val l3x = lerpFloat(0.54f, 0.40f, t) * w
        val l3y = lerpFloat(0.685f, 0.82f, t) * h
        val l4x = lerpFloat(0.24f, 0.22f, t) * w
        val l4y = lerpFloat(0.86f, 0.82f, t) * h

        // Right quad: Play triangle tip half -> Pause right bar
        val r1x = lerpFloat(0.525f, 0.60f, t) * w
        val r1y = lerpFloat(0.305f, 0.18f, t) * h
        val r2x = lerpFloat(0.86f, 0.78f, t) * w
        val r2y = lerpFloat(0.498f, 0.18f, t) * h
        val r3x = lerpFloat(0.86f, 0.78f, t) * w
        val r3y = lerpFloat(0.502f, 0.82f, t) * h
        val r4x = lerpFloat(0.525f, 0.60f, t) * w
        val r4y = lerpFloat(0.695f, 0.82f, t) * h

        val leftPath = Path().apply {
            moveTo(l1x, l1y)
            lineTo(l2x, l2y)
            lineTo(l3x, l3y)
            lineTo(l4x, l4y)
            close()
        }
        val rightPath = Path().apply {
            moveTo(r1x, r1y)
            lineTo(r2x, r2y)
            lineTo(r3x, r3y)
            lineTo(r4x, r4y)
            close()
        }

        drawPath(path = leftPath, color = color)
        drawPath(path = rightPath, color = color)
    }
}

@Composable
private fun InlineActiveLyricPreview(
    trackId: Long,
    lyrics: LyricsContent?,
    isLoading: Boolean,
    isPlaying: Boolean,
    positionProvider: () -> Long,
    lyricOffsetMs: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var framePositionMs by remember(trackId) { mutableLongStateOf(positionProvider()) }

    LaunchedEffect(trackId, lyrics, isPlaying) {
        framePositionMs = positionProvider()
        if (lyrics == null || !lyrics.isSynced || !isPlaying) return@LaunchedEffect
        while (true) {
            withFrameNanos {
                framePositionMs = positionProvider()
            }
        }
    }

    val previewText = when {
        isLoading -> "Loading lyrics..."
        lyrics == null || lyrics.lines.isEmpty() -> "No lyrics available"
        !lyrics.isSynced -> lyrics.lines.firstOrNull { it.text.isNotBlank() }?.text ?: "No lyrics available"
        else -> {
            val effectivePosMs = (framePositionMs + lyricOffsetMs).coerceAtLeast(0L)
            var activeText: String? = null
            for (line in lyrics.lines) {
                val ts = line.timestampMs ?: continue
                if (ts <= effectivePosMs) {
                    if (line.text.isNotBlank()) activeText = line.text
                } else {
                    break
                }
            }
            activeText
                ?: lyrics.lines.firstOrNull { it.text.isNotBlank() }?.text
                ?: "No lyrics available"
        }
    }

    Box(
        modifier = modifier
            .tactilePress(onClick = onClick)
            .testTag("inline_active_lyric_preview"),
        contentAlignment = Alignment.CenterStart,
    ) {
        AnimatedContent(
            targetState = previewText,
            transitionSpec = {
                fadeIn(tween(180)) togetherWith fadeOut(tween(140))
            },
            label = "inline_lyric_preview_crossfade",
        ) { line ->
            Text(
                text = line,
                color = Color.White.copy(alpha = 0.70f),
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun VinylRecordDisc(
    track: AudioTrack,
    discSize: Dp,
    centerLabelSize: Dp,
    rotationDeg: Float,
    alpha: Float,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var labelLoadFailed by remember(track.artworkUri) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .size(discSize)
            .graphicsLayer { this.alpha = alpha }
            .shadow(
                elevation = (14f * alpha).dp,
                shape = CircleShape,
                ambientColor = Color.Black.copy(alpha = 0.7f),
                spotColor = Color.Black.copy(alpha = 0.7f),
            )
            .clip(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        // Rotating vinyl body + concentric micro-grooves + rotating center artwork label
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = rotationDeg },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val outerR = size.minDimension / 2f
                val labelR = (centerLabelSize.toPx() / 2f).coerceAtLeast(outerR * 0.25f)

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF1E1E22),
                            Color(0xFF0E0E10),
                            Color(0xFF17171A),
                        ),
                        center = center,
                        radius = outerR,
                    ),
                    radius = outerR,
                    center = center,
                )

                val grooveCount = 26
                val grooveStart = labelR + 3.dp.toPx()
                val grooveEnd = outerR - 3.dp.toPx()
                val step = ((grooveEnd - grooveStart) / grooveCount).coerceAtLeast(1.2f)
                for (i in 0..grooveCount) {
                    val r = grooveStart + i * step
                    if (r >= grooveEnd) break
                    drawCircle(
                        color = if (i % 3 == 0) Color.White.copy(alpha = 0.055f) else Color.Black.copy(alpha = 0.36f),
                        radius = r,
                        center = center,
                        style = Stroke(width = 0.75.dp.toPx()),
                    )
                }

                // Subtle outer rim highlight
                drawCircle(
                    color = Color.White.copy(alpha = 0.14f),
                    radius = outerR - 0.8.dp.toPx(),
                    center = center,
                    style = Stroke(width = 1.2.dp.toPx()),
                )
            }

            // 76.dp Circular Center Track Label
            Box(
                modifier = Modifier
                    .size(centerLabelSize)
                    .clip(CircleShape)
                    .background(Color(0xFF22181A))
                    .border(
                        width = 1.dp,
                        color = Color.White.copy(alpha = 0.18f),
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (labelLoadFailed) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = ThemeTokens.CrimsonAccent,
                        modifier = Modifier.size((centerLabelSize * 0.42f).coerceAtLeast(16.dp)),
                    )
                } else {
                    AsyncImage(
                        model = remember(track.artworkUri) {
                            ImageRequest.Builder(context)
                                .data(track.artworkUri)
                                .size(384)
                                .crossfade(false)
                                .build()
                        },
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        onSuccess = { labelLoadFailed = false },
                        onError = { labelLoadFailed = true },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // Center spindle hole
                Box(
                    modifier = Modifier
                        .size((discSize * 0.042f).coerceIn(4.dp, 9.dp))
                        .clip(CircleShape)
                        .background(Color(0xFF09090A))
                        .border(
                            width = 0.8.dp,
                            color = Color.White.copy(alpha = 0.28f),
                            shape = CircleShape,
                        ),
                )
            }
        }

        // Fixed diagonal studio light sheen across the spinning grooves
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.sweepGradient(
                    0.00f to Color.Transparent,
                    0.10f to Color.White.copy(alpha = 0.09f),
                    0.22f to Color.Transparent,
                    0.50f to Color.Transparent,
                    0.60f to Color.White.copy(alpha = 0.08f),
                    0.72f to Color.Transparent,
                    1.00f to Color.Transparent,
                ),
            )
        }
    }
}

@Composable
private fun HeroCoverHeartBurstOverlay(
    triggerCount: Int,
    modifier: Modifier = Modifier,
) {
    val burstAnim = remember { Animatable(0f) }
    var showBurst by remember { mutableStateOf(false) }

    LaunchedEffect(triggerCount) {
        if (triggerCount > 0) {
            showBurst = true
            burstAnim.snapTo(0f)
            burstAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 720, easing = FastOutSlowInEasing),
            )
            showBurst = false
        }
    }

    if (!showBurst) return

    val t = burstAnim.value
    val scale = when {
        t < 0.28f -> lerpFloat(0.35f, 1.24f, t / 0.28f)
        t < 0.48f -> lerpFloat(1.24f, 0.96f, (t - 0.28f) / 0.20f)
        else -> lerpFloat(0.96f, 1.08f, (t - 0.48f) / 0.52f)
    }
    val alpha = when {
        t < 0.15f -> t / 0.15f
        t > 0.62f -> (1f - (t - 0.62f) / 0.38f).coerceIn(0f, 1f)
        else -> 1f
    }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f - 28.dp.toPx() * t)
            val maxRadius = size.minDimension * 0.28f
            val dotAlpha = ((1f - t) * 1.15f).coerceIn(0f, 1f)
            for (i in 0 until 8) {
                val angle = (i * 45.0) * (PI / 180.0)
                val dist = maxRadius * (0.25f + 0.75f * t)
                val pos = Offset(
                    x = center.x + (cos(angle) * dist).toFloat(),
                    y = center.y + (sin(angle) * dist).toFloat(),
                )
                drawCircle(
                    color = if (i % 2 == 0) ThemeTokens.CrimsonAccent.copy(alpha = dotAlpha)
                    else Color.White.copy(alpha = dotAlpha * 0.9f),
                    radius = (5.dp.toPx() * (1f - t * 0.65f)).coerceAtLeast(1f),
                    center = pos,
                )
            }
        }

        Icon(
            imageVector = Icons.Filled.Favorite,
            contentDescription = null,
            tint = ThemeTokens.CrimsonAccent,
            modifier = Modifier
                .size(86.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationY = -28.dp.toPx() * t
                    this.alpha = alpha
                },
        )
    }
}

@Composable
private fun AnimatedFavoriteHeartButton(
    isFavorite: Boolean,
    burstTrigger: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val heartScaleAnim = remember { Animatable(1f) }
    val particleAnim = remember { Animatable(0f) }
    var showParticles by remember { mutableStateOf(false) }

    LaunchedEffect(burstTrigger) {
        if (burstTrigger > 0) {
            showParticles = true
            launch {
                heartScaleAnim.snapTo(0.75f)
                heartScaleAnim.animateTo(
                    targetValue = 1.38f,
                    animationSpec = spring(dampingRatio = 0.45f, stiffness = 520f),
                )
                heartScaleAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.55f, stiffness = 380f),
                )
            }
            particleAnim.snapTo(0f)
            particleAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
            )
            showParticles = false
        }
    }

    IconButton(
        onClick = onClick,
        modifier = modifier.size(40.dp),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            if (showParticles) {
                val pt = particleAnim.value
                Canvas(modifier = Modifier.size(40.dp)) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val maxR = size.minDimension * 0.46f
                    val alpha = (1f - pt).coerceIn(0f, 1f)
                    for (i in 0 until 8) {
                        val angle = (i * 45.0) * (PI / 180.0)
                        val dist = maxR * (0.28f + 0.72f * pt)
                        drawCircle(
                            color = if (i % 2 == 0) ThemeTokens.CrimsonAccent.copy(alpha = alpha)
                            else Color.White.copy(alpha = alpha),
                            radius = 2.6.dp.toPx() * (1f - pt * 0.6f),
                            center = Offset(
                                x = center.x + (cos(angle) * dist).toFloat(),
                                y = center.y + (sin(angle) * dist).toFloat(),
                            ),
                        )
                    }
                }
            }

            Icon(
                imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                contentDescription = if (isFavorite) "Remove favorite" else "Add favorite",
                tint = if (isFavorite) ThemeTokens.CrimsonAccent else ThemeTokens.TextPrimary,
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer {
                        scaleX = heartScaleAnim.value
                        scaleY = heartScaleAnim.value
                    },
            )
        }
    }
}

@Composable
private fun CrispForegroundCoverArt(
    track: AudioTrack,
    displaySize: Dp,
    cornerRadius: Dp,
) {
    val context = LocalContext.current
    var loadFailed by remember(track.artworkUri) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(cornerRadius))
            .background(ThemeTokens.ElevatedSurface),
        contentAlignment = Alignment.Center,
    ) {
        if (loadFailed) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = ThemeTokens.TextSecondary,
                modifier = Modifier.size((displaySize * 0.42f).coerceIn(18.dp, 84.dp)),
            )
        } else {
            AsyncImage(
                model = remember(track.artworkUri) {
                    ImageRequest.Builder(context)
                        .data(track.artworkUri)
                        .size(1024)
                        .crossfade(false)
                        .build()
                },
                contentDescription = "${track.album} cover art",
                contentScale = ContentScale.Crop,
                onSuccess = { loadFailed = false },
                onError = { loadFailed = true },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun FrameSyncedScrubber(
    trackId: Long,
    durationMs: Long,
    isPlaying: Boolean,
    positionProvider: () -> Long,
    onSeekTo: (Long) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    var framePosMs by remember { mutableLongStateOf(positionProvider()) }

    LaunchedEffect(trackId) {
        if (!isDragging) {
            framePosMs = positionProvider()
        }
    }

    LaunchedEffect(isPlaying, durationMs, trackId) {
        while (true) {
            withFrameNanos {
                if (!isDragging) {
                    framePosMs = positionProvider()
                }
            }
        }
    }

    val safeDuration = durationMs.coerceAtLeast(1L)
    val displayPosMs = if (isDragging) (dragFraction * safeDuration).toLong() else framePosMs
    val rawProgress = if (isDragging) dragFraction else (framePosMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 200f),
        label = "scrubber_transition_sweep",
    )
    val progress = if (isDragging) dragFraction else animatedProgress.coerceIn(0f, 1f)

    val barHeight by animateDpAsState(
        targetValue = if (isDragging) 10.dp else 6.dp,
        animationSpec = ThemeTokens.fluidSpring(),
        label = "scrubber_thickness",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("player_scrubber"),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp)
                .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(safeDuration) {
                    detectTapGestures { offset ->
                        val frac = (offset.x / trackWidthPx).coerceIn(0f, 1f)
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSeekTo((frac * safeDuration).toLong())
                    }
                }
                .pointerInput(safeDuration) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            dragFraction = (offset.x / trackWidthPx).coerceIn(0f, 1f)
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            dragFraction = (change.position.x / trackWidthPx).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            onSeekTo((dragFraction * safeDuration).toLong())
                            isDragging = false
                        },
                        onDragCancel = {
                            isDragging = false
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(barHeight)
                    .drawBehind {
                        val radius = CornerRadius(size.height / 2f, size.height / 2f)
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.24f),
                            cornerRadius = radius,
                        )
                        drawRoundRect(
                            color = Color.White,
                            size = Size(size.width * progress, size.height),
                            cornerRadius = radius,
                        )
                    },
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatTimestamp(displayPosMs),
                color = ThemeTokens.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
            val remainingMs = (durationMs - displayPosMs).coerceAtLeast(0L)
            Text(
                text = "-${formatTimestamp(remainingMs)}",
                color = ThemeTokens.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
        }
    }
}

@Composable
private fun SleepTimerSheet(
    activeOption: SleepTimerOption,
    remainingMs: Long,
    onSelectOption: (SleepTimerOption) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 20.dp)
            .testTag("sleep_timer_sheet"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = "Sleep Timer",
                    color = ThemeTokens.TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                )
                val subtitle = when (activeOption) {
                    SleepTimerOption.OFF -> "Gentle 10s fade-out before pausing"
                    SleepTimerOption.END_OF_TRACK -> "Pauses when the current track finishes"
                    else -> "Pausing in ${formatTimestamp(remainingMs)}"
                }
                Text(
                    text = subtitle,
                    color = if (activeOption != SleepTimerOption.OFF) ThemeTokens.CrimsonAccent else ThemeTokens.TextSecondary,
                    fontSize = 13.sp,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ThemeTokens.ElevatedSurfaceSecondary),
        ) {
            SleepTimerOption.entries.forEachIndexed { index, option ->
                val isSelected = activeOption == option
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectOption(option) }
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("sleep_timer_option_${option.name.lowercase()}"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = option.label,
                        color = if (isSelected) ThemeTokens.CrimsonAccent else ThemeTokens.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    )
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = ThemeTokens.CrimsonAccent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                if (index < SleepTimerOption.entries.lastIndex) {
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

private fun formatTimestamp(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.US, "%d:%02d", minutes, seconds)
}
