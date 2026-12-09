package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.data.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import android.graphics.Color as AndroidColor

private const val TWO_PI = (2.0 * PI).toFloat()

private val FallbackLivingPalette = listOf(
    Color(0xFF9E1B32), // Deep crimson
    Color(0xFF3E1F47), // Dark plum
    Color(0xFF1D2B53), // Midnight indigo
    Color(0xFF6B182C), // Rich burgundy
)

private val AmbientBaseCanvasColor = Color(0xFF08080A)

@Composable
fun MovingAmbientBackground(
    track: AudioTrack,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var targetPalette by remember { mutableStateOf(FallbackLivingPalette) }

    LaunchedEffect(track.id, track.artworkUri) {
        targetPalette = extractCoverPalette(context, track.artworkUri)
    }

    val color0 by animateColorAsState(
        targetValue = targetPalette.getOrElse(0) { FallbackLivingPalette[0] },
        animationSpec = tween(durationMillis = 850),
        label = "ambient_color_0",
    )
    val color1 by animateColorAsState(
        targetValue = targetPalette.getOrElse(1) { FallbackLivingPalette[1] },
        animationSpec = tween(durationMillis = 850),
        label = "ambient_color_1",
    )
    val color2 by animateColorAsState(
        targetValue = targetPalette.getOrElse(2) { FallbackLivingPalette[2] },
        animationSpec = tween(durationMillis = 850),
        label = "ambient_color_2",
    )
    val color3 by animateColorAsState(
        targetValue = targetPalette.getOrElse(3) { FallbackLivingPalette[3] },
        animationSpec = tween(durationMillis = 850),
        label = "ambient_color_3",
    )

    val orbitTransition = rememberInfiniteTransition(label = "ambient_living_orbits")
    val rawPhase7 by orbitTransition.animateFloat(
        initialValue = 0f,
        targetValue = TWO_PI,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7_200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orbit_phase_7s",
    )
    val rawPhase8 by orbitTransition.animateFloat(
        initialValue = 0f,
        targetValue = TWO_PI,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8_400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orbit_phase_8s",
    )
    val rawPhase9 by orbitTransition.animateFloat(
        initialValue = 0f,
        targetValue = TWO_PI,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9_600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orbit_phase_9s",
    )
    val rawPhase11 by orbitTransition.animateFloat(
        initialValue = 0f,
        targetValue = TWO_PI,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 10_800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orbit_phase_11s",
    )

    val motionScale by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = tween(durationMillis = 480),
        label = "ambient_motion_pause_scale",
    )

    var prev7 by remember { mutableFloatStateOf(rawPhase7) }
    var prev8 by remember { mutableFloatStateOf(rawPhase8) }
    var prev9 by remember { mutableFloatStateOf(rawPhase9) }
    var prev11 by remember { mutableFloatStateOf(rawPhase11) }

    var phase7 by remember { mutableFloatStateOf(0.2f) }
    var phase8 by remember { mutableFloatStateOf(1.7f) }
    var phase9 by remember { mutableFloatStateOf(3.4f) }
    var phase11 by remember { mutableFloatStateOf(4.9f) }

    val d7 = (rawPhase7 - prev7).let { if (it < 0f) it + TWO_PI else it }
    val d8 = (rawPhase8 - prev8).let { if (it < 0f) it + TWO_PI else it }
    val d9 = (rawPhase9 - prev9).let { if (it < 0f) it + TWO_PI else it }
    val d11 = (rawPhase11 - prev11).let { if (it < 0f) it + TWO_PI else it }

    prev7 = rawPhase7
    prev8 = rawPhase8
    prev9 = rawPhase9
    prev11 = rawPhase11

    phase7 = (phase7 + d7 * motionScale) % TWO_PI
    phase8 = (phase8 + d8 * motionScale) % TWO_PI
    phase9 = (phase9 + d9 * motionScale) % TWO_PI
    phase11 = (phase11 + d11 * motionScale) % TWO_PI

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AmbientBaseCanvasColor),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {},
        ) {
            val w = size.width
            val h = size.height
            val minDim = minOf(w, h).coerceAtLeast(1f)
            val maxDim = maxOf(w, h).coerceAtLeast(1f)

            // Blob 0: Sweeping primary glow (7.2s cycle, wide canvas travel)
            val c0 = Offset(
                x = w * (0.42f + 0.36f * cos(phase7)),
                y = h * (0.28f + 0.24f * sin(phase7 * 2f)),
            )
            val r0 = maxDim * (0.64f + 0.10f * sin(phase7))
            drawCircle(
                brush = Brush.radialGradient(
                    0.00f to color0.copy(alpha = 0.76f),
                    0.48f to color0.copy(alpha = 0.36f),
                    1.00f to Color.Transparent,
                    center = c0,
                    radius = r0,
                ),
                radius = r0,
                center = c0,
            )

            // Blob 1: Contrasting highlight (8.4s cycle)
            val c1 = Offset(
                x = w * (0.58f + 0.34f * sin(phase8)),
                y = h * (0.42f + 0.26f * cos(phase8)),
            )
            val r1 = maxDim * (0.60f + 0.09f * cos(phase8 * 2f))
            drawCircle(
                brush = Brush.radialGradient(
                    0.00f to color1.copy(alpha = 0.70f),
                    0.50f to color1.copy(alpha = 0.30f),
                    1.00f to Color.Transparent,
                    center = c1,
                    radius = r1,
                ),
                radius = r1,
                center = c1,
            )

            // Blob 2: Lower-quadrant atmospheric anchor (9.6s cycle)
            val c2 = Offset(
                x = w * (0.36f + 0.36f * sin(phase9 + 0.8f)),
                y = h * (0.68f + 0.24f * cos(phase9 * 2f)),
            )
            val r2 = maxDim * (0.66f + 0.09f * sin(phase9))
            drawCircle(
                brush = Brush.radialGradient(
                    0.00f to color2.copy(alpha = 0.72f),
                    0.52f to color2.copy(alpha = 0.32f),
                    1.00f to Color.Transparent,
                    center = c2,
                    radius = r2,
                ),
                radius = r2,
                center = c2,
            )

            // Blob 3: Secondary deep bloom (10.8s cycle)
            val c3 = Offset(
                x = w * (0.62f + 0.34f * cos(phase11 + 1.2f)),
                y = h * (0.72f + 0.22f * sin(phase11)),
            )
            val r3 = (minDim * 0.88f + maxDim * 0.26f) * (0.95f + 0.10f * cos(phase11))
            drawCircle(
                brush = Brush.radialGradient(
                    0.00f to color3.copy(alpha = 0.68f),
                    0.52f to color3.copy(alpha = 0.28f),
                    1.00f to Color.Transparent,
                    center = c3,
                    radius = r3,
                ),
                radius = r3,
                center = c3,
            )
        }

        // Subtle readability scrim so white text, timestamps, and controls stay crisp
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f)),
        )
    }
}

