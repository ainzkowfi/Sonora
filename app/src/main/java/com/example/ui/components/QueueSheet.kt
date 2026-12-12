package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.AudioTrack
import com.example.ui.state.PlayerCallbacks
import com.example.ui.state.PlayerUiState
import com.example.ui.state.RepeatModeState
import com.example.ui.theme.ThemeTokens

private enum class QueueFilter(val label: String) {
    ALL("All"),
    UP_NEXT("Up Next"),
    LIKED("Liked"),
}

@Composable
fun QueueAndModesSheet(
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    onDismiss: () -> Unit,
    nestedScrollConnection: NestedScrollConnection? = null,
    headerDragModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val defaultItemHeightPx = with(density) { 62.dp.toPx() }
    var measuredItemHeightPx by remember { mutableFloatStateOf(defaultItemHeightPx) }
    var draggingIndex by remember { mutableIntStateOf(-1) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var selectedFilter by remember { mutableStateOf(QueueFilter.ALL) }

    val latestQueue by rememberUpdatedState(state.queue)
    val lazyListState = rememberLazyListState()

    LaunchedEffect(selectedFilter) {
        if (selectedFilter == QueueFilter.ALL) {
            val targetIdx = state.currentQueueIndex
            if (targetIdx in state.queue.indices) {
                lazyListState.scrollToItem(targetIdx)
            }
        } else {
            lazyListState.scrollToItem(0)
        }
    }

    // Occurrence-based stable keys so dragging any item never cancels pointerInput mid-drag
    val stableQueueKeys = remember(state.queue) {
        val counts = HashMap<Long, Int>(state.queue.size)
        state.queue.map { track ->
            val occ = counts.getOrDefault(track.id, 0)
            counts[track.id] = occ + 1
            "${track.id}#$occ"
        }
    }

    val displayedEntries = remember(state.queue, state.currentQueueIndex, state.favoriteTrackIds, selectedFilter) {
        when (selectedFilter) {
            QueueFilter.ALL -> state.queue.mapIndexed { idx, track -> IndexedValue(idx, track) }
            QueueFilter.UP_NEXT -> state.queue.mapIndexedNotNull { idx, track ->
                if (idx > state.currentQueueIndex) IndexedValue(idx, track) else null
            }
            QueueFilter.LIKED -> state.queue.mapIndexedNotNull { idx, track ->
                if (track.id in state.favoriteTrackIds) IndexedValue(idx, track) else null
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .testTag("queue_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(headerDragModifier)
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.28f)),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Playing Queue",
                        color = ThemeTokens.TextPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    if (state.queue.isNotEmpty()) {
                        val remainingCount = (state.queue.size - (state.currentQueueIndex + 1)).coerceAtLeast(0)
                        val subtitle = when (selectedFilter) {
                            QueueFilter.ALL -> if (remainingCount > 0) "$remainingCount upcoming • ${state.queue.size} total" else "${state.queue.size} in queue"
                            QueueFilter.UP_NEXT -> "${displayedEntries.size} up next"
                            QueueFilter.LIKED -> "${displayedEntries.size} liked in queue"
                        }
                        Text(
                            text = subtitle,
                            color = ThemeTokens.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                }

                // Compact Shuffle & Repeat controls directly accessible inside the Queue view
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val shuffleActive = state.shuffleEnabled
                    val repeatActive = state.repeatMode != RepeatModeState.OFF
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(
                                if (shuffleActive) ThemeTokens.CrimsonAccent.copy(alpha = 0.18f)
                                else ThemeTokens.ElevatedSurfaceSecondary
                            )
                            .border(
                                width = 0.6.dp,
                                color = if (shuffleActive) ThemeTokens.CrimsonAccent.copy(alpha = 0.6f)
                                else Color.White.copy(alpha = 0.10f),
                                shape = CircleShape,
                            )
                            .tactilePress { callbacks.onToggleShuffle() }
                            .testTag("queue_shuffle_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (shuffleActive) ThemeTokens.CrimsonAccent else ThemeTokens.TextSecondary,
                            modifier = Modifier.size(19.dp),
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(
                                if (repeatActive) ThemeTokens.CrimsonAccent.copy(alpha = 0.18f)
                                else ThemeTokens.ElevatedSurfaceSecondary
                            )
                            .border(
                                width = 0.6.dp,
                                color = if (repeatActive) ThemeTokens.CrimsonAccent.copy(alpha = 0.6f)
                                else Color.White.copy(alpha = 0.10f),
                                shape = CircleShape,
                            )
                            .tactilePress { callbacks.onCycleRepeatMode() }
                            .testTag("queue_repeat_button"),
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
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }

            // Queue Filter Chips (All / Up Next / Liked)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                QueueFilter.entries.forEach { filter ->
                    val selected = selectedFilter == filter
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (selected) ThemeTokens.CrimsonAccent.copy(alpha = 0.22f)
                                else ThemeTokens.ElevatedSurfaceSecondary
                            )
                            .border(
                                width = 0.6.dp,
                                color = if (selected) ThemeTokens.CrimsonAccent.copy(alpha = 0.65f)
                                else Color.White.copy(alpha = 0.10f),
                                shape = RoundedCornerShape(16.dp),
                            )
                            .tactilePress {
                                draggingIndex = -1
                                dragOffsetY = 0f
                                selectedFilter = filter
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("queue_filter_${filter.name.lowercase()}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = filter.label,
                            color = if (selected) ThemeTokens.CrimsonText else ThemeTokens.TextSecondary,
                            fontSize = 12.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = ThemeTokens.HairlineDivider, thickness = ThemeTokens.DividerThickness)

        if (displayedEntries.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = when (selectedFilter) {
                        QueueFilter.ALL -> "Queue is empty"
                        QueueFilter.UP_NEXT -> "No upcoming tracks left in queue"
                        QueueFilter.LIKED -> "No liked songs in the current queue"
                    },
                    color = ThemeTokens.TextSecondary,
                    fontSize = 14.sp,
                )
            }
        } else {
            val allowReorder = selectedFilter == QueueFilter.ALL
            val listModifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .let { base ->
                    if (nestedScrollConnection != null) base.nestedScroll(nestedScrollConnection) else base
                }

            LazyColumn(
                state = lazyListState,
                modifier = listModifier,
                contentPadding = PaddingValues(top = 6.dp, bottom = 20.dp),
            ) {
                items(
                    items = displayedEntries,
                    key = { entry -> stableQueueKeys.getOrElse(entry.index) { "${entry.value.id}_${entry.index}" } },
                ) { entry ->
                    val index = entry.index
                    val track = entry.value
                    val isCurrent = index == state.currentQueueIndex
                    val isDragging = allowReorder && draggingIndex == index
                    val currentIdxSnapshot by rememberUpdatedState(index)
                    val stableKey = stableQueueKeys.getOrElse(index) { "${track.id}_$index" }
                    val liftedElevationPx = with(density) { 12.dp.toPx() }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (isDragging) {
                                    Modifier.zIndex(2f)
                                } else {
                                    Modifier.animateItem()
                                }
                            )
                            .onSizeChanged { size ->
                                if (size.height > 0) {
                                    measuredItemHeightPx = size.height.toFloat()
                                }
                            }
                            .graphicsLayer {
                                translationY = if (isDragging) dragOffsetY else 0f
                                val scale = if (isDragging) 1.025f else 1f
                                scaleX = scale
                                scaleY = scale
                                shadowElevation = if (isDragging) liftedElevationPx else 0f
                            }
                            .background(
                                if (isDragging) ThemeTokens.ElevatedSurfaceSecondary else Color.Transparent,
                                shape = RoundedCornerShape(12.dp),
                            )
                            .clickable {
                                callbacks.onPlayQueueIndex(index)
                                onDismiss()
                            }
                            .padding(start = 20.dp, end = if (allowReorder) 8.dp else 20.dp, top = 10.dp, bottom = 10.dp),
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
                                color = if (isCurrent) ThemeTokens.CrimsonText else ThemeTokens.TextPrimary,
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
                            Box(modifier = Modifier.padding(end = 4.dp)) {
                                AnimatedEqualizerBars(isPlaying = state.isPlaying)
                            }
                        }

                        if (allowReorder) {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .semantics { contentDescription = "Reorder ${track.title}" }
                                    .pointerInput(stableKey) {
                                        detectDragGestures(
                                            onDragStart = {
                                                draggingIndex = currentIdxSnapshot
                                                dragOffsetY = 0f
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                val curIdx = if (draggingIndex >= 0) draggingIndex else currentIdxSnapshot
                                                val maxIdx = latestQueue.lastIndex
                                                if (curIdx !in 0..maxIdx) return@detectDragGestures

                                                dragOffsetY += dragAmount.y
                                                val stepPx = measuredItemHeightPx.coerceAtLeast(48f)

                                                if (dragOffsetY > stepPx * 0.55f && curIdx < maxIdx) {
                                                    val targetIdx = curIdx + 1
                                                    callbacks.moveQueueItem(curIdx, targetIdx)
                                                    draggingIndex = targetIdx
                                                    dragOffsetY -= stepPx
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                } else if (dragOffsetY < -stepPx * 0.55f && curIdx > 0) {
                                                    val targetIdx = curIdx - 1
                                                    callbacks.moveQueueItem(curIdx, targetIdx)
                                                    draggingIndex = targetIdx
                                                    dragOffsetY += stepPx
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                }
                                            },
                                            onDragEnd = {
                                                draggingIndex = -1
                                                dragOffsetY = 0f
                                            },
                                            onDragCancel = {
                                                draggingIndex = -1
                                                dragOffsetY = 0f
                                            },
                                        )
                                    }
                                    .testTag("queue_drag_handle_${track.id}"),
                                contentAlignment = Alignment.Center,
                            ) {
                                TwoLineDragHandle(
                                    color = if (isDragging) ThemeTokens.CrimsonAccent else ThemeTokens.TextSecondary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TwoLineDragHandle(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(width = 20.dp, height = 14.dp)) {
        val strokePx = 2.2.dp.toPx()
        val topY = size.height * 0.30f
        val bottomY = size.height * 0.70f
        drawLine(
            color = color,
            start = Offset(0f, topY),
            end = Offset(size.width, topY),
            strokeWidth = strokePx,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(0f, bottomY),
            end = Offset(size.width, bottomY),
            strokeWidth = strokePx,
            cap = StrokeCap.Round,
        )
    }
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
