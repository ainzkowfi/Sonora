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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.snapTo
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
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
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
import com.example.ui.state.TrackTransitionState
import com.example.ui.theme.ThemeTokens
import com.styropyr0.prismal.PrismalBackdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin

enum class PlayerSheetState {
    Collapsed,
    Expanded,
}

enum class QueueSheetAnchor {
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

    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showAudioSpecPopover by remember { mutableStateOf(false) }
    var showEditMetadataSheet by remember { mutableStateOf(false) }
    var showLyricOffsetBar by remember { mutableStateOf(false) }
    var showLyricFinderSheet by remember { mutableStateOf(false) }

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
    val queueAnchoredState = remember(density) {
        AnchoredDraggableState(
            initialValue = QueueSheetAnchor.Collapsed,
            positionalThreshold = { totalDistance: Float -> totalDistance * 0.30f },
            velocityThreshold = { with(density) { 120.dp.toPx() }.coerceAtMost(400f) },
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
            showLyricFinderSheet = false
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
        val queueDragRangePx = with(density) {
            (totalHeight * 0.52f).toPx().coerceAtLeast(1f)
        }

        LaunchedEffect(dragRangePx) {
            anchoredState.updateAnchors(
                DraggableAnchors {
                    PlayerSheetState.Collapsed at dragRangePx
                    PlayerSheetState.Expanded at 0f
                }
            )
        }

        LaunchedEffect(queueDragRangePx) {
            queueAnchoredState.updateAnchors(
                DraggableAnchors {
                    QueueSheetAnchor.Collapsed at queueDragRangePx
                    QueueSheetAnchor.Expanded at 0f
                }
            )
        }

        val rawOffset = anchoredState.offset
        val progress = if (rawOffset.isNaN() || dragRangePx <= 1f) {
            if (anchoredState.currentValue == PlayerSheetState.Expanded) 1f else 0f
        } else {
            (1f - (rawOffset / dragRangePx)).coerceIn(0f, 1f)
        }

        val rawQueueOffset = queueAnchoredState.offset
        val queueProgress = if (rawQueueOffset.isNaN() || queueDragRangePx <= 1f) {
            if (queueAnchoredState.currentValue == QueueSheetAnchor.Expanded) 1f else 0f
        } else {
            (1f - (rawQueueOffset / queueDragRangePx)).coerceIn(0f, 1f)
        }
        val effectiveQueueProgress = queueProgress * ((progress - 0.65f) / 0.35f).coerceIn(0f, 1f)
        val q = effectiveQueueProgress

        LaunchedEffect(progress) {
            if (progress < 0.25f && queueAnchoredState.currentValue == QueueSheetAnchor.Expanded) {
                queueAnchoredState.snapTo(QueueSheetAnchor.Collapsed)
            }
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

        BackHandler(
            enabled = progress > 0.05f ||
                anchoredState.targetValue == PlayerSheetState.Expanded ||
                effectiveQueueProgress > 0.05f,
        ) {
            when {
                effectiveQueueProgress > 0.05f -> {
                    scope.launch {
                        queueAnchoredState.animateTo(QueueSheetAnchor.Collapsed)
                    }
                }
                state.isLyricsExpanded -> {
                    callbacks.onCloseLyrics()
                }
                else -> {
                    scope.launch {
                        anchoredState.animateTo(PlayerSheetState.Collapsed)
                    }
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
        val bottomSafeEdge = totalHeight - navBottomPadding - 12.dp
        val queueHandleRowHeight = 20.dp
        val utilitiesHeight = 48.dp
        val transportHeight = 72.dp
        val scrubberHeight = 64.dp
        val queueHandleY0 = bottomSafeEdge - queueHandleRowHeight
        val utilitiesY0 = queueHandleY0 - 4.dp - utilitiesHeight
        val transportY0 = utilitiesY0 - 24.dp - transportHeight
        val scrubberY0 = transportY0 - 26.dp - scrubberHeight
        val expandedTitleRowHeight = 52.dp
        val expandedTitleY = (scrubberY0 - 24.dp - expandedTitleRowHeight)
            .coerceAtLeast(heroTopY + 160.dp + 24.dp)

        val availableHeroVertical = (expandedTitleY - heroTopY - 28.dp).coerceAtLeast(160.dp)
        val heroTargetSize = minOf(totalWidth - 48.dp, availableHeroVertical)
        val heroTargetX = (totalWidth - heroTargetSize) / 2f
        val heroTargetY = heroTopY + ((availableHeroVertical - heroTargetSize) / 2f).coerceAtLeast(0.dp)

        val lyricsCoverSize = ThemeTokens.DockedLyricsCoverSize // 44.dp
        val lyricsCoverX = 24.dp
        val lyricsCoverY = topHandleBottomY + 8.dp

        // Compact Header Coordinates (q = 1f when Queue is pulled up)
        val compactRowTopY = topHandleBottomY + 12.dp
        val compactCoverSize = 52.dp
        val compactCoverX = 20.dp
        val compactCoverY = compactRowTopY
        val compactCoverRadius = 10.dp
        val compactScrubberTopY = compactRowTopY + compactCoverSize + 8.dp
        val compactHeaderBottomY = compactScrubberTopY + scrubberHeight + 8.dp

        val heroOrLyricsCoverSize = lerp(heroTargetSize, lyricsCoverSize, lyricsFraction)
        val heroOrLyricsCoverX = lerp(heroTargetX, lyricsCoverX, lyricsFraction)
        val heroOrLyricsCoverY = lerp(heroTargetY, lyricsCoverY, lyricsFraction)
        val heroOrLyricsCoverRadius = lerp(18.dp, 8.dp, lyricsFraction)

        val expandedCoverSize = lerp(heroOrLyricsCoverSize, compactCoverSize, q)
        val expandedCoverX = lerp(heroOrLyricsCoverX, compactCoverX, q)
        val expandedCoverY = lerp(heroOrLyricsCoverY, compactCoverY, q)
        val expandedCoverRadius = lerp(heroOrLyricsCoverRadius, compactCoverRadius, q)

        // Cover Art Interpolated Coordinates (0f Mini 48.dp -> 1f Hero/Lyrics/CompactQueue)
        val miniCoverSize = 48.dp
        val miniCoverX = 16.dp
        val miniCoverY = (ThemeTokens.MiniPlayerHeight - miniCoverSize) / 2f
        val coverSize = lerp(miniCoverSize, expandedCoverSize, progress)
        val coverX = lerp(miniCoverX, expandedCoverX, progress)
        val coverY = lerp(miniCoverY, expandedCoverY, progress)
        val coverCornerRadius = lerp(8.dp, expandedCoverRadius, progress)

        // Title & Artist/Album Interpolated Coordinates
        val miniTitleX = miniCoverX + miniCoverSize + 12.dp // 76.dp
        val miniTitleY = (ThemeTokens.MiniPlayerHeight - 42.dp) / 2f
        val miniTitleWidth = (totalWidth - miniTitleX - 110.dp).coerceAtLeast(96.dp)

        val heroTitleX = 24.dp
        val heroTitleWidth = (totalWidth - 48.dp - 40.dp - 16.dp).coerceAtLeast(140.dp)
        val lyricsTitleX = lyricsCoverX + lyricsCoverSize + 12.dp
        val lyricsTitleY = topHandleBottomY + 8.dp
        val lyricsRightReserve = if (state.lyrics?.isSynced == true) 112.dp else 56.dp
        val lyricsTitleWidth = (totalWidth - lyricsTitleX - 24.dp - lyricsRightReserve).coerceAtLeast(100.dp)

        val compactTitleX = compactCoverX + compactCoverSize + 12.dp
        val compactTitleY = compactRowTopY + 4.dp
        val compactTitleWidth = (totalWidth - compactTitleX - 152.dp).coerceAtLeast(88.dp)

        val expandedFinalTitleX = lerp(lerp(heroTitleX, lyricsTitleX, lyricsFraction), compactTitleX, q)
        val expandedFinalTitleY = lerp(lerp(expandedTitleY, lyricsTitleY, lyricsFraction), compactTitleY, q)
        val expandedFinalTitleWidth = lerp(lerp(heroTitleWidth, lyricsTitleWidth, lyricsFraction), compactTitleWidth, q)
        val expandedFinalTitleBoxHeight = lerp(lerp(expandedTitleRowHeight, 44.dp, lyricsFraction), 44.dp, q)

        val titleX = lerp(miniTitleX, expandedFinalTitleX, progress)
        val titleY = lerp(miniTitleY, expandedFinalTitleY, progress)
        val titleWidth = lerp(miniTitleWidth, expandedFinalTitleWidth, progress)
        val titleBoxHeight = lerp(42.dp, expandedFinalTitleBoxHeight, progress)

        val titleFontSp = lerpFloat(14.5f, lerpFloat(lerpFloat(22f, 16f, lyricsFraction), 15.5f, q), progress)
        val subtitleFontSp = lerpFloat(12f, lerpFloat(lerpFloat(16f, 13f, lyricsFraction), 12.5f, q), progress)

        val isFavorite = activeTrack.id in state.favoriteTrackIds
        val swipeDeltaDp = with(density) { (animatedMiniSwipe * (1f - progress)).toDp() }

        // Shared adaptive track progress states (isolated from root MorphingPlayerSheet composition scope
        // so 120Hz frame ticks never cancel pointerInput gestures on repeat/shuffle/utility buttons).
        val currentPositionProvider by rememberUpdatedState(positionProvider)
        val effectiveDurationMs = state.durationMs.takeIf { it > 0L } ?: activeTrack.durationMs.coerceAtLeast(1L)
        val currentDurationForProgress by rememberUpdatedState(effectiveDurationMs)
        val isScrubberDraggingState = remember { mutableStateOf(false) }
        val scrubberDragFractionState = remember { mutableFloatStateOf(0f) }
        val framePosMsState = remember { mutableLongStateOf(positionProvider()) }
        val displayedFraction = remember { Animatable(0f) }
        val morphJobState = remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

        fun launchFractionMorph(targetFrac: Float) {
            val clamped = targetFrac.coerceIn(0f, 1f)
            morphJobState.value?.cancel()
            morphJobState.value = scope.launch {
                displayedFraction.animateTo(
                    targetValue = clamped,
                    animationSpec = spring(
                        dampingRatio = 0.85f,
                        stiffness = 210f,
                    ),
                )
            }
        }

        LaunchedEffect(activeTrack.id) {
            isScrubberDraggingState.value = false
            scrubberDragFractionState.floatValue = 0f
            val initialPos = currentPositionProvider()
            framePosMsState.longValue = initialPos
            val dur = currentDurationForProgress.coerceAtLeast(1L).toFloat()
            val targetFrac = (initialPos.toFloat() / dur).coerceIn(0f, 1f)
            val startFrac = displayedFraction.value.coerceIn(0f, 1f)
            if (abs(startFrac - targetFrac) > 0.01f) {
                launchFractionMorph(targetFrac)
            } else {
                morphJobState.value?.cancel()
                displayedFraction.snapTo(targetFrac)
            }
        }

        LaunchedEffect(state.isPlaying, effectiveDurationMs, activeTrack.id) {
            val safeDur = effectiveDurationMs.coerceAtLeast(1L).toFloat()
            if (!isScrubberDraggingState.value) {
                val initialPos = currentPositionProvider()
                framePosMsState.longValue = initialPos
                val initialFrac = (initialPos.toFloat() / safeDur).coerceIn(0f, 1f)
                if (morphJobState.value?.isActive != true && abs(displayedFraction.value - initialFrac) > 0.045f) {
                    launchFractionMorph(initialFrac)
                } else if (morphJobState.value?.isActive != true) {
                    displayedFraction.snapTo(initialFrac)
                }
            }
            var prevPolledFrac = (framePosMsState.longValue.toFloat() / safeDur).coerceIn(0f, 1f)
            while (isActive) {
                if (state.isPlaying) {
                    val liveFrac = withFrameNanos {
                        if (isScrubberDraggingState.value) {
                            null
                        } else {
                            val livePos = currentPositionProvider()
                            framePosMsState.longValue = livePos
                            (livePos.toFloat() / safeDur).coerceIn(0f, 1f)
                        }
                    }
                    if (liveFrac != null && !isScrubberDraggingState.value) {
                        val deltaFromPrev = abs(liveFrac - prevPolledFrac)
                        prevPolledFrac = liveFrac
                        if (morphJobState.value?.isActive != true) {
                            if (deltaFromPrev > 0.045f) {
                                launchFractionMorph(liveFrac)
                            } else {
                                displayedFraction.snapTo(liveFrac)
                            }
                        }
                    }
                } else {
                    if (!isScrubberDraggingState.value) {
                        val pausedPos = currentPositionProvider()
                        framePosMsState.longValue = pausedPos
                        val pausedFrac = (pausedPos.toFloat() / safeDur).coerceIn(0f, 1f)
                        val deltaFromPrev = abs(pausedFrac - prevPolledFrac)
                        prevPolledFrac = pausedFrac
                        if (morphJobState.value?.isActive != true) {
                            if (deltaFromPrev > 0.045f) {
                                launchFractionMorph(pausedFrac)
                            } else {
                                displayedFraction.snapTo(pausedFrac)
                            }
                        }
                    }
                    delay(250L)
                }
            }
        }

        val verticalDragState = rememberDraggableState { delta ->
            anchoredState.dispatchRawDelta(delta)
        }
        val queueVerticalDragState = rememberDraggableState { delta ->
            queueAnchoredState.dispatchRawDelta(delta)
        }
        val queueNestedScroll = remember(queueAnchoredState, queueDragRangePx) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    val deltaY = available.y
                    return if (deltaY < 0f && !queueAnchoredState.offset.isNaN() && queueAnchoredState.offset > 0.5f) {
                        val consumed = queueAnchoredState.dispatchRawDelta(deltaY)
                        Offset(0f, consumed)
                    } else {
                        Offset.Zero
                    }
                }

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    val deltaY = available.y
                    return if (deltaY > 0f) {
                        val handled = queueAnchoredState.dispatchRawDelta(deltaY)
                        Offset(0f, handled)
                    } else {
                        Offset.Zero
                    }
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    val off = queueAnchoredState.offset
                    return if (!off.isNaN() && off > 0.5f) {
                        queueAnchoredState.settle(
                            available.y.coerceIn(-MAX_CLAMPED_FLICK_VELOCITY, MAX_CLAMPED_FLICK_VELOCITY)
                        )
                        available
                    } else {
                        Velocity.Zero
                    }
                }

                override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                    val off = queueAnchoredState.offset
                    if (!off.isNaN() && off > 0.5f) {
                        queueAnchoredState.settle(
                            available.y.coerceIn(-MAX_CLAMPED_FLICK_VELOCITY, MAX_CLAMPED_FLICK_VELOCITY)
                        )
                        return available
                    }
                    return Velocity.Zero
                }
            }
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
                    enabled = effectiveQueueProgress <= 0.02f,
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
                    // Edge-to-edge 2.5dp rounded-cap crimson glowing progress bar on collapsed Mini-Player bottom edge
                    Canvas(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(10.5.dp)
                            .graphicsLayer { alpha = miniControlsAlpha },
                    ) {
                        val strokePx = 2.5.dp.toPx()
                        val halfStroke = strokePx / 2f
                        val lineCenterY = size.height - halfStroke
                        val glowHeightPx = (size.height - strokePx).coerceAtLeast(0f)
                        val clampedProgress = if (isScrubberDraggingState.value) {
                            scrubberDragFractionState.floatValue.coerceIn(0f, 1f)
                        } else {
                            displayedFraction.value.coerceIn(0f, 1f)
                        }
                        val usableWidth = (size.width - strokePx).coerceAtLeast(0f)
                        val endX = halfStroke + usableWidth * clampedProgress

                        drawLine(
                            color = Color.White.copy(alpha = 0.12f),
                            start = Offset(halfStroke, lineCenterY),
                            end = Offset(halfStroke + usableWidth, lineCenterY),
                            strokeWidth = strokePx,
                            cap = StrokeCap.Round,
                        )
                        if (clampedProgress > 0.002f) {
                            if (glowHeightPx > 0.5f) {
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            ThemeTokens.CrimsonAccent.copy(alpha = 0.35f),
                                        ),
                                        startY = 0f,
                                        endY = lineCenterY - halfStroke,
                                    ),
                                    topLeft = Offset(0f, 0f),
                                    size = Size((endX + halfStroke).coerceIn(0f, size.width), glowHeightPx),
                                )
                            }
                            drawLine(
                                color = ThemeTokens.CrimsonAccent,
                                start = Offset(halfStroke, lineCenterY),
                                end = Offset(endX, lineCenterY),
                                strokeWidth = strokePx,
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }
            }

