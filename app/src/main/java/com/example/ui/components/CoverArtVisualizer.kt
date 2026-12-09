package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.example.playback.VisualizerAudioTap
import com.example.ui.state.VisualizerStyle
import com.example.ui.theme.ThemeTokens
import kotlinx.coroutines.isActive
import kotlin.math.pow

/**
 * Centered, vertically symmetric (mirrored top/bottom) 24-band audio visualizer overlay rendered
 * strictly in the Compose Canvas draw phase so 120Hz/144Hz animation incurs zero composable
 * recompositions and stops all frame callbacks immediately when idle/paused.
 */
@Composable
fun CoverArtVisualizer(
    style: VisualizerStyle,
    isActive: Boolean,
    modifier: Modifier = Modifier,
) {
    val rawBands = remember { FloatArray(VisualizerAudioTap.BAND_COUNT) }
    val renderBands = remember { FloatArray(VisualizerAudioTap.BAND_COUNT) }
    val upperPath = remember { Path() }
    val lowerPath = remember { Path() }
    val fillPath = remember { Path() }

    // Mutated strictly at display refresh cadence while active and read ONLY inside Canvas draw lambda.
    var frameClockNanos by remember { mutableLongStateOf(0L) }

    LaunchedEffect(isActive) {
        if (!isActive) {
            renderBands.fill(0f)
            frameClockNanos = 0L
            return@LaunchedEffect
        }
        while (isActive) {
            withFrameNanos { nanos ->
                VisualizerAudioTap.copyBands(rawBands)
                for (i in rawBands.indices) {
                    val target = rawBands[i]
                    val current = renderBands[i]
                    renderBands[i] = if (target > current) {
                        current + (target - current) * 0.44f
                    } else {
                        current + (target - current) * 0.18f
                    }
                }
                frameClockNanos = nanos
            }
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        // Subscribe Canvas draw invalidation to frameClockNanos without recomposing
        @Suppress("UNUSED_VARIABLE")
        val tick = frameClockNanos
        if (size.width <= 1f || size.height <= 1f) return@Canvas

        when (style) {
            VisualizerStyle.BARS -> drawMirroredBars(renderBands)
            VisualizerStyle.WAVE -> drawMirroredWave(renderBands, upperPath, lowerPath, fillPath)
            VisualizerStyle.DOTS -> drawMirroredDots(renderBands)
        }
    }
}

private fun DrawScope.drawMirroredBars(bands: FloatArray) {
    val count = bands.size
    val horizontalPad = size.width * 0.11f
    val usableWidth = (size.width - horizontalPad * 2f).coerceAtLeast(1f)
    val centerY = size.height * 0.50f
    val maxHalfHeight = size.height * 0.34f
    val minHalfHeight = 2.dp.toPx()

    // Subtle crisp center axis line
    drawLine(
        color = Color.White.copy(alpha = 0.22f),
        start = Offset(horizontalPad, centerY),
        end = Offset(horizontalPad + usableWidth, centerY),
        strokeWidth = 1.dp.toPx(),
        cap = StrokeCap.Round,
    )

    val slotWidth = usableWidth / count.toFloat()
    val strokeWidth = (slotWidth * 0.54f).coerceIn(2.5.dp.toPx(), 7.dp.toPx())

    for (i in 0 until count) {
        val amp = bands[i].coerceIn(0f, 1f)
        val halfH = minHalfHeight + maxHalfHeight * amp
        val x = horizontalPad + (i + 0.5f) * slotWidth
        val tint = lerp(
            start = Color.White.copy(alpha = 0.92f),
            stop = ThemeTokens.CrimsonAccent,
            fraction = (amp * 0.85f).coerceIn(0f, 1f),
        )

        drawLine(
            color = tint,
            start = Offset(x, centerY - halfH),
            end = Offset(x, centerY + halfH),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round,
        )

        if (amp > 0.32f) {
            drawLine(
                color = Color.White.copy(alpha = 0.45f),
                start = Offset(x, centerY - halfH * 0.48f),
                end = Offset(x, centerY + halfH * 0.48f),
                strokeWidth = (strokeWidth * 0.45f).coerceAtLeast(1f),
                cap = StrokeCap.Round,
            )
        }
    }
}

private fun DrawScope.drawMirroredWave(
    bands: FloatArray,
    upperPath: Path,
    lowerPath: Path,
    fillPath: Path,
) {
    val count = bands.size
    val horizontalPad = size.width * 0.08f
    val usableWidth = (size.width - horizontalPad * 2f).coerceAtLeast(1f)
    val leftEdge = horizontalPad
    val rightEdge = horizontalPad + usableWidth
    val centerY = size.height * 0.50f
    val maxHalfHeight = size.height * 0.34f
    val minBaseline = 1.5.dp.toPx()

    // Subtle center horizon line
    drawLine(
        color = Color.White.copy(alpha = 0.18f),
        start = Offset(leftEdge, centerY),
        end = Offset(rightEdge, centerY),
        strokeWidth = 1.dp.toPx(),
        cap = StrokeCap.Round,
    )

    upperPath.reset()
    lowerPath.reset()
    fillPath.reset()

    // Total anchor points = count bands + left/right zero-tapered edges
    val totalPoints = count + 2
    fun pointX(idx: Int): Float = leftEdge + usableWidth * (idx.toFloat() / (totalPoints - 1).toFloat())
    fun pointHalfY(idx: Int): Float = when {
        idx == 0 || idx == totalPoints - 1 -> minBaseline
        else -> minBaseline + maxHalfHeight * bands[idx - 1].coerceIn(0f, 1f)
    }

    var prevX = pointX(0)
    var prevUpperY = centerY - pointHalfY(0)
    var prevLowerY = centerY + pointHalfY(0)

    upperPath.moveTo(prevX, prevUpperY)
    lowerPath.moveTo(prevX, prevLowerY)
    fillPath.moveTo(prevX, prevUpperY)

    for (idx in 1 until totalPoints) {
        val x = pointX(idx)
        val halfH = pointHalfY(idx)
        val upperY = centerY - halfH
        val lowerY = centerY + halfH
        val midX = (prevX + x) * 0.5f

        upperPath.cubicTo(midX, prevUpperY, midX, upperY, x, upperY)
        lowerPath.cubicTo(midX, prevLowerY, midX, lowerY, x, lowerY)
        fillPath.cubicTo(midX, prevUpperY, midX, upperY, x, upperY)

        prevX = x
        prevUpperY = upperY
        prevLowerY = lowerY
    }

    // Complete mirrored lower boundary right-to-left inside fillPath
    for (idx in (totalPoints - 2) downTo 0) {
        val x = pointX(idx)
        val halfH = pointHalfY(idx)
        val lowerY = centerY + halfH
        val midX = (prevX + x) * 0.5f
        fillPath.cubicTo(midX, prevLowerY, midX, lowerY, x, lowerY)
        prevX = x
        prevLowerY = lowerY
    }
    fillPath.close()

    drawPath(
        path = fillPath,
        brush = Brush.verticalGradient(
            0.0f to ThemeTokens.CrimsonAccent.copy(alpha = 0.44f),
            0.5f to Color.White.copy(alpha = 0.24f),
            1.0f to ThemeTokens.CrimsonAccent.copy(alpha = 0.44f),
            startY = centerY - maxHalfHeight,
            endY = centerY + maxHalfHeight,
        ),
    )

    val strokeStyle = Stroke(
        width = 2.dp.toPx(),
        cap = StrokeCap.Round,
        join = StrokeJoin.Round,
    )
    drawPath(path = upperPath, color = Color.White.copy(alpha = 0.94f), style = strokeStyle)
    drawPath(path = lowerPath, color = Color.White.copy(alpha = 0.94f), style = strokeStyle)
}

private fun DrawScope.drawMirroredDots(bands: FloatArray) {
    val count = bands.size
    val horizontalPad = size.width * 0.10f
    val usableWidth = (size.width - horizontalPad * 2f).coerceAtLeast(1f)
    val centerY = size.height * 0.50f
    val maxHalfHeight = size.height * 0.35f

    val dotsPerHalf = 7
    val pitchY = maxHalfHeight / dotsPerHalf.toFloat()
    val slotWidth = usableWidth / count.toFloat()
    val maxDotRadius = minOf(slotWidth * 0.28f, pitchY * 0.34f).coerceIn(1.5.dp.toPx(), 4.dp.toPx())

    // Subtle crisp center axis line
    drawLine(
        color = Color.White.copy(alpha = 0.18f),
        start = Offset(horizontalPad, centerY),
        end = Offset(horizontalPad + usableWidth, centerY),
        strokeWidth = 1.dp.toPx(),
        cap = StrokeCap.Round,
    )

    for (i in 0 until count) {
        val amp = bands[i].coerceIn(0f, 1f)
        val x = horizontalPad + (i + 0.5f) * slotWidth
        val litSteps = amp * dotsPerHalf.toFloat()

        for (step in 0 until dotsPerHalf) {
            val strength = (litSteps - step).coerceIn(0f, 1f)
            if (step > 0 && strength <= 0.04f) break

            val rowFactor = if (step == 0) maxOf(0.42f, strength) else strength
            val radius = maxDotRadius * (0.48f + 0.52f * rowFactor)
            val offsetY = (step + 0.65f) * pitchY

            val baseColor = lerp(
                start = Color.White,
                stop = ThemeTokens.CrimsonAccent,
                fraction = (step.toFloat() / (dotsPerHalf - 1).coerceAtLeast(1)).pow(1.1f),
            )
            val dotColor = baseColor.copy(alpha = (0.35f + 0.60f * rowFactor).coerceIn(0f, 0.95f))

            drawCircle(
                color = dotColor,
                radius = radius,
                center = Offset(x, centerY - offsetY),
            )
            drawCircle(
                color = dotColor,
                radius = radius,
                center = Offset(x, centerY + offsetY),
            )
        }
    }
}
