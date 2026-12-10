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
import kotlin.math.abs
import kotlin.math.pow

private fun bandRangeAverage(bands: FloatArray, startInclusive: Int, endInclusive: Int): Float {
    if (bands.isEmpty()) return 0f
    val lastIdx = bands.size - 1
    val s = startInclusive.coerceIn(0, lastIdx)
    val e = endInclusive.coerceIn(s, lastIdx)
    var sum = 0f
    var count = 0
    for (idx in s..e) {
        sum += bands[idx].coerceIn(0f, 1f)
        count++
    }
    return if (count > 0) sum / count.toFloat() else 0f
}

private fun sampleTwinPeakProfileStep(bands: FloatArray, step: Int): Float {
    val raw = when (step) {
        0 -> bandRangeAverage(bands, 22, 23) * 0.50f   // Dead center: low-activity sparkle valley
        1 -> bandRangeAverage(bands, 19, 21) * 0.68f
        2 -> bandRangeAverage(bands, 14, 18) * 0.85f
        3 -> bandRangeAverage(bands, 6, 9) * 1.00f     // Inner flank: punchy midrange
        4 -> bandRangeAverage(bands, 3, 5) * 1.05f     // Twin-peak primary mid-bass punch
        5 -> bandRangeAverage(bands, 1, 2) * 0.94f     // Sub-bass / kick support
        6 -> bandRangeAverage(bands, 0, 0) * 0.78f
        7 -> bandRangeAverage(bands, 10, 11) * 0.62f
        8 -> bandRangeAverage(bands, 12, 13) * 0.48f
        9 -> bandRangeAverage(bands, 14, 15) * 0.36f
        10 -> bandRangeAverage(bands, 16, 17) * 0.26f
        11 -> bandRangeAverage(bands, 18, 20) * 0.18f
        else -> bandRangeAverage(bands, 21, 23) * 0.12f // Outer edge: gentle low-energy taper
    }
    return raw.coerceIn(0f, 1f)
}

/**
 * Maps a normalized horizontal distance from center (`0f` = dead center, `1f` = outer left/right edge)
 * onto a symmetrical 13-step twin-peak profile (`Left Mirror <- Center -> Right Mirror`):
 * subtle high-frequency sparkle in dead center, punchy mid-bass twin peaks flanking left & right,
 * and a clean low-energy taper toward the outer edges.
 */
internal fun sampleMirroredTwinPeak(
    bands: FloatArray,
    normalizedDistanceFromCenter: Float,
): Float {
    if (bands.isEmpty()) return 0f
    val dist = normalizedDistanceFromCenter.coerceIn(0f, 1f)
    val maxStep = TWIN_PEAK_PROFILE_STEPS - 1
    val exactPos = dist * maxStep.toFloat()
    val lowStep = exactPos.toInt().coerceIn(0, maxStep)
    val highStep = (lowStep + 1).coerceIn(0, maxStep)
    val frac = exactPos - lowStep.toFloat()
    val v0 = sampleTwinPeakProfileStep(bands, lowStep)
    val v1 = sampleTwinPeakProfileStep(bands, highStep)
    return (v0 + (v1 - v0) * frac).coerceIn(0f, 1f)
}

private const val TWIN_PEAK_PROFILE_STEPS = 13

