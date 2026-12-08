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
        animationSpec = tween(durationMillis = 1_200),
        label = "ambient_color_0",
    )
    val color1 by animateColorAsState(
        targetValue = targetPalette.getOrElse(1) { FallbackLivingPalette[1] },
        animationSpec = tween(durationMillis = 1_200),
        label = "ambient_color_1",
    )
    val color2 by animateColorAsState(
        targetValue = targetPalette.getOrElse(2) { FallbackLivingPalette[2] },
        animationSpec = tween(durationMillis = 1_200),
        label = "ambient_color_2",
    )
    val color3 by animateColorAsState(
        targetValue = targetPalette.getOrElse(3) { FallbackLivingPalette[3] },
        animationSpec = tween(durationMillis = 1_200),
        label = "ambient_color_3",
    )

    val orbitTransition = rememberInfiniteTransition(label = "ambient_living_orbits")
    val rawPhase16 by orbitTransition.animateFloat(
        initialValue = 0f,
        targetValue = TWO_PI,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orbit_phase_16s",
    )
    val rawPhase19 by orbitTransition.animateFloat(
        initialValue = 0f,
        targetValue = TWO_PI,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 19_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orbit_phase_19s",
    )
    val rawPhase22 by orbitTransition.animateFloat(
        initialValue = 0f,
        targetValue = TWO_PI,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 22_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orbit_phase_22s",
    )
    val rawPhase24 by orbitTransition.animateFloat(
        initialValue = 0f,
        targetValue = TWO_PI,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 24_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orbit_phase_24s",
    )

    val motionScale by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = tween(durationMillis = 750),
        label = "ambient_motion_pause_scale",
    )

    var prev16 by remember { mutableFloatStateOf(rawPhase16) }
    var prev19 by remember { mutableFloatStateOf(rawPhase19) }
    var prev22 by remember { mutableFloatStateOf(rawPhase22) }
    var prev24 by remember { mutableFloatStateOf(rawPhase24) }

    var phase16 by remember { mutableFloatStateOf(0.2f) }
    var phase19 by remember { mutableFloatStateOf(1.7f) }
    var phase22 by remember { mutableFloatStateOf(3.4f) }
    var phase24 by remember { mutableFloatStateOf(4.9f) }

    val d16 = (rawPhase16 - prev16).let { if (it < 0f) it + TWO_PI else it }
    val d19 = (rawPhase19 - prev19).let { if (it < 0f) it + TWO_PI else it }
    val d22 = (rawPhase22 - prev22).let { if (it < 0f) it + TWO_PI else it }
    val d24 = (rawPhase24 - prev24).let { if (it < 0f) it + TWO_PI else it }

    prev16 = rawPhase16
    prev19 = rawPhase19
    prev22 = rawPhase22
    prev24 = rawPhase24

    phase16 = (phase16 + d16 * motionScale) % TWO_PI
    phase19 = (phase19 + d19 * motionScale) % TWO_PI
    phase22 = (phase22 + d22 * motionScale) % TWO_PI
    phase24 = (phase24 + d24 * motionScale) % TWO_PI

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

            // Blob 0: Upper-left sweeping crimson/primary glow (16s cycle)
            val c0 = Offset(
                x = w * (0.28f + 0.24f * cos(phase16)),
                y = h * (0.24f + 0.16f * sin(phase16 * 2f)),
            )
            val r0 = maxDim * (0.62f + 0.08f * sin(phase16))
            drawCircle(
                brush = Brush.radialGradient(
                    0.00f to color0.copy(alpha = 0.72f),
                    0.48f to color0.copy(alpha = 0.34f),
                    1.00f to Color.Transparent,
                    center = c0,
                    radius = r0,
                ),
                radius = r0,
                center = c0,
            )

            // Blob 1: Upper-right / center contrasting highlight (19s cycle)
            val c1 = Offset(
                x = w * (0.74f + 0.22f * sin(phase19)),
                y = h * (0.34f + 0.18f * cos(phase19)),
            )
            val r1 = maxDim * (0.58f + 0.07f * cos(phase19 * 2f))
            drawCircle(
                brush = Brush.radialGradient(
                    0.00f to color1.copy(alpha = 0.66f),
                    0.50f to color1.copy(alpha = 0.28f),
                    1.00f to Color.Transparent,
                    center = c1,
                    radius = r1,
                ),
                radius = r1,
                center = c1,
            )

            // Blob 2: Lower-left atmospheric anchor (22s cycle)
            val c2 = Offset(
                x = w * (0.30f + 0.26f * sin(phase22 + 0.8f)),
                y = h * (0.72f + 0.15f * cos(phase22 * 2f)),
            )
            val r2 = maxDim * (0.64f + 0.07f * sin(phase22))
            drawCircle(
                brush = Brush.radialGradient(
                    0.00f to color2.copy(alpha = 0.68f),
                    0.52f to color2.copy(alpha = 0.30f),
                    1.00f to Color.Transparent,
                    center = c2,
                    radius = r2,
                ),
                radius = r2,
                center = c2,
            )

            // Blob 3: Deep center-bottom secondary bloom (24s cycle)
            val c3 = Offset(
                x = w * (0.68f + 0.24f * cos(phase24 + 1.2f)),
                y = h * (0.78f + 0.14f * sin(phase24)),
            )
            val r3 = (minDim * 0.85f + maxDim * 0.25f) * (0.94f + 0.08f * cos(phase24))
            drawCircle(
                brush = Brush.radialGradient(
                    0.00f to color3.copy(alpha = 0.64f),
                    0.52f to color3.copy(alpha = 0.26f),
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
