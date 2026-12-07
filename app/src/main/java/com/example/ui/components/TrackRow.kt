package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.data.AudioTrack
import com.example.ui.theme.ThemeTokens
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRow(
    track: AudioTrack,
    isActive: Boolean,
    isPlaying: Boolean,
    isFavorite: Boolean,
    showDivider: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onLongPress: () -> Unit = {},
    endPadding: Dp = ThemeTokens.TrackRowEndPaddingForRail,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val swipeThresholdPx = with(density) { 72.dp.toPx() }
    val maxSwipePx = with(density) { 108.dp.toPx() }
    val swipeOffsetX = remember(track.id) { Animatable(0f) }
    var thresholdHapticFired by remember(track.id) { mutableStateOf(false) }

    val coverAlpha by animateFloatAsState(
        targetValue = if (isActive) 0.55f else 1.0f,
        animationSpec = ThemeTokens.fluidSpring(),
        label = "track_cover_dim",
    )

    val formattedDuration = remember(track.durationMs) {
        formatTrackDuration(track.durationMs)
    }

    val dragState = rememberDraggableState { delta ->
        val rawNext = swipeOffsetX.value + delta
        // Subtle resistance past the 72.dp threshold
        val dampedDelta = if (abs(rawNext) > swipeThresholdPx) delta * 0.45f else delta
        val clamped = (swipeOffsetX.value + dampedDelta).coerceIn(-maxSwipePx, maxSwipePx)
        if (!thresholdHapticFired && abs(clamped) >= swipeThresholdPx) {
            thresholdHapticFired = true
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        } else if (thresholdHapticFired && abs(clamped) < swipeThresholdPx * 0.85f) {
            thresholdHapticFired = false
        }
        scope.launch {
            swipeOffsetX.snapTo(clamped)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .draggable(
                state = dragState,
                orientation = Orientation.Horizontal,
                onDragStarted = { thresholdHapticFired = false },
                onDragStopped = {
                    val triggered = abs(swipeOffsetX.value) >= swipeThresholdPx
                    if (triggered) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onToggleFavorite()
                    }
                    thresholdHapticFired = false
                    scope.launch {
                        swipeOffsetX.animateTo(0f, ThemeTokens.fluidSpring())
                    }
                },
            )
            .testTag("track_row_${track.id}"),
    ) {
        // Swipe-to-Favorite crimson backdrop revealed only while pulling
        val currentOffset = swipeOffsetX.value
        if (abs(currentOffset) > 0.5f) {
            val pullFraction = (abs(currentOffset) / swipeThresholdPx).coerceIn(0f, 1f)
            val willToggle = abs(currentOffset) >= swipeThresholdPx
            val displayFilledHeart = if (willToggle) !isFavorite else isFavorite
            val heartScale = 0.72f + (0.50f * pullFraction)

            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(ThemeTokens.CrimsonAccent)
                    .padding(horizontal = 24.dp),
                contentAlignment = if (currentOffset >= 0f) {
                    Alignment.CenterStart
                } else {
                    Alignment.CenterEnd
                },
            ) {
                Icon(
                    imageVector = if (displayFilledHeart) {
                        Icons.Filled.Favorite
                    } else {
                        Icons.Outlined.FavoriteBorder
                    },
                    contentDescription = if (isFavorite) "Remove favorite" else "Add favorite",
                    tint = ThemeTokens.TextPrimary,
                    modifier = Modifier
                        .size(24.dp)
                        .graphicsLayer {
                            scaleX = heartScale
                            scaleY = heartScale
                            alpha = (0.35f + 0.65f * pullFraction).coerceIn(0f, 1f)
                        },
                )
            }
        }

        // Foreground track row sliding smoothly with spring physics
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = currentOffset }
                .background(ThemeTokens.OledBlack)
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongPress()
                    },
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = ThemeTokens.ScreenHorizontalPadding,
                        end = endPadding,
                        top = 9.dp,
                        bottom = 9.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(ThemeTokens.ThumbSize)
                        .clip(RoundedCornerShape(ThemeTokens.ThumbCornerRadius))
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
                        contentDescription = "${track.album} artwork",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = coverAlpha },
                        error = {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(ThemeTokens.ElevatedSurface)
                                    .graphicsLayer { alpha = coverAlpha },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = ThemeTokens.TextSecondary,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        },
                    )

                    if (isActive) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.32f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            AnimatedEqualizerBars(isPlaying = isPlaying)
                        }
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = track.title,
                        color = if (isActive) ThemeTokens.CrimsonAccent else ThemeTokens.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${track.artist} • ${track.album}",
                        color = ThemeTokens.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Text(
                    text = formattedDuration,
                    color = if (isActive) ThemeTokens.CrimsonAccent else ThemeTokens.TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    modifier = Modifier.testTag("track_duration_${track.id}"),
                )
            }

            if (showDivider) {
                HorizontalDivider(
                    modifier = Modifier.padding(
                        start = ThemeTokens.DividerIndent,
                        end = endPadding,
                    ),
                    thickness = ThemeTokens.DividerThickness,
                    color = ThemeTokens.HairlineDivider,
                )
            }
        }
    }
}

@Composable
fun AnimatedEqualizerBars(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "eq_bars")
    val bar1 by transition.animateFloat(
        initialValue = 0.28f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 360, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "eq_bar_1",
    )
    val bar2 by transition.animateFloat(
        initialValue = 0.95f,
        targetValue = 0.30f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 440, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "eq_bar_2",
    )
    val bar3 by transition.animateFloat(
        initialValue = 0.42f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 310, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "eq_bar_3",
    )

    val restingScale = 0.35f
    val s1 = if (isPlaying) bar1 else restingScale
    val s2 = if (isPlaying) bar2 else 0.55f
    val s3 = if (isPlaying) bar3 else restingScale

    Row(
        modifier = modifier.height(16.dp),
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        listOf(s1, s2, s3).forEach { barScale ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(16.dp)
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0.5f, 1.0f)
                        scaleY = barScale
                    }
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(ThemeTokens.CrimsonAccent),
            )
        }
    }
}

private fun formatTrackDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}
