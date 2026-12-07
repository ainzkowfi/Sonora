package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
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
import com.example.playback.AudioSpec
import com.example.playback.SleepTimerOption
import com.example.ui.state.AppTab
import com.example.ui.state.LibrarySubTab
import com.example.ui.state.PlayerCallbacks
import com.example.ui.state.PlayerUiState
import com.example.ui.state.RepeatModeState
import com.example.ui.theme.ThemeTokens
import com.styropyr0.prismal.PrismalBackdrop
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

enum class PlayerSheetState {
    Collapsed,
    Expanded,
}

private const val SILKY_MORPH_DAMPING = 0.88f
private const val SILKY_MORPH_STIFFNESS = 85f

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MorphingPlayerSheet(
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    positionProvider: () -> Long,
    backdrop: PrismalBackdrop? = null,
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
    var showLyricOffsetBar by remember { mutableStateOf(false) }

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
            velocityThreshold = { with(density) { 500.dp.toPx() } },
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

        // Smooth animation between Hero view and Docked Lyrics header inside the expanded state
        val lyricsFraction by animateFloatAsState(
            targetValue = if (state.isLyricsExpanded) 1f else 0f,
            animationSpec = ThemeTokens.morphSheetSpring(),
            label = "lyrics_mode_fraction",
        )

        // Play/Pause scale pulse on full-screen Hero cover
        val playScale by animateFloatAsState(
            targetValue = if (state.isPlaying) 1.0f else 0.88f,
            animationSpec = ThemeTokens.fluidSpring(),
            label = "hero_cover_play_scale",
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

        // --- Full-Width Rectangle Geometry (0.dp margins, 0.dp corners -> zero corner/shadow glitch) ---
        val containerHeight = lerp(ThemeTokens.MiniPlayerHeight, totalHeight, progress)
        val bottomOffset = lerp(collapsedBottomOffset, 0.dp, progress)

        // --- Opacity Curves ---
        val miniControlsAlpha = (1f - progress / 0.25f).coerceIn(0f, 1f)
        val miniBarSurfaceAlpha = (1f - progress * 2.2f).coerceIn(0f, 1f)
        val ambientAlpha = (progress * 1.8f).coerceIn(0f, 1f)
        val fullControlsAlpha = ((progress - 0.65f) / 0.35f).coerceIn(0f, 1f)
        val fullControlsScale = 0.94f + 0.06f * fullControlsAlpha

        // --- Shared Coordinate Target Positions (Hero vs Docked Lyrics vs Collapsed Mini) ---
        val topHandleBottomY = statusTopPadding + 32.dp
        val bottomNavSafePad = navBottomPadding + 14.dp
        val lowerStackHeight = 242.dp
        val expandedTitleY = (totalHeight - bottomNavSafePad - lowerStackHeight - 66.dp)
            .coerceAtLeast(topHandleBottomY + 210.dp)

        val availableHeroVertical = (expandedTitleY - topHandleBottomY - 22.dp).coerceAtLeast(180.dp)
        val heroTargetSize = minOf(ThemeTokens.ExpandedCoverMaxSize, totalWidth - 48.dp, availableHeroVertical)
        val heroTargetX = (totalWidth - heroTargetSize) / 2f
        val heroTargetY = topHandleBottomY + ((expandedTitleY - topHandleBottomY - heroTargetSize) / 2f)
            .coerceAtLeast(8.dp)

        val lyricsCoverSize = ThemeTokens.DockedLyricsCoverSize // 44.dp
        val lyricsCoverX = 24.dp
        val lyricsCoverY = topHandleBottomY + 8.dp

        val expandedCoverSize = lerp(heroTargetSize, lyricsCoverSize, lyricsFraction)
        val expandedCoverX = lerp(heroTargetX, lyricsCoverX, lyricsFraction)
        val expandedCoverY = lerp(heroTargetY, lyricsCoverY, lyricsFraction)
        val expandedCoverRadius = lerp(ThemeTokens.ExpandedCoverCornerRadius, 8.dp, lyricsFraction)

        // Cover Art Interpolated Coordinates (0f Mini 48.dp -> 1f Hero/Lyrics)
        val miniCoverSize = 48.dp
        val miniCoverX = 16.dp
        val miniCoverY = (ThemeTokens.MiniPlayerHeight - miniCoverSize) / 2f
        val coverSize = lerp(miniCoverSize, expandedCoverSize, progress)
        val coverX = lerp(miniCoverX, expandedCoverX, progress)
        val coverY = lerp(miniCoverY, expandedCoverY, progress)
        val coverCornerRadius = lerp(8.dp, expandedCoverRadius, progress)

        // Title & Artist/Album Interpolated Coordinates
        val miniTitleX = miniCoverX + miniCoverSize + 12.dp // 76.dp
        val miniTitleY = (ThemeTokens.MiniPlayerHeight - 40.dp) / 2f
        val miniTitleWidth = (totalWidth - miniTitleX - 110.dp).coerceAtLeast(96.dp)

        val heroTitleX = 24.dp
        val heroTitleWidth = (totalWidth - 48.dp - 48.dp).coerceAtLeast(140.dp) // room for Favorite heart
        val lyricsTitleX = lyricsCoverX + lyricsCoverSize + 12.dp // 80.dp
        val lyricsTitleY = topHandleBottomY + 10.dp
        val lyricsTitleWidth = (totalWidth - lyricsTitleX - 24.dp - 64.dp).coerceAtLeast(120.dp)

        val titleX = lerp(miniTitleX, lerp(heroTitleX, lyricsTitleX, lyricsFraction), progress)
        val titleY = lerp(miniTitleY, lerp(expandedTitleY, lyricsTitleY, lyricsFraction), progress)
        val titleWidth = lerp(miniTitleWidth, lerp(heroTitleWidth, lyricsTitleWidth, lyricsFraction), progress)

        val titleFontSp = lerpFloat(14.5f, lerpFloat(22f, 16f, lyricsFraction), progress)
        val subtitleFontSp = lerpFloat(12f, lerpFloat(15f, 13f, lyricsFraction), progress)

        val isFavorite = activeTrack.id in state.favoriteTrackIds
        val swipeDeltaDp = with(density) { (animatedMiniSwipe * (1f - progress)).toDp() }

        // ONE Unified Morphing Rectangle Container (0.dp margins, 0.dp radius)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset { IntOffset(0, -with(density) { bottomOffset.roundToPx() }) }
                .fillMaxWidth()
                .height(containerHeight)
                .clip(RectangleShape)
                .anchoredDraggable(
                    state = anchoredState,
                    orientation = Orientation.Vertical,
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
            // Layer 0: Solid OLED base fading in rapidly as sheet lifts so Library never bleeds through
            if (ambientAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = ambientAlpha }
                        .background(ThemeTokens.OledBlack),
                )
            }

            // Layer 1: Live 120Hz Cover-Art MovingAmbientBackground (blur isolated INSIDE MovingAmbientBackground ONLY) + readability scrim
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
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.52f)),
                    )
                }
            }

            // Layer 2: Edge-to-Edge Rectangle Mini-Player Surface with single clean top hairline/shadow
            if (miniBarSurfaceAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = miniBarSurfaceAlpha }
                        .background(Color(0xEE141416)),
                ) {
                    // Subtle soft upward shadow edge & single crisp hairline at top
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

            // Layer 3: Full-Screen Chrome & Controls (fade/scale in 0.65f..1.0f)
            if (fullControlsAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = fullControlsAlpha
                            scaleX = fullControlsScale
                            scaleY = fullControlsScale
                        },
                ) {
                    // Subtle Top Drag-Handle Pill ONLY (no downward chevron arrow button)
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = statusTopPadding + 10.dp)
                            .width(36.dp)
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.36f))
                            .testTag("player_drag_handle"),
                    )

                    // Top-Right Action beside Title/Artist:
                    // Hero Mode -> Favorite Heart | Lyrics Mode -> Synced Offset Chip
                    if (!state.isLyricsExpanded) {
                        Box(
                            modifier = Modifier
                                .offset(x = totalWidth - 24.dp - 44.dp, y = expandedTitleY)
                                .minimumInteractiveComponentSize()
                                .tactilePress { callbacks.onToggleFavorite(activeTrack.id) }
                                .testTag("full_player_favorite_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = if (isFavorite) "Remove favorite" else "Add favorite",
                                tint = if (isFavorite) ThemeTokens.CrimsonAccent else ThemeTokens.TextPrimary,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    } else if (state.lyrics?.isSynced == true) {
                        val offsetSec = state.activeLyricOffsetMs / 1000f
                        val offsetButtonText = when {
                            state.activeLyricOffsetMs > 0L -> String.format(Locale.US, "+%.1fs", offsetSec)
                            state.activeLyricOffsetMs < 0L -> String.format(Locale.US, "%.1fs", offsetSec)
                            else -> "0.0s"
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = topHandleBottomY + 12.dp, end = 24.dp),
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

                    // Synced Lyrics Viewport (between docked header and lower transport controls)
                    if (state.isLyricsExpanded) {
                        LyricsView(
                            lyrics = state.lyrics,
                            isLoading = state.isLoadingLyrics,
                            isPlaying = state.isPlaying,
                            positionProvider = positionProvider,
                            onSeekToLine = { ts -> callbacks.onSeekTo(ts) },
                            lyricOffsetMs = state.activeLyricOffsetMs,
                            showOffsetControls = showLyricOffsetBar && state.lyrics?.isSynced == true,
                            onAdjustOffset = { deltaMs -> callbacks.adjustLyricOffset(activeTrack.id, deltaMs) },
                            onResetOffset = { callbacks.resetLyricOffset(activeTrack.id) },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(
                                    top = topHandleBottomY + 62.dp,
                                    bottom = bottomNavSafePad + 206.dp,
                                    start = 24.dp,
                                    end = 24.dp,
                                ),
                        )
                    }

                    // Bottom Controls Column: Lossless Pill (Hero only) + Scrubber + 5 Transport + 3 Icon Utility
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                    ) {
                        val specLabel = state.activeAudioSpec?.toDisplayLabel()
                        if (!state.isLyricsExpanded && specLabel != null) {
                            Text(
                                text = specLabel,
                                color = ThemeTokens.TextPrimary.copy(alpha = 0.85f),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.4.sp,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.White.copy(alpha = 0.12f))
                                    .border(
                                        width = 0.5.dp,
                                        color = Color.White.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(8.dp),
                                    )
                                    .tactilePress { showAudioSpecPopover = true }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                                    .testTag("audio_spec_badge"),
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                        }

                        // 120Hz / 144Hz Frame-Synced Scrubber
                        FrameSyncedScrubber(
                            durationMs = state.durationMs,
                            isPlaying = state.isPlaying,
                            positionProvider = positionProvider,
                            onSeekTo = callbacks::onSeekTo,
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        // 5-Button Transport Row: [Shuffle] — [Previous] — [Play/Pause] — [Next] — [Repeat]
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

                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.16f))
                                    .tactilePress(pressedScale = 0.92f) { callbacks.onTogglePlayPause() }
                                    .testTag("full_play_pause_button"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (state.isPlaying) "Pause" else "Play",
                                    tint = ThemeTokens.TextPrimary,
                                    modifier = Modifier.size(40.dp),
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

                        Spacer(modifier = Modifier.height(14.dp))

                        // 3 Equal Icon-Only Utility Buttons (NO text labels): [Lyrics] | [Sleep Timer] | [Queue]
                        val sleepActive = state.sleepTimerOption != SleepTimerOption.OFF
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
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

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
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

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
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

            // Layer 4: Unblurred Foreground Cover Art Sibling Layer above Background & Scrim
            // Decodes at high resolution (1024px) so diagonal morph from 48dp -> 310dp stays 100% razor-sharp
            val effectiveCoverScale = 1f + (playScale - 1f) * progress * (1f - lyricsFraction)
            Box(
                modifier = Modifier
                    .offset(x = coverX + swipeDeltaDp, y = coverY)
                    .size(coverSize)
                    .graphicsLayer {
                        scaleX = effectiveCoverScale
                        scaleY = effectiveCoverScale
                    },
            ) {
                CrispForegroundCoverArt(
                    track = activeTrack,
                    displaySize = coverSize,
                    cornerRadius = coverCornerRadius,
                )
            }

            // Layer 5: SINGLE Shared Title & Interactive Artist / Album Block
            Column(
                modifier = Modifier
                    .offset(x = titleX + swipeDeltaDp, y = titleY)
                    .width(titleWidth),
            ) {
                Text(
                    text = activeTrack.title,
                    color = ThemeTokens.TextPrimary,
                    fontSize = titleFontSp.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                if (progress > 0.55f && !state.isLyricsExpanded) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = activeTrack.artist,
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
                                    callbacks.onOpenArtist(activeTrack.artist)
                                }
                                .testTag("player_artist_link"),
                        )
                        if (activeTrack.album.isNotBlank()) {
                            Text(
                                text = " — ",
                                color = ThemeTokens.TextSecondary.copy(alpha = 0.7f),
                                fontSize = subtitleFontSp.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                            )
                            Text(
                                text = activeTrack.album,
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
                                        callbacks.onOpenAlbum(activeTrack.album)
                                    }
                                    .testTag("player_album_link"),
                            )
                        }
                    }
                } else {
                    Text(
                        text = activeTrack.artist,
                        color = ThemeTokens.TextSecondary,
                        fontSize = subtitleFontSp.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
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
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (state.isPlaying) "Pause" else "Play",
                            tint = ThemeTokens.TextPrimary,
                            modifier = Modifier.size(24.dp),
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

    if (showAudioSpecPopover && state.activeAudioSpec != null) {
        ModalBottomSheet(
            onDismissRequest = { showAudioSpecPopover = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = ThemeTokens.ElevatedSurface,
            contentColor = ThemeTokens.TextPrimary,
        ) {
            AudioSpecDetailSheet(
                track = activeTrack,
                spec = state.activeAudioSpec,
                replayGainDb = state.activeReplayGainDb,
            )
        }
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
private fun AudioSpecDetailSheet(
    track: AudioTrack,
    spec: AudioSpec,
    replayGainDb: Float?,
) {
    val fullFilePath = remember(track.folderPath, track.fileName) {
        if (track.folderPath.isBlank()) track.fileName else "${track.folderPath}/${track.fileName}"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp)
            .testTag("audio_spec_popover"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = ThemeTokens.CrimsonAccent,
                modifier = Modifier.size(22.dp),
            )
            Column {
                Text(
                    text = "Lossless Stream Details",
                    color = ThemeTokens.TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = spec.toDisplayLabel(),
                    color = ThemeTokens.CrimsonAccent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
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
            SpecDetailRow(label = "Codec", value = spec.codec)
            SpecDetailDivider()
            SpecDetailRow(
                label = "Bit Depth",
                value = spec.bitDepth?.let { "$it-bit PCM" } ?: "Floating / Encoded",
            )
            SpecDetailDivider()
            SpecDetailRow(
                label = "Sample Rate",
                value = if (spec.sampleRateHz > 0) "${spec.sampleRateHz} Hz (${spec.formattedSampleRate()})" else "Unknown",
            )
            SpecDetailDivider()
            SpecDetailRow(label = "Channels", value = spec.formattedChannels())
            SpecDetailDivider()
            SpecDetailRow(label = "Bitrate", value = spec.formattedBitrate() ?: "Variable")
            if (replayGainDb != null) {
                SpecDetailDivider()
                SpecDetailRow(
                    label = "ReplayGain",
                    value = String.format(Locale.US, "%+.2f dB", replayGainDb),
                )
            }
            SpecDetailDivider()
            SpecDetailRow(label = "File Path", value = fullFilePath)
        }
    }
}

@Composable
private fun SpecDetailRow(label: String, value: String) {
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
private fun SpecDetailDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 16.dp),
        thickness = ThemeTokens.DividerThickness,
        color = ThemeTokens.HairlineDivider,
    )
}

@Composable
private fun SmallQueueCoverArt(
    track: AudioTrack,
    size: Dp,
    cornerRadius: Dp,
) {
    val context = LocalContext.current
    var loadFailed by remember(track.artworkUri) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(ThemeTokens.ElevatedSurface),
        contentAlignment = Alignment.Center,
    ) {
        if (loadFailed) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = ThemeTokens.TextSecondary,
                modifier = Modifier.size(18.dp),
            )
        } else {
            AsyncImage(
                model = remember(track.artworkUri) {
                    ImageRequest.Builder(context)
                        .data(track.artworkUri)
                        .crossfade(true)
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

    LaunchedEffect(isPlaying, durationMs) {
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
    val progress = if (isDragging) dragFraction else (framePosMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)

    val barHeight by animateDpAsState(
        targetValue = if (isDragging) 8.dp else 4.dp,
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
                .height(30.dp)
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
                            color = Color.White.copy(alpha = 0.22f),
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

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatTimestamp(displayPosMs),
                color = ThemeTokens.TextSecondary,
                fontSize = 12.sp,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
            val remainingMs = (durationMs - displayPosMs).coerceAtLeast(0L)
            Text(
                text = "-${formatTimestamp(remainingMs)}",
                color = ThemeTokens.TextSecondary,
                fontSize = 12.sp,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
        }
    }
}

@Composable
private fun QueueAndModesSheet(
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    onDismiss: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Playing Next",
                color = ThemeTokens.TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (state.shuffleEnabled) ThemeTokens.CrimsonAccent.copy(alpha = 0.2f)
                            else ThemeTokens.ElevatedSurfaceSecondary
                        )
                        .tactilePress { callbacks.onToggleShuffle() }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("queue_shuffle_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = "Toggle shuffle",
                        tint = if (state.shuffleEnabled) ThemeTokens.CrimsonAccent else ThemeTokens.TextPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }

                val repeatActive = state.repeatMode != RepeatModeState.OFF
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (repeatActive) ThemeTokens.CrimsonAccent.copy(alpha = 0.2f)
                            else ThemeTokens.ElevatedSurfaceSecondary
                        )
                        .tactilePress { callbacks.onCycleRepeatMode() }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("queue_repeat_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (state.repeatMode == RepeatModeState.ONE) {
                            Icons.Rounded.RepeatOne
                        } else {
                            Icons.Rounded.Repeat
                        },
                        contentDescription = "Cycle repeat mode",
                        tint = if (repeatActive) ThemeTokens.CrimsonAccent else ThemeTokens.TextPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        HorizontalDivider(color = ThemeTokens.HairlineDivider, thickness = ThemeTokens.DividerThickness)

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .height(360.dp),
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            itemsIndexed(
                items = state.queue,
                key = { idx, track -> "${idx}_${track.id}" },
            ) { index, track ->
                val isCurrent = index == state.currentQueueIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            callbacks.onPlayQueueIndex(index)
                            onDismiss()
                        }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SmallQueueCoverArt(
                        track = track,
                        size = 42.dp,
                        cornerRadius = ThemeTokens.ThumbCornerRadius,
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            color = if (isCurrent) ThemeTokens.CrimsonAccent else ThemeTokens.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = track.artist,
                            color = ThemeTokens.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (isCurrent) {
                        AnimatedEqualizerBars(isPlaying = state.isPlaying)
                    }
                }
            }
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
