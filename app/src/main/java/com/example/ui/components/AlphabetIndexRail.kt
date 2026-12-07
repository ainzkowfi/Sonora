package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AudioTrack
import com.example.ui.theme.ThemeTokens
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val INDEX_LETTERS = listOf('#') + ('A'..'Z').toList()

@JvmName("AlphabetIndexRailForTracks")
@Composable
fun AlphabetIndexRail(
    tracks: List<AudioTrack>,
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    val letters = remember(tracks) { tracks.map { it.indexLetter } }
    AlphabetIndexRail(
        itemIndexLetters = letters,
        listState = listState,
        modifier = modifier,
    )
}

@Composable
fun AlphabetIndexRail(
    itemIndexLetters: List<Char>,
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    if (itemIndexLetters.isEmpty()) return

    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    val letterToIndex = remember(itemIndexLetters) {
        buildMap {
            itemIndexLetters.forEachIndexed { index, letter ->
                if (!containsKey(letter)) {
                    put(letter, index)
                }
            }
        }
    }

    var railHeightPx by remember { mutableIntStateOf(1) }
    var isDragging by remember { mutableStateOf(false) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var activeLetter by remember { mutableStateOf<Char?>(null) }

    val bubbleAlpha by animateFloatAsState(
        targetValue = if (isDragging && activeLetter != null) 1f else 0f,
        animationSpec = ThemeTokens.fluidSpring(),
        label = "index_bubble_alpha",
    )
    val bubbleScale by animateFloatAsState(
        targetValue = if (isDragging && activeLetter != null) 1f else 0.72f,
        animationSpec = ThemeTokens.fluidSpring(),
        label = "index_bubble_scale",
    )

    fun handlePointerPosition(yPx: Float) {
        val clampedY = yPx.coerceIn(0f, railHeightPx.toFloat().coerceAtLeast(1f))
        dragY = clampedY
        val fraction = (clampedY / railHeightPx.toFloat().coerceAtLeast(1f)).coerceIn(0f, 0.9999f)
        val letterIdx = (fraction * INDEX_LETTERS.size).toInt().coerceIn(0, INDEX_LETTERS.lastIndex)
        val chosen = INDEX_LETTERS[letterIdx]

        if (chosen != activeLetter) {
            activeLetter = chosen
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            val targetIndex = findClosestLetterIndex(chosen, letterToIndex, itemIndexLetters.size)
            if (targetIndex >= 0) {
                scope.launch {
                    listState.scrollToItem(targetIndex)
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxHeight()
            .testTag("alphabet_index_rail"),
        contentAlignment = Alignment.CenterEnd,
    ) {
        val bubbleHalfPx = with(density) { 26.dp.toPx() }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset {
                    IntOffset(
                        x = with(density) { (-38).dp.roundToPx() },
                        y = (dragY - bubbleHalfPx).roundToInt()
                            .coerceIn(0, (railHeightPx - bubbleHalfPx * 2).toInt().coerceAtLeast(0)),
                    )
                }
                .graphicsLayer {
                    alpha = bubbleAlpha
                    scaleX = bubbleScale
                    scaleY = bubbleScale
                }
                .size(52.dp)
                .clip(CircleShape)
                .background(ThemeTokens.ElevatedSurface.copy(alpha = 0.92f))
                .border(0.75.dp, ThemeTokens.GlassBorderHighlight, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = activeLetter?.toString().orEmpty(),
                color = ThemeTokens.CrimsonAccent,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        Column(
            modifier = Modifier
                .width(24.dp)
                .fillMaxHeight()
                .padding(vertical = 6.dp)
                .onSizeChanged { railHeightPx = it.height.coerceAtLeast(1) }
                .pointerInput(itemIndexLetters) {
                    detectTapGestures { offset ->
                        isDragging = true
                        handlePointerPosition(offset.y)
                        isDragging = false
                        activeLetter = null
                    }
                }
                .pointerInput(itemIndexLetters) {
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            handlePointerPosition(offset.y)
                        },
                        onVerticalDrag = { change, _ ->
                            change.consume()
                            handlePointerPosition(change.position.y)
                        },
                        onDragEnd = {
                            isDragging = false
                            activeLetter = null
                        },
                        onDragCancel = {
                            isDragging = false
                            activeLetter = null
                        },
                    )
                },
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            INDEX_LETTERS.forEach { letter ->
                val isSelected = isDragging && activeLetter == letter
                Text(
                    text = letter.toString(),
                    color = if (isSelected) ThemeTokens.CrimsonAccent else ThemeTokens.TextSecondary,
                    fontSize = 10.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    lineHeight = 11.sp,
                )
            }
        }
    }
}

private fun findClosestLetterIndex(
    letter: Char,
    letterToIndex: Map<Char, Int>,
    itemCount: Int,
): Int {
    letterToIndex[letter]?.let { return it }
    val pos = INDEX_LETTERS.indexOf(letter)
    for (i in pos until INDEX_LETTERS.size) {
        letterToIndex[INDEX_LETTERS[i]]?.let { return it }
    }
    for (i in pos downTo 0) {
        letterToIndex[INDEX_LETTERS[i]]?.let { return it }
    }
    return if (itemCount > 0) 0 else -1
}