/**
 * Symmetrical twin-peak, 4-way mirrored (left/right & top/bottom) audio visualizer overlay
 * rendered strictly in the Compose Canvas draw phase so 120Hz/144Hz animation incurs zero
 * composable recompositions and stops all frame callbacks immediately when idle/paused.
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
                        current + (target - current) * 0.78f
                    } else {
                        maxOf(target, current * 0.65f)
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
    val sideCount = 12
    val totalSlots = sideCount * 2 + 1
    val horizontalPad = size.width * 0.09f
    val usableWidth = (size.width - horizontalPad * 2f).coerceAtLeast(1f)
    val centerX = size.width * 0.50f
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

    val slotWidth = usableWidth / totalSlots.toFloat()
    val strokeWidth = (slotWidth * 0.54f).coerceIn(2.5.dp.toPx(), 6.5.dp.toPx())

    for (offset in 0..sideCount) {
        val normDist = offset.toFloat() / sideCount.toFloat()
        val amp = sampleMirroredTwinPeak(bands, normDist)
        val halfH = minHalfHeight + maxHalfHeight * amp
        val tint = lerp(
            start = Color.White.copy(alpha = 0.92f),
            stop = ThemeTokens.CrimsonAccent,
            fraction = (amp * 0.85f).coerceIn(0f, 1f),
        )

        if (offset == 0) {
            drawBarPair(centerX, centerY, halfH, strokeWidth, tint, amp)
        } else {
            val deltaX = offset * slotWidth
            drawBarPair(centerX - deltaX, centerY, halfH, strokeWidth, tint, amp)
            drawBarPair(centerX + deltaX, centerY, halfH, strokeWidth, tint, amp)
        }
    }
}

private fun DrawScope.drawBarPair(
    x: Float,
    centerY: Float,
    halfH: Float,
    strokeWidth: Float,
    tint: Color,
    amp: Float,
) {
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

private fun DrawScope.drawMirroredWave(
    bands: FloatArray,
    upperPath: Path,
    lowerPath: Path,
    fillPath: Path,
) {
    val sidePoints = 13
    val totalPoints = sidePoints * 2 + 1 // Left edge (0) .. center (sidePoints) .. right edge (totalPoints - 1)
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

    fun pointX(idx: Int): Float = leftEdge + usableWidth * (idx.toFloat() / (totalPoints - 1).toFloat())
    fun pointHalfY(idx: Int): Float {
        if (idx == 0 || idx == totalPoints - 1) return minBaseline
        val normDist = abs(idx - sidePoints).toFloat() / (sidePoints - 1).coerceAtLeast(1).toFloat()
        return minBaseline + maxHalfHeight * sampleMirroredTwinPeak(bands, normDist)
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
    val sideCount = 12
    val totalSlots = sideCount * 2 + 1
    val horizontalPad = size.width * 0.09f
    val usableWidth = (size.width - horizontalPad * 2f).coerceAtLeast(1f)
    val centerX = size.width * 0.50f
    val centerY = size.height * 0.50f
    val maxHalfHeight = size.height * 0.35f

    val dotsPerHalf = 7
    val pitchY = maxHalfHeight / dotsPerHalf.toFloat()
    val slotWidth = usableWidth / totalSlots.toFloat()
    val maxDotRadius = minOf(slotWidth * 0.28f, pitchY * 0.34f).coerceIn(1.5.dp.toPx(), 4.dp.toPx())

    // Subtle crisp center axis line
    drawLine(
        color = Color.White.copy(alpha = 0.18f),
        start = Offset(horizontalPad, centerY),
        end = Offset(horizontalPad + usableWidth, centerY),
        strokeWidth = 1.dp.toPx(),
        cap = StrokeCap.Round,
    )

    for (offset in 0..sideCount) {
        val normDist = offset.toFloat() / sideCount.toFloat()
        val amp = sampleMirroredTwinPeak(bands, normDist)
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

            if (offset == 0) {
                drawDotPair(centerX, centerY, offsetY, radius, dotColor)
            } else {
                val deltaX = offset * slotWidth
                drawDotPair(centerX - deltaX, centerY, offsetY, radius, dotColor)
                drawDotPair(centerX + deltaX, centerY, offsetY, radius, dotColor)
            }
        }
    }
}

private fun DrawScope.drawDotPair(
    x: Float,
    centerY: Float,
    offsetY: Float,
    radius: Float,
    color: Color,
) {
    drawCircle(
        color = color,
        radius = radius,
        center = Offset(x, centerY - offsetY),
    )
    drawCircle(
        color = color,
        radius = radius,
        center = Offset(x, centerY + offsetY),
    )
}
