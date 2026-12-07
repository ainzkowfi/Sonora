package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.LyricLine
import com.example.data.LyricsContent
import com.example.ui.theme.ThemeTokens
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun LyricsView(
    lyrics: LyricsContent?,
    isLoading: Boolean,
    isPlaying: Boolean,
    durationMs: Long,
    positionProvider: () -> Long,
    onSeekToLine: (Long) -> Unit,
    lyricOffsetMs: Long = 0L,
    onAdjustOffset: (Long) -> Unit = {},
    onResetOffset: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    var framePositionMs by remember { mutableLongStateOf(positionProvider()) }

    // 120Hz / 144Hz display-synced lyric clock
    LaunchedEffect(lyrics, isPlaying) {
        if (lyrics == null || !lyrics.isSynced) {
            framePositionMs = positionProvider()
            return@LaunchedEffect
        }
        while (true) {
            withFrameNanos {
                framePositionMs = positionProvider()
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("lyrics_view"),
        contentAlignment = Alignment.Center,
    ) {
        val viewportHeight = maxHeight
        val viewportHeightPx = with(density) { viewportHeight.toPx() }.coerceAtLeast(1f)
        val focalTopOffsetPx = (viewportHeightPx * 0.28f).roundToInt()

        when {
            isLoading -> {
                Text(
                    text = "Loading lyrics...",
                    color = ThemeTokens.TextSecondary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            lyrics == null || lyrics.lines.isEmpty() -> {
                Column(
                    modifier = Modifier.padding(horizontal = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lyrics,
                        contentDescription = null,
                        tint = ThemeTokens.TextSecondary.copy(alpha = 0.65f),
                        modifier = Modifier.size(40.dp),
                    )
                    Text(
                        text = "No Lyrics Available",
                        color = ThemeTokens.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "Add a matching .lrc sidecar file or embed LYRICS tags to view synced lyrics.",
                        color = ThemeTokens.TextSecondary,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            lyrics.isSynced -> {
                val effectivePositionMs = (framePositionMs + lyricOffsetMs).coerceAtLeast(0L)
                val activeIndex = findActiveLyricIndex(lyrics.lines, effectivePositionMs)

                // Scroll active lyric line to the upper-third focal point (~28% from top)
                LaunchedEffect(activeIndex, focalTopOffsetPx) {
                    if (activeIndex >= 0 && !listState.isScrollInProgress) {
                        listState.animateScrollToItem(
                            index = activeIndex,
                            scrollOffset = -focalTopOffsetPx,
                        )
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                            .drawWithContent {
                                drawContent()
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        0.00f to Color.Transparent,
                                        0.24f to Color.Black,
                                        0.85f to Color.Black,
                                        1.00f to Color.Transparent,
                                    ),
                                    blendMode = BlendMode.DstIn,
                                )
                            },
                        contentPadding = PaddingValues(
                            start = 24.dp,
                            end = 24.dp,
                            top = viewportHeight * 0.28f,
                            bottom = viewportHeight * 0.60f,
                        ),
                        verticalArrangement = Arrangement.spacedBy(22.dp),
                    ) {
                        itemsIndexed(
                            items = lyrics.lines,
                            key = { index, line -> "${index}_${line.timestampMs}" },
                        ) { index, line ->
                            val isPast = activeIndex >= 0 && index < activeIndex
                            val isActive = index == activeIndex
                            val lineStartMs = line.timestampMs ?: 0L
                            val lineEndMs = lyrics.lines.getOrNull(index + 1)?.timestampMs
                                ?: durationMs.takeIf { it > lineStartMs }
                                ?: (lineStartMs + 4_000L)
                            val lineDurationMs = (lineEndMs - lineStartMs).coerceAtLeast(300L)
                            val lineProgress = if (isActive) {
                                ((effectivePositionMs - lineStartMs).toFloat() / lineDurationMs.toFloat())
                                    .coerceIn(0f, 1f)
                            } else {
                                0f
                            }

                            SyncedLyricLineItem(
                                text = line.text,
                                isActive = isActive,
                                isPast = isPast,
                                lineProgress = lineProgress,
                                onClick = {
                                    line.timestampMs?.let { ts ->
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSeekToLine((ts - lyricOffsetMs).coerceAtLeast(0L))
                                    }
                                },
                            )
                        }
                    }

                    LyricSyncOffsetPill(
                        offsetMs = lyricOffsetMs,
                        onAdjustOffset = { delta ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onAdjustOffset(delta)
                        },
                        onResetOffset = {
                            if (lyricOffsetMs != 0L) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onResetOffset()
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 12.dp, bottom = 10.dp),
                    )
                }
            }

            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0.00f to Color.Transparent,
                                    0.12f to Color.Black,
                                    0.85f to Color.Black,
                                    1.00f to Color.Transparent,
                                ),
                                blendMode = BlendMode.DstIn,
                            )
                        },
                    contentPadding = PaddingValues(
                        start = 24.dp,
                        end = 24.dp,
                        top = 28.dp,
                        bottom = 80.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    itemsIndexed(
                        items = lyrics.lines,
                        key = { index, _ -> index },
                    ) { _, line ->
                        Text(
                            text = line.text,
                            color = ThemeTokens.TextPrimary.copy(alpha = 0.88f),
                            fontSize = 21.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 29.sp,
                            textAlign = TextAlign.Start,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    item { Spacer(modifier = Modifier.height(24.dp)) }
                }
            }
        }
    }
}

@Composable
private fun SyncedLyricLineItem(
    text: String,
    isActive: Boolean,
    isPast: Boolean,
    lineProgress: Float,
    onClick: () -> Unit,
) {
    // Pre-measure at final 26.sp Bold size and animate only GPU scale/alpha with TransformOrigin(0f, 0.5f)
    // so text never re-wraps or jitters at 120Hz.
    val targetScale = when {
        isActive -> 1.0f
        isPast -> 0.86f
        else -> 0.90f
    }
    val targetAlpha = when {
        isActive -> 1.0f
        isPast -> 0.15f
        else -> 0.45f
    }

    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = ThemeTokens.fluidSpring(),
        label = "lyric_line_scale",
    )
    val alpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = ThemeTokens.fluidSpring(),
        label = "lyric_line_alpha",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .graphicsLayer {
                transformOrigin = TransformOrigin(0f, 0.5f)
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = text,
            color = ThemeTokens.TextPrimary,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 34.sp,
            textAlign = TextAlign.Start,
            modifier = Modifier.fillMaxWidth(),
        )

        if (isActive) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.32f)
                    .height(2.5.dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .drawBehind {
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.18f),
                            cornerRadius = CornerRadius(4f, 4f),
                        )
                        drawRoundRect(
                            color = ThemeTokens.CrimsonAccent,
                            size = Size(size.width * lineProgress, size.height),
                            cornerRadius = CornerRadius(4f, 4f),
                        )
                    },
            )
        }
    }
}

