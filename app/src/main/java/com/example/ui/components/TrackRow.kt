package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRow(
    track: AudioTrack,
    isActive: Boolean,
    isPlaying: Boolean,
    @Suppress("UNUSED_PARAMETER") isFavorite: Boolean,
    showDivider: Boolean,
    onClick: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onToggleFavorite: () -> Unit = {},
    onLongPress: () -> Unit = {},
    isActionSheetOpen: Boolean = false,
    isNew: Boolean = false,
    endPadding: Dp = ThemeTokens.TrackRowEndPaddingForRail,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isHighlighted = isPressed || isActionSheetOpen

    val rowBackgroundColor by animateColorAsState(
        targetValue = if (isHighlighted) ThemeTokens.ElevatedSurface else ThemeTokens.OledBlack,
        animationSpec = tween(durationMillis = 150),
        label = "track_row_bg",
    )
    val rowScale by animateFloatAsState(
        targetValue = if (isPressed) 0.985f else 1.0f,
        animationSpec = ThemeTokens.fluidSpring(),
        label = "track_row_scale",
    )

    val coverAlpha by animateFloatAsState(
        targetValue = if (isActive) 0.55f else 1.0f,
        animationSpec = ThemeTokens.fluidSpring(),
        label = "track_cover_dim",
    )

    val formattedDuration = remember(track.durationMs) {
        formatTrackDuration(track.durationMs)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .testTag("track_row_${track.id}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = rowScale
                    scaleY = rowScale
                }
                .background(rowBackgroundColor)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick,
                    onLongClickLabel = "More options",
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = track.title,
                            color = if (isActive) ThemeTokens.CrimsonText else ThemeTokens.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        AnimatedVisibility(
                            visible = isNew,
                            exit = fadeOut(animationSpec = tween(durationMillis = 450)) +
                                shrinkHorizontally(animationSpec = tween(durationMillis = 350)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(ThemeTokens.CrimsonAccent.copy(alpha = 0.16f))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                                    .testTag("track_new_badge_${track.id}"),
                            ) {
                                Text(
                                    text = "NEW",
                                    color = ThemeTokens.CrimsonText,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.4.sp,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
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
                    color = if (isActive) ThemeTokens.CrimsonText else ThemeTokens.TextSecondary,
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
    val barScales: List<Float> = if (isPlaying) {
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
        listOf(bar1, bar2, bar3)
    } else {
        listOf(0.35f, 0.55f, 0.35f)
    }

    Row(
        modifier = modifier.height(16.dp),
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        barScales.forEach { barScale ->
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
