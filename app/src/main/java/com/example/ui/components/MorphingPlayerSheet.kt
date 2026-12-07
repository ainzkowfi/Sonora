package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.rounded.KeyboardArrowDown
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.data.AudioTrack
import com.example.playback.SleepTimerOption
import com.example.ui.state.PlayerCallbacks
import com.example.ui.state.PlayerUiState
import com.example.ui.state.RepeatModeState
import com.example.ui.theme.ThemeTokens
import com.styropyr0.prismal.PrismalBackdrop
import com.styropyr0.prismal.drawPrismalGlass
import com.styropyr0.prismal.effects.prismalBlur
import com.styropyr0.prismal.effects.prismalLens
import com.styropyr0.prismal.shapes.PrismalCapsule
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MorphingPlayerSheet(
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    positionProvider: () -> Long,
    expandProgress: Animatable<Float, *>,
    backdrop: PrismalBackdrop? = null,
    modifier: Modifier = Modifier,
) {
    val activeTrack = state.currentTrack ?: return
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    var showQueueSheet by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showLyricOffsetBar by remember { mutableStateOf(false) }

    val progress = expandProgress.value.coerceIn(0f, 1f)
    val isExpanded = progress > 0.5f

    LaunchedEffect(state.isLyricsExpanded, activeTrack.id) {
        if (!state.isLyricsExpanded) {
            showLyricOffsetBar = false
        }
    }

    BackHandler(enabled = progress > 0.05f) {
        if (state.isLyricsExpanded) {
            callbacks.onCloseLyrics()
        } else {
            scope.launch {
                expandProgress.animateTo(0f, ThemeTokens.fluidSpring())
            }
        }
    }

    val statusTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val collapsedBottomOffset =
        navBottomPadding + ThemeTokens.NavBarHeight + ThemeTokens.BottomDockGap + 8.dp

    val capsuleShape = remember { PrismalCapsule() }
    val glassBlurPx = with(density) { 24.dp.toPx() }
    val glassRefractionHeightPx = with(density) { 12.dp.toPx() }
    val glassRefractionAmountPx = with(density) { 26.dp.toPx() }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val totalHeight = maxHeight
        val totalWidth = maxWidth
        val dragRangePx = with(density) {
            (totalHeight - collapsedBottomOffset - ThemeTokens.MiniPlayerHeight)
                .toPx()
                .coerceAtLeast(1f)
        }

        val horizontalPadding = lerp(ThemeTokens.MiniPlayerHorizontalMargin, 0.dp, progress)
        val sheetHeight = lerp(ThemeTokens.MiniPlayerHeight, totalHeight, progress)
        val bottomOffset = lerp(collapsedBottomOffset, 0.dp, progress)
        val cornerRadius = lerp(ThemeTokens.MiniPlayerHeight / 2f, 0.dp, progress)

        var miniSwipeTranslationPx by remember { mutableFloatStateOf(0f) }
        var swipeHapticFired by remember { mutableStateOf(false) }
        val swipeThresholdPx = with(density) { ThemeTokens.MiniPlayerSwipeThreshold.toPx() }
        val animatedMiniSwipe by animateFloatAsState(
            targetValue = miniSwipeTranslationPx,
            animationSpec = ThemeTokens.fluidSpring(),
            label = "mini_swipe_x",
        )

        val miniAlpha = (1f - progress * 2.5f).coerceIn(0f, 1f)
        val ambientAlpha = (progress * 2.4f).coerceIn(0f, 1f)

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottomOffset, start = horizontalPadding, end = horizontalPadding)
                .fillMaxWidth()
                .height(sheetHeight)
                .clip(RoundedCornerShape(cornerRadius))
                .pointerInput(dragRangePx) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            val target = if (expandProgress.value > 0.42f) 1f else 0f
                            scope.launch {
                                expandProgress.animateTo(target, ThemeTokens.fluidSpring())
                            }
                        },
                        onDragCancel = {
                            val target = if (expandProgress.value > 0.5f) 1f else 0f
                            scope.launch {
                                expandProgress.animateTo(target, ThemeTokens.fluidSpring())
                            }
                        },
                    ) { change, dragAmount ->
                        change.consume()
                        val delta = -dragAmount / dragRangePx
                        scope.launch {
                            expandProgress.snapTo((expandProgress.value + delta).coerceIn(0f, 1f))
                        }
                    }
                }
                .testTag("morphing_player_sheet"),
        ) {
            // Collapsed Mini-Player frosted PrismalAGSL glass capsule matching bottom navbar
            if (miniAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = miniAlpha }
                        .then(
                            if (backdrop != null) {
                                Modifier.drawPrismalGlass(
                                    backdrop = backdrop,
                                    shape = { capsuleShape },
                                    effects = {
                                        prismalBlur(glassBlurPx)
                                        prismalLens(
                                            refractionHeight = glassRefractionHeightPx,
                                            refractionAmount = glassRefractionAmountPx,
                                            depthEffect = true,
                                            chromaticAberration = 0.015f,
                                        )
                                    },
                                    onDrawSurface = {
                                        drawRect(Color(0x9A161618))
                                    },
                                )
                            } else {
                                Modifier.background(Color(0xCC161618))
                            }
                        ),
                )
            }

            // Live 120Hz cover-art ambient lighting backdrop + adaptive 0.52f dark readability scrim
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

            // Collapsed 60.dp CircleShape Mini-Player Content
            if (miniAlpha > 0.01f) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = miniAlpha }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            scope.launch {
                                expandProgress.animateTo(1f, ThemeTokens.fluidSpring())
                            }
                        }
                        .pointerInput(activeTrack.id, progress < 0.05f) {
                            if (progress >= 0.05f) return@pointerInput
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
                        .padding(start = 10.dp, end = 6.dp)
                        .testTag("mini_player_bar"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .graphicsLayer { translationX = animatedMiniSwipe },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CoverArtBox(
                            track = activeTrack,
                            size = 42.dp,
                            cornerRadius = 8.dp,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeTrack.title,
                                color = ThemeTokens.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = activeTrack.artist,
                                color = ThemeTokens.TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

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

            // Expanded Full-Screen Now Playing Content (visible 0.25f .. 1f)
            val expandedAlpha = ((progress - 0.25f) / 0.75f).coerceIn(0f, 1f)
            if (expandedAlpha > 0.01f) {
                val playScale by animateFloatAsState(
                    targetValue = if (state.isPlaying) 1.0f else 0.86f,
                    animationSpec = ThemeTokens.fluidSpring(),
                    label = "hero_cover_play_scale",
                )
                val fullWidthHeroSize = (totalWidth - 48.dp).coerceAtLeast(220.dp)
                val maxSafeHeightHero = (totalHeight - statusTopPadding - navBottomPadding - 300.dp)
                    .coerceAtLeast(220.dp)
                val targetCoverSize = if (state.isLyricsExpanded) {
                    ThemeTokens.DockedLyricsCoverSize
                } else {
                    minOf(fullWidthHeroSize, maxSafeHeightHero)
                }
                val animatedCoverSize by animateDpAsState(
                    targetValue = lerp(42.dp, targetCoverSize, progress),
                    animationSpec = ThemeTokens.fluidSpring(),
                    label = "morph_cover_size",
                )
                val animatedCoverRadius by animateDpAsState(
                    targetValue = lerp(
                        8.dp,
                        if (state.isLyricsExpanded) 8.dp else ThemeTokens.ExpandedCoverCornerRadius,
                        progress,
                    ),
                    animationSpec = ThemeTokens.fluidSpring(),
                    label = "morph_cover_radius",
                )

                val isFavorite = activeTrack.id in state.favoriteTrackIds

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = expandedAlpha }
                        .padding(top = statusTopPadding + 8.dp)
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 8.dp)
                        .testTag("full_player_screen"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Drag handle + collapse chevron
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(38.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.32f)),
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .minimumInteractiveComponentSize()
                                .tactilePress {
                                    scope.launch {
                                        expandProgress.animateTo(0f, ThemeTokens.fluidSpring())
                                    }
                                }
                                .testTag("collapse_player_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Collapse player",
                                tint = ThemeTokens.TextPrimary,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }

                    if (state.isLyricsExpanded) {
                        // Compact 44dp docked header + offset sync button + Zero-Wrap Synced Lyrics
                        val offsetSec = state.activeLyricOffsetMs / 1000f
                        val offsetButtonText = when {
                            state.activeLyricOffsetMs > 0L -> String.format(Locale.US, "+%.1fs", offsetSec)
                            state.activeLyricOffsetMs < 0L -> String.format(Locale.US, "%.1fs", offsetSec)
                            else -> "0.0s"
                        }
                        val hasSyncedLyrics = state.lyrics?.isSynced == true

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CoverArtBox(
                                track = activeTrack,
                                size = animatedCoverSize,
                                cornerRadius = animatedCoverRadius,
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activeTrack.title,
                                    color = ThemeTokens.TextPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = activeTrack.artist,
                                    color = ThemeTokens.TextSecondary,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (hasSyncedLyrics) {
                                Spacer(modifier = Modifier.width(8.dp))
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
                                            if (showLyricOffsetBar) {
                                                Color.White.copy(alpha = 0.16f)
                                            } else {
                                                Color.White.copy(alpha = 0.08f)
                                            }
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

                        LyricsView(
                            lyrics = state.lyrics,
                            isLoading = state.isLoadingLyrics,
                            isPlaying = state.isPlaying,
                            positionProvider = positionProvider,
                            onSeekToLine = { ts -> callbacks.onSeekTo(ts) },
                            lyricOffsetMs = state.activeLyricOffsetMs,
                            showOffsetControls = showLyricOffsetBar && hasSyncedLyrics,
                            onAdjustOffset = { deltaMs -> callbacks.adjustLyricOffset(activeTrack.id, deltaMs) },
                            onResetOffset = { callbacks.resetLyricOffset(activeTrack.id) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(0.5f))

                        // Full-width Hero Cover Art with soft drop shadow (0.86f paused <-> 1.0f playing)
                        val coverModifier = if (progress > 0.99f && fullWidthHeroSize <= maxSafeHeightHero) {
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                        } else {
                            Modifier.size(animatedCoverSize)
                        }
                        Box(
                            modifier = coverModifier
                                .graphicsLayer {
                                    scaleX = playScale
                                    scaleY = playScale
                                }
                                .shadow(
                                    elevation = (24f * progress).dp,
                                    shape = RoundedCornerShape(animatedCoverRadius),
                                    ambientColor = Color.Black.copy(alpha = 0.65f),
                                    spotColor = Color.Black.copy(alpha = 0.75f),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            CoverArtBox(
                                track = activeTrack,
                                size = animatedCoverSize,
                                cornerRadius = animatedCoverRadius,
                                fillParent = progress > 0.99f && fullWidthHeroSize <= maxSafeHeightHero,
                            )
                        }

                        Spacer(modifier = Modifier.weight(0.6f))

                        // Title, Artist, Favorite, and Lossless Audio Spec (Expanded view ONLY)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activeTrack.title,
                                    color = ThemeTokens.TextPrimary,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "${activeTrack.artist} — ${activeTrack.album}",
                                    color = ThemeTokens.TextSecondary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            Box(
                                modifier = Modifier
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
                        }

                        // Lossless spec badge shown exclusively in expanded Full-Screen player
                        val specLabel = state.activeAudioSpec?.toDisplayLabel()
                        AnimatedVisibility(
                            visible = specLabel != null,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier.align(Alignment.Start),
                        ) {
                            Text(
                                text = specLabel.orEmpty(),
                                color = ThemeTokens.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.5.sp,
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.White.copy(alpha = 0.10f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                                    .testTag("audio_spec_badge"),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // 120Hz / 144Hz Frame-Synced Scrubber (4.dp -> 8.dp while dragging)
                    FrameSyncedScrubber(
                        durationMs = state.durationMs,
                        isPlaying = state.isPlaying,
                        positionProvider = positionProvider,
                        onSeekTo = callbacks::onSeekTo,
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Transport Controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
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
                                modifier = Modifier.size(40.dp),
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
                                modifier = Modifier.size(42.dp),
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
                                modifier = Modifier.size(40.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Bottom Utility Bar: Lyrics Toggle + Sleep Timer + Queue Trigger
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (state.isLyricsExpanded) Color.White.copy(alpha = 0.22f)
                                    else Color.Transparent
                                )
                                .tactilePress { callbacks.onToggleLyrics() }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                .testTag("lyrics_toggle_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lyrics,
                                    contentDescription = "Toggle lyrics",
                                    tint = if (state.isLyricsExpanded) ThemeTokens.CrimsonAccent else ThemeTokens.TextPrimary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = "Lyrics",
                                    color = if (state.isLyricsExpanded) ThemeTokens.CrimsonAccent else ThemeTokens.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }

                        val sleepActive = state.sleepTimerOption != SleepTimerOption.OFF
                        val sleepLabel = when (state.sleepTimerOption) {
                            SleepTimerOption.OFF -> "Timer"
                            SleepTimerOption.END_OF_TRACK -> "End"
                            else -> formatTimestamp(state.sleepTimerRemainingMs)
                        }
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (sleepActive) Color.White.copy(alpha = 0.20f)
                                    else Color.Transparent
                                )
                                .tactilePress { showSleepTimerSheet = true }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                .testTag("sleep_timer_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Bedtime,
                                    contentDescription = "Sleep timer",
                                    tint = if (sleepActive) ThemeTokens.CrimsonAccent else ThemeTokens.TextPrimary,
                                    modifier = Modifier.size(19.dp),
                                )
                                Text(
                                    text = sleepLabel,
                                    color = if (sleepActive) ThemeTokens.CrimsonAccent else ThemeTokens.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .tactilePress { showQueueSheet = true }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                .testTag("queue_trigger_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                    contentDescription = "Open queue and playback modes",
                                    tint = ThemeTokens.TextPrimary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Text(
                                    text = "Queue (${state.queue.size})",
                                    color = ThemeTokens.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showQueueSheet && isExpanded) {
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

    if (showSleepTimerSheet && isExpanded) {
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
private fun CoverArtBox(
    track: AudioTrack,
    size: Dp,
    cornerRadius: Dp,
    fillParent: Boolean = false,
) {
    val context = LocalContext.current
    val sizeMod = if (fillParent) Modifier.fillMaxSize() else Modifier.size(size)
    Box(
        modifier = sizeMod
            .clip(RoundedCornerShape(cornerRadius))
            .background(ThemeTokens.ElevatedSurface),
        contentAlignment = Alignment.Center,
    ) {
        SubcomposeAsyncImage(
            model = remember(track.artworkUri) {
                ImageRequest.Builder(context)
                    .data(track.artworkUri)
                    .crossfade(true)
                    .build()
            },
            contentDescription = "${track.album} cover art",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            error = {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ThemeTokens.ElevatedSurfaceSecondary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = ThemeTokens.TextSecondary,
                        modifier = Modifier.size(size * 0.42f),
                    )
                }
            },
        )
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
                .height(32.dp)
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
                    CoverArtBox(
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