private suspend fun extractCoverPalette(
    context: Context,
    artworkUri: Uri?,
): List<Color> {
    if (artworkUri == null) return FallbackLivingPalette
    val request = ImageRequest.Builder(context)
        .data(artworkUri)
        .size(64)
        .allowHardware(false)
        .build()

    val result = runCatching { context.imageLoader.execute(request) }.getOrNull()
    val bitmap = (result as? SuccessResult)?.drawable?.let { drawable ->
        (drawable as? BitmapDrawable)?.bitmap
    } ?: return FallbackLivingPalette

    return withContext(Dispatchers.Default) {
        extractPaletteFromBitmap(bitmap)
    }
}

private data class ColorBucket(
    var rSum: Long = 0L,
    var gSum: Long = 0L,
    var bSum: Long = 0L,
    var weightSum: Float = 0f,
    var count: Int = 0,
)

private fun extractPaletteFromBitmap(bitmap: Bitmap): List<Color> {
    val width = bitmap.width
    val height = bitmap.height
    if (width <= 0 || height <= 0) return FallbackLivingPalette

    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

    val buckets = HashMap<Int, ColorBucket>(128)
    val hsv = FloatArray(3)
    var step = 1
    if (pixels.size > 4096) step = 2

    var i = 0
    while (i < pixels.size) {
        val px = pixels[i]
        val alpha = (px ushr 24) and 0xFF
        if (alpha >= 180) {
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            AndroidColor.RGBToHSV(r, g, b, hsv)
            val s = hsv[1]
            val v = hsv[2]
            if (v in 0.12f..0.94f) {
                val key = ((r ushr 5) shl 6) or ((g ushr 5) shl 3) or (b ushr 5)
                val vibrancyWeight = (0.35f + s * 1.9f) * (1f - abs(v - 0.52f) * 0.65f)
                val bucket = buckets.getOrPut(key) { ColorBucket() }
                bucket.rSum += r
                bucket.gSum += g
                bucket.bSum += b
                bucket.weightSum += vibrancyWeight.coerceAtLeast(0.1f)
                bucket.count++
            }
        }
        i += step
    }

    if (buckets.isEmpty()) return FallbackLivingPalette

    val ranked = buckets.values
        .sortedByDescending { it.weightSum }
        .map { b ->
            val avgR = (b.rSum / b.count).toInt().coerceIn(0, 255)
            val avgG = (b.gSum / b.count).toInt().coerceIn(0, 255)
            val avgB = (b.bSum / b.count).toInt().coerceIn(0, 255)
            tuneMoodColor(avgR, avgG, avgB)
        }

    val chosen = ArrayList<Color>(4)
    for (candidate in ranked) {
        if (chosen.none { colorDistance(it, candidate) < 0.24f }) {
            chosen.add(candidate)
            if (chosen.size == 4) break
        }
    }

    // Backfill remaining slots cleanly with complementary tones or fallbacks so we always have 4 blobs
    var fallbackIdx = 0
    while (chosen.size < 4) {
        val next = ranked.getOrNull(chosen.size) ?: FallbackLivingPalette[fallbackIdx % FallbackLivingPalette.size]
        chosen.add(next)
        fallbackIdx++
    }
    return chosen
}

private fun tuneMoodColor(r: Int, g: Int, b: Int): Color {
    val hsv = FloatArray(3)
    AndroidColor.RGBToHSV(r, g, b, hsv)
    // Lift slightly muted colors while keeping dark-mode atmospheric depth
    if (hsv[1] > 0.08f) {
        hsv[1] = hsv[1].coerceIn(0.30f, 0.88f)
    }
    hsv[2] = hsv[2].coerceIn(0.24f, 0.72f)
    return Color(AndroidColor.HSVToColor(hsv))
}

private fun colorDistance(a: Color, b: Color): Float {
    val dr = a.red - b.red
    val dg = a.green - b.green
    val db = a.blue - b.blue
    return sqrt(dr * dr + dg * dg + db * db)
}
