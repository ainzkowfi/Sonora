package com.example.ui.components

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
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

@Composable
fun QueueAndModesSheet(
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val defaultItemHeightPx = with(density) { 62.dp.toPx() }
    var measuredItemHeightPx by remember { mutableFloatStateOf(defaultItemHeightPx) }
    var draggingIndex by remember { mutableIntStateOf(-1) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    val latestQueue by rememberUpdatedState(state.queue)
    val latestCurrentIdx by rememberUpdatedState(state.currentQueueIndex)

    // Occurrence-based stable keys so dragging an upcoming item never cancels pointerInput mid-drag
    val stableQueueKeys = remember(state.queue) {
        val counts = HashMap<Long, Int>(state.queue.size)
        state.queue.map { track ->
            val occ = counts.getOrDefault(track.id, 0)
            counts[track.id] = occ + 1
            "${track.id}#$occ"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 16.dp)
            .testTag("queue_sheet"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = "Playing Next",
                    color = ThemeTokens.TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                )
                if (state.queue.isNotEmpty()) {
                    val remainingCount = (state.queue.size - (state.currentQueueIndex + 1)).coerceAtLeast(0)
                    Text(
                        text = if (remainingCount > 0) "$remainingCount upcoming" else "${state.queue.size} in queue",
                        color = ThemeTokens.TextSecondary,
                        fontSize = 12.sp,
                    )
                }
            }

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
                .height(380.dp),
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            itemsIndexed(
                items = state.queue,
                key = { idx, _ -> stableQueueKeys[idx] },
            ) { index, track ->
                val isCurrent = index == state.currentQueueIndex
                val isUpcoming = index > state.currentQueueIndex
                val isDragging = draggingIndex == index
                val currentIdxSnapshot by rememberUpdatedState(index)
                val stableKey = stableQueueKeys[index]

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
                            val scale = if (isDragging) 1.02f else 1f
                            scaleX = scale
                            scaleY = scale
                        }
                        .background(
                            if (isDragging) ThemeTokens.ElevatedSurfaceSecondary else Color.Transparent
                        )
                        .clickable {
                            callbacks.onPlayQueueIndex(index)
                            onDismiss()
                        }
                        .padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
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
                        Box(modifier = Modifier.padding(end = 12.dp)) {
                            AnimatedEqualizerBars(isPlaying = state.isPlaying)
                        }
                    } else if (isUpcoming) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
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
                                            val minUpcoming = (latestCurrentIdx + 1).coerceAtLeast(0)
                                            val maxIdx = latestQueue.lastIndex
                                            if (curIdx !in minUpcoming..maxIdx) return@detectDragGestures

                                            dragOffsetY += dragAmount.y
                                            val stepPx = measuredItemHeightPx.coerceAtLeast(48f)

                                            if (dragOffsetY > stepPx * 0.55f && curIdx < maxIdx) {
                                                val targetIdx = curIdx + 1
                                                callbacks.moveQueueItem(curIdx, targetIdx)
                                                draggingIndex = targetIdx
                                                dragOffsetY -= stepPx
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            } else if (dragOffsetY < -stepPx * 0.55f && curIdx > minUpcoming) {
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
                            Icon(
                                imageVector = Icons.Rounded.DragHandle,
                                contentDescription = "Reorder ${track.title}",
                                tint = if (isDragging) ThemeTokens.CrimsonAccent else ThemeTokens.TextSecondary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(12.dp))
                    }
                }
            }
        }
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