            // Layer 3: Full-Screen Chrome, Morphed Compact Header Controls & Drag-Up Queue Body
            if (fullControlsAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = fullControlsAlpha
                        },
                ) {
                    // Compact Header OLED backdrop + downward drag area when queue is expanded
                    if (q > 0.01f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(compactHeaderBottomY)
                                .background(ThemeTokens.OledBlack.copy(alpha = (q * 0.96f).coerceIn(0f, 1f)))
                                .draggable(
                                    orientation = Orientation.Vertical,
                                    state = queueVerticalDragState,
                                    enabled = q > 0.05f,
                                    onDragStopped = { velocity ->
                                        val clamped = velocity.coerceIn(
                                            -MAX_CLAMPED_FLICK_VELOCITY,
                                            MAX_CLAMPED_FLICK_VELOCITY,
                                        )
                                        scope.launch { queueAnchoredState.settle(clamped) }
                                    },
                                ),
                        )
                    }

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

                    // Lyrics Mode -> Offset Chip (when synced) + Search Lyrics Icon in Top-Right Docked Header
                    if (state.isLyricsExpanded && q < 0.25f) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = topHandleBottomY + 6.dp, end = 20.dp)
                                .graphicsLayer { alpha = (1f - q * 4f).coerceIn(0f, 1f) },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (state.lyrics?.isSynced == true) {
                                val offsetSec = state.activeLyricOffsetMs / 1000f
                                val offsetButtonText = when {
                                    state.activeLyricOffsetMs > 0L -> String.format(Locale.US, "+%.1fs", offsetSec)
                                    state.activeLyricOffsetMs < 0L -> String.format(Locale.US, "%.1fs", offsetSec)
                                    else -> "0.0s"
                                }
                                Text(
                                    text = offsetButtonText,
                                    color = if (showLyricOffsetBar || state.activeLyricOffsetMs != 0L) {
                                        ThemeTokens.CrimsonText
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

                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    showLyricFinderSheet = true
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(ThemeTokens.ElevatedSurface.copy(alpha = 0.88f))
                                    .border(
                                        width = 0.6.dp,
                                        color = Color.White.copy(alpha = 0.16f),
                                        shape = CircleShape,
                                    )
                                    .testTag("lyrics_finder_header_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = "Search or replace lyrics",
                                    tint = ThemeTokens.TextPrimary,
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                        }
                    }

                    // Synced Lyrics Viewport with Smooth Fade + Scale Entry
                    AnimatedVisibility(
                        visible = state.isLyricsExpanded && q < 0.25f,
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
                            )
                            .graphicsLayer { alpha = (1f - q * 4f).coerceIn(0f, 1f) },
                    ) {
                        val activeDragPosMs by remember(effectiveDurationMs) {
                            derivedStateOf {
                                if (isScrubberDraggingState.value) {
                                    (scrubberDragFractionState.floatValue * effectiveDurationMs).roundToLong()
                                } else {
                                    null
                                }
                            }
                        }
                        LyricsView(
                            currentTrackId = activeTrack.id,
                            lyrics = state.lyrics,
                            isLoading = state.isLoadingLyrics,
                            isPlaying = state.isPlaying,
                            positionProvider = { activeDragPosMs ?: currentPositionProvider() },
                            onSeekToLine = { ts ->
                                val safeDur = effectiveDurationMs.coerceAtLeast(1L).toFloat()
                                val targetFrac = (ts.toFloat() / safeDur).coerceIn(0f, 1f)
                                framePosMsState.longValue = ts
                                launchFractionMorph(targetFrac)
                                callbacks.onSeekTo(ts)
                            },
                            dragPositionMs = activeDragPosMs,
                            track = activeTrack,
                            lyricOffsetMs = state.activeLyricOffsetMs,
                            showOffsetControls = showLyricOffsetBar && state.lyrics?.isSynced == true,
                            onAdjustOffset = { deltaMs -> callbacks.adjustLyricOffset(activeTrack.id, deltaMs) },
                            onResetOffset = { callbacks.resetLyricOffset(activeTrack.id) },
                            showLyricFinder = showLyricFinderSheet,
                            onOpenLyricFinder = { showLyricFinderSheet = true },
                            onDismissLyricFinder = { showLyricFinderSheet = false },
                            onLyricsImported = { imported ->
                                callbacks.onLyricsImported(activeTrack.id, imported)
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    // --- Fading-out Now Playing elements (Heart, Shuffle, Repeat, Utilities, Queue Drag Handle) ---
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = fullControlsScale
                                scaleY = fullControlsScale
                            },
                    ) {
                        val fadeOutControlAlpha = (1f - q * 2.5f).coerceIn(0f, 1f)
                        val centerY0 = transportY0 + transportHeight / 2f

                        if (!state.isLyricsExpanded && fadeOutControlAlpha > 0.01f) {
                            Box(
                                modifier = Modifier
                                    .offset(
                                        x = totalWidth - 24.dp - 40.dp,
                                        y = expandedTitleY + 6.dp,
                                    )
                                    .graphicsLayer { alpha = fadeOutControlAlpha * (1f - lyricsFraction) },
                            ) {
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
                        }

                        if (fadeOutControlAlpha > 0.01f) {
                            val repeatActive = state.repeatMode != RepeatModeState.OFF
                            Box(
                                modifier = Modifier
                                    .offset(x = 24.dp, y = centerY0 - 24.dp)
                                    .size(48.dp)
                                    .graphicsLayer { alpha = fadeOutControlAlpha }
                                    .tactilePress { callbacks.onToggleShuffle() }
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
                                    .offset(x = totalWidth - 24.dp - 48.dp, y = centerY0 - 24.dp)
                                    .size(48.dp)
                                    .graphicsLayer { alpha = fadeOutControlAlpha }
                                    .tactilePress { callbacks.onCycleRepeatMode() }
                                    .testTag("full_repeat_button"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (state.repeatMode == RepeatModeState.ONE) {
                                        Icons.Rounded.RepeatOne
                                    } else {
                                        Icons.Rounded.Repeat
                                    },
                                    contentDescription = when (state.repeatMode) {
                                        RepeatModeState.OFF -> "Repeat off"
                                        RepeatModeState.ALL -> "Repeat all"
                                        RepeatModeState.ONE -> "Repeat one"
                                    },
                                    tint = if (repeatActive) ThemeTokens.CrimsonAccent else ThemeTokens.TextSecondary,
                                    modifier = Modifier.size(23.dp),
                                )
                            }

                            // 3 Equal 48dp Icon-Only Utility Touch Targets: [Lyrics] | [Sleep Timer] | [Queue]
                            val sleepActive = state.sleepTimerOption != SleepTimerOption.OFF
                            Row(
                                modifier = Modifier
                                    .offset(x = 24.dp, y = utilitiesY0)
                                    .width((totalWidth - 48.dp).coerceAtLeast(120.dp))
                                    .height(utilitiesHeight)
                                    .graphicsLayer { alpha = fadeOutControlAlpha },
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
                                            .tactilePress {
                                                if (state.isLyricsExpanded) callbacks.onCloseLyrics()
                                                scope.launch {
                                                    queueAnchoredState.animateTo(QueueSheetAnchor.Expanded)
                                                }
                                            }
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

                            // Bottom Queue Pull-Up Handle Pill below Utilities
                            Box(
                                modifier = Modifier
                                    .offset(x = 0.dp, y = queueHandleY0)
                                    .fillMaxWidth()
                                    .height(queueHandleRowHeight)
                                    .graphicsLayer { alpha = fadeOutControlAlpha }
                                    .draggable(
                                        orientation = Orientation.Vertical,
                                        state = queueVerticalDragState,
                                        onDragStopped = { velocity ->
                                            val clamped = velocity.coerceIn(
                                                -MAX_CLAMPED_FLICK_VELOCITY,
                                                MAX_CLAMPED_FLICK_VELOCITY,
                                            )
                                            scope.launch { queueAnchoredState.settle(clamped) }
                                        },
                                    )
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        if (state.isLyricsExpanded) callbacks.onCloseLyrics()
                                        scope.launch {
                                            queueAnchoredState.animateTo(QueueSheetAnchor.Expanded)
                                        }
                                    }
                                    .testTag("queue_drag_handle"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(38.dp)
                                        .height(4.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.30f)),
                                )
                            }
                        }

                        // --- Sliding Queue Body Container (rises smoothly up to compactHeaderBottomY) ---
                        if (q > 0.005f) {
                            val sheetTopY = lerp(totalHeight, compactHeaderBottomY, q)
                            val sheetTopRadius = lerp(24.dp, 0.dp, q)
                            Box(
                                modifier = Modifier
                                    .offset {
                                        IntOffset(0, with(density) { sheetTopY.roundToPx() })
                                    }
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(topStart = sheetTopRadius, topEnd = sheetTopRadius))
                                    .background(ThemeTokens.OledBlack.copy(alpha = (0.98f * q).coerceIn(0f, 1f))),
                            ) {
                                QueueAndModesSheet(
                                    state = state,
                                    callbacks = callbacks,
                                    onDismiss = {
                                        scope.launch {
                                            queueAnchoredState.animateTo(QueueSheetAnchor.Collapsed)
                                        }
                                    },
                                    nestedScrollConnection = queueNestedScroll,
                                    headerDragModifier = Modifier.draggable(
                                        orientation = Orientation.Vertical,
                                        state = queueVerticalDragState,
                                        onDragStopped = { velocity ->
                                            val clamped = velocity.coerceIn(
                                                -MAX_CLAMPED_FLICK_VELOCITY,
                                                MAX_CLAMPED_FLICK_VELOCITY,
                                            )
                                            scope.launch { queueAnchoredState.settle(clamped) }
                                        },
                                    ),
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }

                        // Subtle seam divider below compact header when Queue is open
                        if (q > 0.02f) {
                            HorizontalDivider(
                                modifier = Modifier
                                    .offset(x = 0.dp, y = compactHeaderBottomY)
                                    .graphicsLayer { alpha = q * 0.9f },
                                thickness = ThemeTokens.DividerThickness,
                                color = ThemeTokens.HairlineDivider,
                            )
                        }

                        // --- Continuously Morphing Scrubber & Prev/PlayPause/Next Transport ---
                        val scrubberX = lerp(24.dp, 20.dp, q)
                        val scrubberWidth = (totalWidth - lerp(48.dp, 40.dp, q)).coerceAtLeast(120.dp)
                        val scrubberY = lerp(scrubberY0, compactScrubberTopY, q)

                        Box(
                            modifier = Modifier
                                .offset(x = scrubberX, y = scrubberY)
                                .width(scrubberWidth),
                        ) {
                            FrameSyncedScrubber(
                                durationMs = effectiveDurationMs,
                                framePosMsState = framePosMsState,
                                isDraggingState = isScrubberDraggingState,
                                dragFractionState = scrubberDragFractionState,
                                displayedFraction = displayedFraction,
                                onCancelMorph = { morphJobState.value?.cancel() },
                                onMorphToFraction = ::launchFractionMorph,
                                onSeekTo = callbacks::onSeekTo,
                            )
                        }

                        val usableW0 = (totalWidth - 48.dp).coerceAtLeast(264.dp)
                        val gap0 = (usableW0 - 264.dp) / 4f
                        val prevCenterX0 = 24.dp + 48.dp + gap0 + 24.dp
                        val playCenterX0 = totalWidth / 2f
                        val nextCenterX0 = totalWidth - 24.dp - 48.dp - gap0 - 24.dp

                        val compactCenterY = compactRowTopY + compactCoverSize / 2f
                        val prevCenterX1 = totalWidth - 126.dp
                        val playCenterX1 = totalWidth - 82.dp
                        val nextCenterX1 = totalWidth - 38.dp

                        val prevCenterX = lerp(prevCenterX0, prevCenterX1, q)
                        val playCenterX = lerp(playCenterX0, playCenterX1, q)
                        val nextCenterX = lerp(nextCenterX0, nextCenterX1, q)
                        val transportCenterY = lerp(centerY0, compactCenterY, q)

                        val prevNextBoxSize = lerp(48.dp, 44.dp, q)
                        val prevNextIconSize = lerp(38.dp, 26.dp, q)
                        val playBoxSize = lerp(72.dp, 44.dp, q)
                        val playIconSize = lerp(36.dp, 22.dp, q)

                        Box(
                            modifier = Modifier
                                .offset(
                                    x = prevCenterX - prevNextBoxSize / 2f,
                                    y = transportCenterY - prevNextBoxSize / 2f,
                                )
                                .size(prevNextBoxSize)
                                .tactilePress { callbacks.onSkipPrevious() }
                                .testTag("full_prev_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = "Previous",
                                tint = ThemeTokens.TextPrimary,
                                modifier = Modifier.size(prevNextIconSize),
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
                                .offset(
                                    x = playCenterX - playBoxSize / 2f,
                                    y = transportCenterY - playBoxSize / 2f,
                                )
                                .size(playBoxSize)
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
                                modifier = Modifier.size(playIconSize),
                            )
                        }

                        Box(
                            modifier = Modifier
                                .offset(
                                    x = nextCenterX - prevNextBoxSize / 2f,
                                    y = transportCenterY - prevNextBoxSize / 2f,
                                )
                                .size(prevNextBoxSize)
                                .tactilePress { callbacks.onSkipNext() }
                                .testTag("full_next_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Next",
                                tint = ThemeTokens.TextPrimary,
                                modifier = Modifier.size(prevNextIconSize),
                            )
                        }
                    }
                }
            }

            // Layer 4: Centered Unblurred Foreground Cover Art with Auto-Dim Visualizer, Shadow, Vignette & Double-Tap Heart Burst
            val isHeroDoubleTapEnabled = progress > 0.72f && !state.isLyricsExpanded && q < 0.25f
            var visualizerUserHidden by remember(activeTrack.id) { mutableStateOf(false) }
            var isVisualizerDelayElapsed by remember(activeTrack.id) { mutableStateOf(false) }

            LaunchedEffect(
                activeTrack.id,
                state.isPlaying,
                state.coverVisualizerEnabled,
                visualizerUserHidden,
                state.isLyricsExpanded,
            ) {
                isVisualizerDelayElapsed = false
                if (state.coverVisualizerEnabled &&
                    state.isPlaying &&
                    !visualizerUserHidden &&
                    !state.isLyricsExpanded
                ) {
                    delay(3_500L)
                    isVisualizerDelayElapsed = true
                }
            }

            val showCoverVisualizer = isVisualizerDelayElapsed &&
                state.coverVisualizerEnabled &&
                state.isPlaying &&
                !visualizerUserHidden &&
                isHeroDoubleTapEnabled

            val visualizerOverlayAlpha by animateFloatAsState(
                targetValue = if (showCoverVisualizer) 1f else 0f,
                animationSpec = tween(durationMillis = 600),
                label = "cover_visualizer_overlay_alpha",
            )
            val effectiveVisualizerAlpha = visualizerOverlayAlpha *
                ((progress - 0.55f) / 0.30f).coerceIn(0f, 1f) *
                (1f - lyricsFraction).coerceIn(0f, 1f) *
                (1f - q * 3f).coerceIn(0f, 1f)
            val coverVignetteAlpha = progress *
                (1f - lyricsFraction).coerceIn(0f, 1f) *
                (1f - q * 2.5f).coerceIn(0f, 1f)

            val transitionState = state.trackTransitionState ?: TrackTransitionState(
                track = activeTrack,
                sequenceId = state.trackTransitionSequence,
                direction = state.trackTransitionDirection,
            )

            Box(
                modifier = Modifier
                    .offset(x = coverX + swipeDeltaDp, y = coverY)
                    .size(coverSize)
                    .then(
                        if (progress > 0.25f && !state.isLyricsExpanded && q < 0.7f) {
                            Modifier.shadow(
                                elevation = (24f * progress * (1f - q)).dp,
                                shape = RoundedCornerShape(coverCornerRadius),
                                ambientColor = Color.Black.copy(alpha = 0.55f),
                                spotColor = Color.Black.copy(alpha = 0.65f),
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clip(RoundedCornerShape(coverCornerRadius))
                    .then(
                        if (isHeroDoubleTapEnabled) {
                            Modifier.pointerInput(
                                activeTrack.id,
                                isHeroDoubleTapEnabled,
                                state.coverVisualizerEnabled,
                                state.isPlaying,
                            ) {
                                detectTapGestures(
                                    onTap = {
                                        if (state.coverVisualizerEnabled && state.isPlaying) {
                                            visualizerUserHidden = !visualizerUserHidden
                                        }
                                    },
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

                // Subtle top & bottom dark vignette gradients over Foreground Cover Art
                if (coverVignetteAlpha > 0.01f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = coverVignetteAlpha },
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .height(coverSize * 0.28f)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Black.copy(alpha = 0.28f),
                                            Color.Transparent,
                                        )
                                    )
                                ),
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(coverSize * 0.34f)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            Color.Black.copy(alpha = 0.36f),
                                        )
                                    )
                                ),
                        )
                    }
                }

                // Auto-dimming scrim + centered mirrored audio visualizer after 3.5s continuous play
                if (effectiveVisualizerAlpha > 0.01f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = effectiveVisualizerAlpha },
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.54f)),
                        )
                        CoverArtVisualizer(
                            style = state.visualizerStyle,
                            isActive = showCoverVisualizer,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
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
                    val isTitleInteractive = progress > 0.55f && !state.isLyricsExpanded && q < 0.35f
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
    durationMs: Long,
    framePosMsState: MutableLongState,
    isDraggingState: MutableState<Boolean>,
    dragFractionState: MutableFloatState,
    displayedFraction: Animatable<Float, *>,
    onCancelMorph: () -> Unit,
    onMorphToFraction: (Float) -> Unit,
    onSeekTo: (Long) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    val currentDurationMs by rememberUpdatedState(durationMs.coerceAtLeast(1L))
    val currentOnSeekTo by rememberUpdatedState(onSeekTo)
    val currentOnCancelMorph by rememberUpdatedState(onCancelMorph)
    val currentOnMorphToFraction by rememberUpdatedState(onMorphToFraction)
    val isDragging = isDraggingState.value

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
                .height(48.dp)
                .semantics {
                    val safeDur = currentDurationMs.coerceAtLeast(1L)
                    val semPos = if (isDraggingState.value) {
                        (dragFractionState.floatValue * safeDur).roundToLong()
                    } else {
                        framePosMsState.longValue
                    }
                    val semFrac = if (isDraggingState.value) {
                        dragFractionState.floatValue.coerceIn(0f, 1f)
                    } else {
                        displayedFraction.value.coerceIn(0f, 1f)
                    }
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = semFrac,
                        range = 0f..1f,
                    )
                    stateDescription = "${formatTimestamp(semPos)} of ${formatTimestamp(durationMs)}"
                    setProgress { targetFrac ->
                        val clamped = targetFrac.coerceIn(0f, 1f)
                        val targetMs = (clamped * currentDurationMs.coerceAtLeast(1L)).roundToLong()
                        framePosMsState.longValue = targetMs
                        dragFractionState.floatValue = clamped
                        currentOnMorphToFraction(clamped)
                        currentOnSeekTo(targetMs)
                        true
                    }
                }
                .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var dragFraction = (down.position.x / trackWidthPx).coerceIn(0f, 1f)
                        var didCrossDragSlop = false

                        val dragStart = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
                            didCrossDragSlop = true
                            change.consume()
                            currentOnCancelMorph()
                            dragFraction = (change.position.x / trackWidthPx).coerceIn(0f, 1f)
                            dragFractionState.floatValue = dragFraction
                            isDraggingState.value = true
                            scope.launch { displayedFraction.snapTo(dragFraction) }
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }

                        if (dragStart != null) {
                            horizontalDrag(dragStart.id) { change ->
                                change.consume()
                                dragFraction = (change.position.x / trackWidthPx).coerceIn(0f, 1f)
                                dragFractionState.floatValue = dragFraction
                                scope.launch { displayedFraction.snapTo(dragFraction) }
                            }
                            val targetMs = (dragFraction * currentDurationMs.coerceAtLeast(1L)).roundToLong()
                            framePosMsState.longValue = targetMs
                            dragFractionState.floatValue = dragFraction
                            scope.launch { displayedFraction.snapTo(dragFraction) }
                            isDraggingState.value = false
                            currentOnSeekTo(targetMs)
                        } else if (!didCrossDragSlop) {
                            val upChange = currentEvent.changes.firstOrNull { it.id == down.id }
                            if (upChange != null && !upChange.pressed && !upChange.isConsumed) {
                                val tapFraction = (upChange.position.x / trackWidthPx).coerceIn(0f, 1f)
                                val targetMs = (tapFraction * currentDurationMs.coerceAtLeast(1L)).roundToLong()
                                upChange.consume()
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                framePosMsState.longValue = targetMs
                                dragFractionState.floatValue = tapFraction
                                currentOnMorphToFraction(tapFraction)
                                currentOnSeekTo(targetMs)
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(barHeight),
            ) {
                val progress = if (isDraggingState.value) {
                    dragFractionState.floatValue.coerceIn(0f, 1f)
                } else {
                    displayedFraction.value.coerceIn(0f, 1f)
                }
                val strokePx = size.height
                val halfStroke = strokePx / 2f
                val centerY = size.height / 2f
                val usableWidth = (size.width - strokePx).coerceAtLeast(0f)
                val endX = halfStroke + usableWidth * progress

                drawLine(
                    color = Color.White.copy(alpha = 0.24f),
                    start = Offset(halfStroke, centerY),
                    end = Offset(halfStroke + usableWidth, centerY),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round,
                )
                if (progress > 0.002f) {
                    drawLine(
                        color = Color.White,
                        start = Offset(halfStroke, centerY),
                        end = Offset(endX, centerY),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }

        ScrubberTimestampsRow(
            durationMs = durationMs,
            framePosMsState = framePosMsState,
            isDraggingState = isDraggingState,
            dragFractionState = dragFractionState,
        )
    }
}

@Composable
private fun ScrubberTimestampsRow(
    durationMs: Long,
    framePosMsState: LongState,
    isDraggingState: State<Boolean>,
    dragFractionState: FloatState,
) {
    val safeDur = durationMs.coerceAtLeast(1L)
    val displaySec by remember(safeDur) {
        derivedStateOf {
            val ms = if (isDraggingState.value) {
                (dragFractionState.floatValue * safeDur).roundToLong()
            } else {
                framePosMsState.longValue
            }
            (ms / 1000L).coerceAtLeast(0L)
        }
    }
    val displayPosMs = displaySec * 1000L
    val remainingMs = (durationMs - displayPosMs).coerceAtLeast(0L)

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
        Text(
            text = "-${formatTimestamp(remainingMs)}",
            color = ThemeTokens.TextSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            style = TextStyle(fontFeatureSettings = "tnum"),
        )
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
                    color = if (activeOption != SleepTimerOption.OFF) ThemeTokens.CrimsonText else ThemeTokens.TextSecondary,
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
                        color = if (isSelected) ThemeTokens.CrimsonText else ThemeTokens.TextPrimary,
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
