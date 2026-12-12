package com.example.ui.components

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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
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
import androidx.compose.ui.graphics.Shadow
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
    Peek,
    Expanded,
}

private enum class ActiveDragTarget {
    UNDECIDED,
    PLAYER,
    QUEUE,
}

@Stable
class PlayerSheetBackController internal constructor() {
    var hasActiveOverlay by mutableStateOf(false)
        internal set
    internal var handleBack: () -> Boolean = { false }

    fun onBackPressed(): Boolean = handleBack()

    internal fun clear() {
        hasActiveOverlay = false
        handleBack = { false }
    }
}

@Composable
fun rememberPlayerSheetBackController(): PlayerSheetBackController = remember {
    PlayerSheetBackController()
}

private const val SILKY_MORPH_DAMPING = 0.90f
private const val SILKY_MORPH_STIFFNESS = 75f

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MorphingPlayerSheet(
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    positionProvider: () -> Long,
    @Suppress("UNUSED_PARAMETER") backdrop: PrismalBackdrop? = null,
    onExpandProgressChanged: (Float) -> Unit = {},
    backController: PlayerSheetBackController? = null,
    modifier: Modifier = Modifier,
) {
    val activeTrack = state.currentTrack ?: return
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val latestOnProgress by rememberUpdatedState(onExpandProgressChanged)
    val maxFlickVelocityPx = with(density) { 1800.dp.toPx() }

    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showAudioSpecPopover by remember { mutableStateOf(false) }
    var showEditMetadataSheet by remember { mutableStateOf(false) }
    var showLyricOffsetBar by remember { mutableStateOf(false) }
    var showLyricFinderSheet by remember { mutableStateOf(false) }

    var titleHeartBurstTrigger by remember { mutableIntStateOf(0) }

    val decaySpec = rememberSplineBasedDecay<Float>()
    val silkyMorphSpring: SpringSpec<Float> = remember {
        spring(
            dampingRatio = SILKY_MORPH_DAMPING,
            stiffness = SILKY_MORPH_STIFFNESS,
        )
    }
    val queueMorphSpring: SpringSpec<Float> = remember {
        spring(
            dampingRatio = 0.88f,
            stiffness = 220f,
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
            positionalThreshold = { totalDistance: Float -> totalDistance * 0.35f },
            velocityThreshold = { with(density) { 380.dp.toPx() } },
            snapAnimationSpec = queueMorphSpring,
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

        // Compact Top Mini-Header Coordinates (pExpand = 1f when Queue is Expanded)
        val compactRowTopY = topHandleBottomY + 10.dp
        val compactCoverSize = 52.dp
        val compactCoverX = 20.dp
        val compactCoverY = compactRowTopY
        val compactCoverRadius = 10.dp
        val expandedSheetTopY = compactRowTopY + compactCoverSize + 12.dp

        // Peek Split-View Coordinates (YouTube Music style, pPeek = 1f, pExpand = 0f)
        val minPeekSheetTopY = (topHandleBottomY + 216.dp).coerceAtMost(totalHeight * 0.62f)
        val maxPeekSheetTopY = (totalHeight - 240.dp).coerceAtLeast(minPeekSheetTopY)
        val peekSheetTopY = (totalHeight * 0.51f).coerceIn(minPeekSheetTopY, maxPeekSheetTopY)
        val peekTransportHeight = 54.dp
        val peekTransportY = peekSheetTopY - 10.dp - peekTransportHeight
        val peekScrubberY = peekTransportY - 4.dp - scrubberHeight
        val peekTitleY = peekScrubberY - 8.dp - expandedTitleRowHeight

        val collapsedQueueOffsetPx = with(density) {
            (totalHeight - expandedSheetTopY).toPx().coerceAtLeast(2f)
        }
        val peekQueueOffsetPx = with(density) {
            (peekSheetTopY - expandedSheetTopY).toPx().coerceIn(1f, collapsedQueueOffsetPx - 1f)
        }

        LaunchedEffect(dragRangePx) {
            anchoredState.updateAnchors(
                DraggableAnchors {
                    PlayerSheetState.Collapsed at dragRangePx
                    PlayerSheetState.Expanded at 0f
                }
            )
        }

        LaunchedEffect(collapsedQueueOffsetPx, peekQueueOffsetPx) {
            queueAnchoredState.updateAnchors(
                DraggableAnchors {
                    QueueSheetAnchor.Collapsed at collapsedQueueOffsetPx
                    QueueSheetAnchor.Peek at peekQueueOffsetPx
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
        val peekSpanPx = (collapsedQueueOffsetPx - peekQueueOffsetPx).coerceAtLeast(1f)
        val expandSpanPx = peekQueueOffsetPx.coerceAtLeast(1f)
        val rawPeekProgress = if (rawQueueOffset.isNaN()) {
            if (queueAnchoredState.currentValue == QueueSheetAnchor.Collapsed) 0f else 1f
        } else {
            ((collapsedQueueOffsetPx - rawQueueOffset) / peekSpanPx).coerceIn(0f, 1f)
        }
        val rawExpandProgress = if (rawQueueOffset.isNaN()) {
            if (queueAnchoredState.currentValue == QueueSheetAnchor.Expanded) 1f else 0f
        } else {
            ((peekQueueOffsetPx - rawQueueOffset) / expandSpanPx).coerceIn(0f, 1f)
        }
        val playerExpandGate = ((progress - 0.65f) / 0.35f).coerceIn(0f, 1f)
        val pPeek = rawPeekProgress * playerExpandGate
        val pExpand = rawExpandProgress * playerExpandGate
        val effectiveQueueProgress = pPeek
        val q = effectiveQueueProgress

        val sheetTopY = if (pExpand > 0.001f) {
            lerp(peekSheetTopY, expandedSheetTopY, pExpand)
        } else {
            lerp(totalHeight, peekSheetTopY, pPeek)
        }

        LaunchedEffect(progress) {
            if (progress < 0.25f && queueAnchoredState.currentValue != QueueSheetAnchor.Collapsed) {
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

        val hasOpenModal = showEditMetadataSheet ||
            showAudioSpecPopover ||
            showSleepTimerSheet ||
            showLyricFinderSheet
        val isQueueOverlayActive = effectiveQueueProgress > 0.05f ||
            queueAnchoredState.targetValue != QueueSheetAnchor.Collapsed
        val isPlayerOverlayActive = progress > 0.05f &&
            anchoredState.targetValue != PlayerSheetState.Collapsed
        val currentHasActiveOverlay =
            hasOpenModal || isQueueOverlayActive || state.isLyricsExpanded || isPlayerOverlayActive

        DisposableEffect(backController) {
            onDispose { backController?.clear() }
        }

        SideEffect {
            backController?.let { controller ->
                if (controller.hasActiveOverlay != currentHasActiveOverlay) {
                    controller.hasActiveOverlay = currentHasActiveOverlay
                }
                controller.handleBack = {
                    when {
                        showEditMetadataSheet -> {
                            showEditMetadataSheet = false
                            true
                        }
                        showAudioSpecPopover -> {
                            showAudioSpecPopover = false
                            true
                        }
                        showSleepTimerSheet -> {
                            showSleepTimerSheet = false
                            true
                        }
                        showLyricFinderSheet -> {
                            showLyricFinderSheet = false
                            true
                        }
                        isQueueOverlayActive -> {
                            scope.launch {
                                queueAnchoredState.animateTo(QueueSheetAnchor.Collapsed)
                            }
                            true
                        }
                        state.isLyricsExpanded -> {
                            callbacks.onCloseLyrics()
                            true
                        }
                        isPlayerOverlayActive -> {
                            scope.launch {
                                anchoredState.animateTo(PlayerSheetState.Collapsed)
                            }
                            true
                        }
                        else -> false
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

        // --- Cover Art Interpolated Coordinates (Mini -> Hero/Lyrics -> Peek -> Expanded) ---
        val heroOrLyricsCoverSize = lerp(heroTargetSize, lyricsCoverSize, lyricsFraction)
        val heroOrLyricsCoverX = lerp(heroTargetX, lyricsCoverX, lyricsFraction)
        val heroOrLyricsCoverY = lerp(heroTargetY, lyricsCoverY, lyricsFraction)
        val heroOrLyricsCoverRadius = lerp(18.dp, 8.dp, lyricsFraction)

        val peekCoverWidth = totalWidth
        val peekCoverHeight = peekSheetTopY + 20.dp
        val peekCoverX = 0.dp
        val peekCoverY = 0.dp
        val peekCoverRadius = 0.dp

        val expandedCoverWidth = lerp(lerp(heroOrLyricsCoverSize, peekCoverWidth, pPeek), compactCoverSize, pExpand)
        val expandedCoverHeight = lerp(lerp(heroOrLyricsCoverSize, peekCoverHeight, pPeek), compactCoverSize, pExpand)
        val expandedCoverX = lerp(lerp(heroOrLyricsCoverX, peekCoverX, pPeek), compactCoverX, pExpand)
        val expandedCoverY = lerp(lerp(heroOrLyricsCoverY, peekCoverY, pPeek), compactCoverY, pExpand)
        val expandedCoverRadius = lerp(lerp(heroOrLyricsCoverRadius, peekCoverRadius, pPeek), compactCoverRadius, pExpand)

        val miniCoverSize = 48.dp
        val miniCoverX = 16.dp
        val miniCoverY = (ThemeTokens.MiniPlayerHeight - miniCoverSize) / 2f
        val coverWidth = lerp(miniCoverSize, expandedCoverWidth, progress)
        val coverHeight = lerp(miniCoverSize, expandedCoverHeight, progress)
        val coverX = lerp(miniCoverX, expandedCoverX, progress)
        val coverY = lerp(miniCoverY, expandedCoverY, progress)
        val coverCornerRadius = lerp(8.dp, expandedCoverRadius, progress)

        // --- Title & Artist/Album Interpolated Coordinates ---
        val miniTitleX = miniCoverX + miniCoverSize + 12.dp // 76.dp
        val miniTitleY = (ThemeTokens.MiniPlayerHeight - 42.dp) / 2f
        val miniTitleWidth = (totalWidth - miniTitleX - 110.dp).coerceAtLeast(96.dp)

        val heroTitleX = 24.dp
        val heroTitleWidth = (totalWidth - 48.dp - 40.dp - 16.dp).coerceAtLeast(140.dp)
        val lyricsTitleX = lyricsCoverX + lyricsCoverSize + 12.dp
        val lyricsTitleY = topHandleBottomY + 8.dp
        val lyricsRightReserve = if (state.lyrics?.isSynced == true) 112.dp else 56.dp
        val lyricsTitleWidth = (totalWidth - lyricsTitleX - 24.dp - lyricsRightReserve).coerceAtLeast(100.dp)

        val peekTitleX = 20.dp
        val peekTitleWidth = (totalWidth - 40.dp - 44.dp - 8.dp).coerceAtLeast(140.dp)

        val compactTitleX = compactCoverX + compactCoverSize + 12.dp
        val compactTitleY = compactRowTopY + 4.dp
        val compactTitleWidth = (totalWidth - compactTitleX - 116.dp).coerceAtLeast(100.dp)

        val heroOrLyricsTitleX = lerp(heroTitleX, lyricsTitleX, lyricsFraction)
        val heroOrLyricsTitleY = lerp(expandedTitleY, lyricsTitleY, lyricsFraction)
        val heroOrLyricsTitleWidth = lerp(heroTitleWidth, lyricsTitleWidth, lyricsFraction)
        val heroOrLyricsTitleHeight = lerp(expandedTitleRowHeight, 44.dp, lyricsFraction)

        val expandedFinalTitleX = lerp(lerp(heroOrLyricsTitleX, peekTitleX, pPeek), compactTitleX, pExpand)
        val expandedFinalTitleY = lerp(lerp(heroOrLyricsTitleY, peekTitleY, pPeek), compactTitleY, pExpand)
        val expandedFinalTitleWidth = lerp(lerp(heroOrLyricsTitleWidth, peekTitleWidth, pPeek), compactTitleWidth, pExpand)
        val expandedFinalTitleBoxHeight = lerp(lerp(heroOrLyricsTitleHeight, expandedTitleRowHeight, pPeek), 44.dp, pExpand)

        val titleX = lerp(miniTitleX, expandedFinalTitleX, progress)
        val titleY = lerp(miniTitleY, expandedFinalTitleY, progress)
        val titleWidth = lerp(miniTitleWidth, expandedFinalTitleWidth, progress)
        val titleBoxHeight = lerp(42.dp, expandedFinalTitleBoxHeight, progress)

        val titleFontSp = lerpFloat(
            14.5f,
            lerpFloat(lerpFloat(lerpFloat(22f, 16f, lyricsFraction), 19f, pPeek), 15.5f, pExpand),
            progress,
        )
        val subtitleFontSp = lerpFloat(
            12f,
            lerpFloat(lerpFloat(lerpFloat(16f, 13f, lyricsFraction), 13.5f, pPeek), 12.5f, pExpand),
            progress,
        )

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

        var activeDragTarget by remember { mutableStateOf(ActiveDragTarget.UNDECIDED) }
        var initialAccumulatedDelta by remember { mutableFloatStateOf(0f) }

        val unifiedVerticalDragState = rememberDraggableState { delta ->
            when (activeDragTarget) {
                ActiveDragTarget.PLAYER -> {
                    anchoredState.dispatchRawDelta(delta)
                }
                ActiveDragTarget.QUEUE -> {
                    if (state.isLyricsExpanded && delta < -0.5f) {
                        callbacks.onCloseLyrics()
                    }
                    queueAnchoredState.dispatchRawDelta(delta)
                }
                ActiveDragTarget.UNDECIDED -> {
                    initialAccumulatedDelta += delta
                    if (initialAccumulatedDelta < -1.5f) {
                        activeDragTarget = ActiveDragTarget.QUEUE
                        if (state.isLyricsExpanded) {
                            callbacks.onCloseLyrics()
                        }
                        queueAnchoredState.dispatchRawDelta(initialAccumulatedDelta)
                    } else if (initialAccumulatedDelta > 1.5f) {
                        activeDragTarget = ActiveDragTarget.PLAYER
                        anchoredState.dispatchRawDelta(initialAccumulatedDelta)
                    }
                }
            }
        }
        val queueVerticalDragState = rememberDraggableState { delta ->
            queueAnchoredState.dispatchRawDelta(delta)
        }
        val queueNestedScroll = remember(queueAnchoredState, collapsedQueueOffsetPx, peekQueueOffsetPx, maxFlickVelocityPx) {
            var didDragSheetInScroll = false
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    val deltaY = available.y
                    val off = queueAnchoredState.offset
                    if (deltaY >= 0f || off.isNaN()) return Offset.Zero

                    return if (queueAnchoredState.currentValue == QueueSheetAnchor.Peek) {
                        if (off <= peekQueueOffsetPx + 0.5f) {
                            // At Peek anchor, let LazyColumn scroll upward freely through queue items.
                            Offset.Zero
                        } else {
                            // Pulled below Peek during this drag; return smoothly back to Peek only.
                            didDragSheetInScroll = true
                            val clampedDelta = maxOf(deltaY, peekQueueOffsetPx - off)
                            val consumed = queueAnchoredState.dispatchRawDelta(clampedDelta)
                            Offset(0f, consumed)
                        }
                    } else if (off > 0.5f) {
                        didDragSheetInScroll = true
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
                    val off = queueAnchoredState.offset
                    return if (deltaY > 0f && !off.isNaN() && off < collapsedQueueOffsetPx - 0.5f) {
                        didDragSheetInScroll = true
                        val handled = queueAnchoredState.dispatchRawDelta(deltaY)
                        Offset(0f, handled)
                    } else {
                        Offset.Zero
                    }
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    val off = queueAnchoredState.offset
                    val isBetweenAnchors = !off.isNaN() &&
                        off > 0.5f &&
                        off < collapsedQueueOffsetPx - 0.5f &&
                        abs(off - peekQueueOffsetPx) > 1.5f
                    return if (didDragSheetInScroll || isBetweenAnchors) {
                        didDragSheetInScroll = false
                        queueAnchoredState.settle(
                            available.y.coerceIn(-maxFlickVelocityPx, maxFlickVelocityPx)
                        )
                        available
                    } else {
                        Velocity.Zero
                    }
                }

                override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                    val off = queueAnchoredState.offset
                    val isBetweenAnchors = !off.isNaN() &&
                        off > 0.5f &&
                        off < collapsedQueueOffsetPx - 0.5f &&
                        abs(off - peekQueueOffsetPx) > 1.5f
                    if (didDragSheetInScroll || isBetweenAnchors) {
                        didDragSheetInScroll = false
                        queueAnchoredState.settle(
                            available.y.coerceIn(-maxFlickVelocityPx, maxFlickVelocityPx)
                        )
                        return available
                    }
                    didDragSheetInScroll = false
                    return Velocity.Zero
                }
            }
        }

        val miniExpandClickInteraction = remember { MutableInteractionSource() }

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
                    state = unifiedVerticalDragState,
                    onDragStarted = {
                        val playerOff = anchoredState.offset
                        val queueOff = queueAnchoredState.offset
                        val isQueueCurrentlyOpen = !queueOff.isNaN() && queueOff < collapsedQueueOffsetPx - 0.5f
                        initialAccumulatedDelta = 0f
                        activeDragTarget = when {
                            !playerOff.isNaN() && playerOff > 2f -> ActiveDragTarget.PLAYER
                            isQueueCurrentlyOpen -> ActiveDragTarget.QUEUE
                            else -> ActiveDragTarget.UNDECIDED
                        }
                    },
                    onDragStopped = { velocity ->
                        val clampedVelocity = velocity.coerceIn(
                            -maxFlickVelocityPx,
                            maxFlickVelocityPx,
                        )
                        val settledTarget = activeDragTarget
                        activeDragTarget = ActiveDragTarget.UNDECIDED
                        initialAccumulatedDelta = 0f
                        scope.launch {
                            when (settledTarget) {
                                ActiveDragTarget.QUEUE -> queueAnchoredState.settle(clampedVelocity)
                                ActiveDragTarget.PLAYER -> anchoredState.settle(clampedVelocity)
                                ActiveDragTarget.UNDECIDED -> {
                                    val playerOff = anchoredState.offset
                                    val queueOff = queueAnchoredState.offset
                                    when {
                                        !playerOff.isNaN() && playerOff > 0.5f && playerOff < dragRangePx - 0.5f -> {
                                            anchoredState.settle(clampedVelocity)
                                        }
                                        !queueOff.isNaN() && queueOff < collapsedQueueOffsetPx - 0.5f -> {
                                            queueAnchoredState.settle(clampedVelocity)
                                        }
                                    }
                                }
                            }
                        }
                    },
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
                .testTag(if (progress > 0.5f) "full_player_screen" else "mini_player_bar")
                .then(
                    if (progress < 0.1f) {
                        Modifier.clickable(
                            interactionSource = miniExpandClickInteraction,
                            indication = null,
                        ) {
                            scope.launch {
                                anchoredState.animateTo(PlayerSheetState.Expanded)
                            }
                        }
                    } else {
                        Modifier
                    }
                ),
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

            // Layer 3: Foreground Cover Art (Mini -> Hero -> Edge-to-Edge Peek -> Compact Expanded)
            val isHeroTapEnabled = progress > 0.72f && !state.isLyricsExpanded && pPeek < 0.25f
            var visualizerUserHidden by remember(activeTrack.id) { mutableStateOf(false) }
            var isVisualizerDelayElapsed by remember(activeTrack.id) { mutableStateOf(false) }

            LaunchedEffect(
                activeTrack.id,
                state.isPlaying,
                state.coverVisualizerEnabled,
                state.isLyricsExpanded,
            ) {
                isVisualizerDelayElapsed = false
                if (state.coverVisualizerEnabled &&
                    state.isPlaying &&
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
                isHeroTapEnabled

            val visualizerOverlayAlpha by animateFloatAsState(
                targetValue = if (showCoverVisualizer) 1f else 0f,
                animationSpec = tween(durationMillis = 600),
                label = "cover_visualizer_overlay_alpha",
            )
            val effectiveVisualizerAlpha = visualizerOverlayAlpha *
                ((progress - 0.55f) / 0.30f).coerceIn(0f, 1f) *
                (1f - lyricsFraction).coerceIn(0f, 1f) *
                (1f - pPeek * 3f).coerceIn(0f, 1f)
            val coverVignetteAlpha = progress *
                (1f - lyricsFraction).coerceIn(0f, 1f) *
                (1f - pExpand * 2.5f).coerceIn(0f, 1f)

            val transitionState = state.trackTransitionState ?: TrackTransitionState(
                track = activeTrack,
                sequenceId = state.trackTransitionSequence,
                direction = state.trackTransitionDirection,
            )

            Box(
                modifier = Modifier
                    .offset(x = coverX + swipeDeltaDp, y = coverY)
                    .size(width = coverWidth, height = coverHeight)
                    .then(
                        if (progress > 0.25f && !state.isLyricsExpanded && pPeek < 0.7f) {
                            Modifier.shadow(
                                elevation = (24f * progress * (1f - pPeek)).dp,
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
                        if (isHeroTapEnabled) {
                            Modifier
                                .pointerInput(
                                    activeTrack.id,
                                    isHeroTapEnabled,
                                    state.coverVisualizerEnabled,
                                    state.isPlaying,
                                ) {
                                    detectTapGestures(
                                        onTap = {
                                            if (state.coverVisualizerEnabled && state.isPlaying) {
                                                if (!isVisualizerDelayElapsed) {
                                                    isVisualizerDelayElapsed = true
                                                    visualizerUserHidden = false
                                                } else {
                                                    visualizerUserHidden = !visualizerUserHidden
                                                }
                                            }
                                        },
                                    )
                                }
                                .testTag("player_hero_cover_art")
                        } else if (progress > 0.85f && pExpand > 0.5f) {
                            Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                scope.launch {
                                    queueAnchoredState.animateTo(QueueSheetAnchor.Collapsed)
                                }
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
                        displaySize = minOf(coverWidth, coverHeight),
                        cornerRadius = coverCornerRadius,
                    )
                }

                // Subtle Hero vignette -> extended high-contrast readability scrim behind Peek title/scrubber/transport
                if (coverVignetteAlpha > 0.01f) {
                    val topVignetteAlpha = lerpFloat(0.28f, 0.52f, pPeek)
                    val bottomVignetteAlpha = lerpFloat(0.40f, 0.94f, pPeek)
                    val bottomVignetteFrac = lerpFloat(0.36f, 0.84f, pPeek)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = coverVignetteAlpha },
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .height(coverHeight * 0.28f)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Black.copy(alpha = topVignetteAlpha),
                                            Color.Transparent,
                                        )
                                    )
                                ),
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(coverHeight * bottomVignetteFrac)
                                .background(
                                    Brush.verticalGradient(
                                        0.00f to Color.Transparent,
                                        0.38f to Color.Black.copy(alpha = bottomVignetteAlpha * 0.45f),
                                        0.68f to Color.Black.copy(alpha = bottomVignetteAlpha * 0.82f),
                                        1.00f to Color.Black.copy(alpha = bottomVignetteAlpha),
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
            }

            // Layer 4: Full-Screen Lyrics, Now Playing Chrome, Scrubber & Prev Transport
            if (fullControlsAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = fullControlsAlpha
                        },
                ) {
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

                    // --- Fading-out Now Playing elements (Shuffle, Repeat, Utilities, Queue Drag Handle) ---
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = fullControlsScale
                                scaleY = fullControlsScale
                            },
                    ) {
                        val fadeOutControlAlpha = (1f - pPeek * 2.4f).coerceIn(0f, 1f)
                        val centerY0 = transportY0 + transportHeight / 2f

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

                            // 3 Bottom Utility Slots: [Lyrics] | [Queue songs text pill] | [Sleep Timer]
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
                                    modifier = Modifier.weight(1.25f),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.10f))
                                            .border(
                                                width = 0.6.dp,
                                                color = Color.White.copy(alpha = 0.16f),
                                                shape = CircleShape,
                                            )
                                            .tactilePress {
                                                if (state.isLyricsExpanded) callbacks.onCloseLyrics()
                                                scope.launch {
                                                    queueAnchoredState.animateTo(QueueSheetAnchor.Peek)
                                                }
                                            }
                                            .padding(horizontal = 16.dp, vertical = 10.dp)
                                            .testTag("queue_trigger_button"),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "Queue songs",
                                            color = ThemeTokens.TextPrimary.copy(alpha = 0.92f),
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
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
                                                -maxFlickVelocityPx,
                                                maxFlickVelocityPx,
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
                                            queueAnchoredState.animateTo(QueueSheetAnchor.Peek)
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
                    }

                    // Favorite Heart (visible in Hero & Peek, fades out cleanly into Expanded)
                    val heartAlpha = (1f - lyricsFraction).coerceIn(0f, 1f) * (1f - pExpand * 2.5f).coerceIn(0f, 1f)
                    if (!state.isLyricsExpanded && heartAlpha > 0.01f) {
                        val heartX = lerp(totalWidth - 24.dp - 40.dp, totalWidth - 20.dp - 40.dp, pPeek)
                        val heartY = lerp(expandedTitleY + 6.dp, peekTitleY + 6.dp, pPeek)
                        Box(
                            modifier = Modifier
                                .offset(x = heartX, y = heartY)
                                .graphicsLayer { alpha = heartAlpha },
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

                    // --- Morphing Scrubber (visible in Hero, Lyrics, and Peek; fades smoothly into Expanded) ---
                    val scrubberAlpha = (1f - pExpand * 2.5f).coerceIn(0f, 1f)
                    val scrubberX = lerp(24.dp, 20.dp, pPeek)
                    val scrubberWidth = (totalWidth - lerp(48.dp, 40.dp, pPeek)).coerceAtLeast(120.dp)
                    val scrubberY = lerp(scrubberY0, peekScrubberY, pPeek) - (20.dp * pExpand)
                    if (scrubberAlpha > 0.02f) {
                        Box(
                            modifier = Modifier
                                .offset(x = scrubberX, y = scrubberY)
                                .width(scrubberWidth)
                                .graphicsLayer { alpha = scrubberAlpha },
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
                    }

                    // Previous button (visible in Hero & Peek; fades out cleanly into Expanded compact header)
                    val centerY0 = transportY0 + transportHeight / 2f
                    val usableW0 = (totalWidth - 48.dp).coerceAtLeast(264.dp)
                    val gap0 = (usableW0 - 264.dp) / 4f
                    val prevCenterX0 = 24.dp + 48.dp + gap0 + 24.dp
                    val peekCenterY = peekTransportY + peekTransportHeight / 2f
                    val peekPrevCenterX = totalWidth / 2f - 78.dp
                    val prevCenterX = lerp(prevCenterX0, peekPrevCenterX, pPeek)
                    val prevCenterY = lerp(centerY0, peekCenterY, pPeek) - (18.dp * pExpand)
                    val prevAlpha = (1f - pExpand * 2.5f).coerceIn(0f, 1f)
                    val prevBoxSize = lerp(48.dp, 44.dp, pPeek)
                    val prevIconSize = lerp(38.dp, 30.dp, pPeek)

                    if (prevAlpha > 0.02f) {
                        Box(
                            modifier = Modifier
                                .offset(
                                    x = prevCenterX - prevBoxSize / 2f,
                                    y = prevCenterY - prevBoxSize / 2f,
                                )
                                .size(prevBoxSize)
                                .graphicsLayer { alpha = prevAlpha }
                                .tactilePress { callbacks.onSkipPrevious() }
                                .testTag("full_prev_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = "Previous",
                                tint = ThemeTokens.TextPrimary,
                                modifier = Modifier.size(prevIconSize),
                            )
                        }
                    }

                    // Layer 5: Sliding 3-State Queue Body Container (distinct gray surface)
                    if (q > 0.005f) {
                        val visibleSheetHeight = (totalHeight - sheetTopY).coerceAtLeast(0.dp)
                        val sheetTopRadius = lerp(24.dp, 18.dp, pExpand)
                        val queueContainerAlpha = (pPeek / 0.22f).coerceIn(0f, 1f)

                        Box(
                            modifier = Modifier
                                .offset {
                                    IntOffset(0, with(density) { sheetTopY.roundToPx() })
                                }
                                .fillMaxWidth()
                                .height(visibleSheetHeight)
                                .graphicsLayer { alpha = queueContainerAlpha }
                                .clip(RoundedCornerShape(topStart = sheetTopRadius, topEnd = sheetTopRadius))
                                .background(ThemeTokens.ElevatedSurface)
                                .border(
                                    width = 0.6.dp,
                                    color = Color.White.copy(alpha = 0.12f),
                                    shape = RoundedCornerShape(topStart = sheetTopRadius, topEnd = sheetTopRadius),
                                ),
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
                                            -maxFlickVelocityPx,
                                            maxFlickVelocityPx,
                                        )
                                        scope.launch { queueAnchoredState.settle(clamped) }
                                    },
                                ),
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }

                    // Layer 6A: Continuously Morphing Play/Pause & Next Transport (Hero -> Peek -> Expanded Compact Header)
                    val playCenterX0 = totalWidth / 2f
                    val nextCenterX0 = totalWidth - 24.dp - 48.dp - gap0 - 24.dp
                    val peekPlayCenterX = totalWidth / 2f
                    val peekNextCenterX = totalWidth / 2f + 78.dp
                    val compactCenterY = compactRowTopY + compactCoverSize / 2f
                    val compactPlayCenterX = totalWidth - 78.dp
                    val compactNextCenterX = totalWidth - 34.dp

                    val playCenterX = lerp(lerp(playCenterX0, peekPlayCenterX, pPeek), compactPlayCenterX, pExpand)
                    val nextCenterX = lerp(lerp(nextCenterX0, peekNextCenterX, pPeek), compactNextCenterX, pExpand)
                    val transportCenterY = lerp(lerp(centerY0, peekCenterY, pPeek), compactCenterY, pExpand)

                    val playBoxSize = lerp(lerp(72.dp, 56.dp, pPeek), 44.dp, pExpand)
                    val playIconSize = lerp(lerp(36.dp, 28.dp, pPeek), 22.dp, pExpand)
                    val nextBoxSize = lerp(48.dp, 44.dp, pPeek)
                    val nextIconSize = lerp(lerp(38.dp, 30.dp, pPeek), 24.dp, pExpand)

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
                                x = nextCenterX - nextBoxSize / 2f,
                                y = transportCenterY - nextBoxSize / 2f,
                            )
                            .size(nextBoxSize)
                            .tactilePress { callbacks.onSkipNext() }
                            .testTag("full_next_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Next",
                            tint = ThemeTokens.TextPrimary,
                            modifier = Modifier.size(nextIconSize),
                        )
                    }

                    // Top Drag-Handle Pill (32dp x 4dp, 8dp below statusBarsPadding)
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
                }
            }

            // Layer 6B: SINGLE Shared Title & Interactive Artist / Album Block with Sequential Fade
            val peekShadowWeight = (progress * (0.20f + 0.80f * pPeek) * (1f - pExpand)).coerceIn(0f, 1f)
            val titleTextShadow = if (peekShadowWeight > 0.05f) {
                Shadow(
                    color = Color.Black.copy(alpha = 0.82f * peekShadowWeight),
                    offset = Offset(0f, with(density) { 1.5.dp.toPx() }),
                    blurRadius = with(density) { 6.dp.toPx() },
                )
            } else {
                null
            }
            val subtitleTextShadow = if (peekShadowWeight > 0.05f) {
                Shadow(
                    color = Color.Black.copy(alpha = 0.78f * peekShadowWeight),
                    offset = Offset(0f, with(density) { 1.dp.toPx() }),
                    blurRadius = with(density) { 5.dp.toPx() },
                )
            } else {
                null
            }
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
                    val isTitleInteractive = progress > 0.55f && !state.isLyricsExpanded && pExpand < 0.35f
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(if (isTitleInteractive) 4.dp else 2.dp),
                    ) {
                        Text(
                            text = renderedTrack.title,
                            color = ThemeTokens.TextPrimary,
                            fontSize = titleFontSp.sp,
                            lineHeight = if (isTitleInteractive) 24.sp else 18.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(shadow = titleTextShadow),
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
                            val peekArtistAlpha = lerpFloat(0f, 0.92f, pPeek)
                            val artistColor = if (pPeek > 0.05f) {
                                Color.White.copy(alpha = lerpFloat(0.70f, 0.92f, pPeek).coerceAtLeast(peekArtistAlpha))
                            } else {
                                ThemeTokens.TextSecondary
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = renderedTrack.artist,
                                    color = artistColor,
                                    fontSize = subtitleFontSp.sp,
                                    fontWeight = FontWeight.Medium,
                                    style = TextStyle(shadow = subtitleTextShadow),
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
                                        color = artistColor.copy(alpha = 0.78f),
                                        fontSize = subtitleFontSp.sp,
                                        fontWeight = FontWeight.Medium,
                                        style = TextStyle(shadow = subtitleTextShadow),
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = renderedTrack.album,
                                        color = artistColor,
                                        fontSize = subtitleFontSp.sp,
                                        fontWeight = FontWeight.Medium,
                                        style = TextStyle(shadow = subtitleTextShadow),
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
                                style = TextStyle(shadow = subtitleTextShadow),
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