@Composable
private fun LyricSyncOffsetPill(
    offsetMs: Long,
    onAdjustOffset: (Long) -> Unit,
    onResetOffset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val offsetSec = offsetMs / 1000f
    val label = when {
        offsetMs > 0L -> String.format(Locale.US, "+%.1fs", offsetSec)
        offsetMs < 0L -> String.format(Locale.US, "%.1fs", offsetSec)
        else -> "0.0s"
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color.Black.copy(alpha = 0.56f))
            .border(
                width = 0.6.dp,
                color = Color.White.copy(alpha = 0.16f),
                shape = RoundedCornerShape(18.dp),
            )
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .testTag("lyric_sync_offset_pill"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "-0.1s",
            color = ThemeTokens.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            style = TextStyle(fontFeatureSettings = "tnum"),
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .tactilePress { onAdjustOffset(-100L) }
                .padding(horizontal = 10.dp, vertical = 7.dp)
                .testTag("lyric_offset_minus"),
        )

        Text(
            text = label,
            color = if (offsetMs != 0L) ThemeTokens.CrimsonAccent else ThemeTokens.TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            style = TextStyle(fontFeatureSettings = "tnum"),
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onResetOffset,
                )
                .padding(horizontal = 8.dp, vertical = 7.dp)
                .testTag("lyric_offset_reset"),
        )

        Text(
            text = "+0.1s",
            color = ThemeTokens.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            style = TextStyle(fontFeatureSettings = "tnum"),
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .tactilePress { onAdjustOffset(100L) }
                .padding(horizontal = 10.dp, vertical = 7.dp)
                .testTag("lyric_offset_plus"),
        )
    }
}

private fun findActiveLyricIndex(lines: List<LyricLine>, positionMs: Long): Int {
    var active = -1
    for (i in lines.indices) {
        val ts = lines[i].timestampMs ?: continue
        if (ts <= positionMs) {
            active = i
        } else {
            break
        }
    }
    return active
}
