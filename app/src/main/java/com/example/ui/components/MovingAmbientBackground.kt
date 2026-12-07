package com.example.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.data.AudioTrack
import com.example.ui.theme.ThemeTokens
import kotlin.math.PI
import kotlin.math.sin

private const val TWO_PI = (2.0 * PI).toFloat()

@Composable
fun MovingAmbientBackground(
    track: AudioTrack,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    val orbitTransition = rememberInfiniteTransition(label = "ambient_cover_orbits")
    val rawPhaseA by orbitTransition.animateFloat(
        initialValue = 0f,
        targetValue = TWO_PI,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 14_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ambient_orbit_phase_14s",
    )
    val rawPhaseB by orbitTransition.animateFloat(
        initialValue = 0f,
        targetValue = TWO_PI,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 19_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ambient_orbit_phase_19s",
    )

    val playMotionScale by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = tween(durationMillis = 750),
        label = "ambient_motion_pause_ease",
    )

    // Preserve phase continuously when paused so light blobs decelerate cleanly in-place without jumping.
    var prevRawA by remember { mutableFloatStateOf(rawPhaseA) }
    var prevRawB by remember { mutableFloatStateOf(rawPhaseB) }
    var continuousPhaseA by remember { mutableFloatStateOf(0f) }
    var continuousPhaseB by remember { mutableFloatStateOf(0f) }

    val deltaA = (rawPhaseA - prevRawA).let { if (it < 0f) it + TWO_PI else it }
    val deltaB = (rawPhaseB - prevRawB).let { if (it < 0f) it + TWO_PI else it }
    prevRawA = rawPhaseA
    prevRawB = rawPhaseB
    continuousPhaseA = (continuousPhaseA + deltaA * playMotionScale) % TWO_PI
    continuousPhaseB = (continuousPhaseB + deltaB * playMotionScale) % TWO_PI

    BoxWithConstraints(
        modifier = modifier.background(ThemeTokens.OledBlack),
    ) {
        val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val heightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

        Crossfade(
            targetState = track.artworkUri,
            animationSpec = tween(durationMillis = 650),
            label = "moving_ambient_crossfade",
        ) { uri ->
            val imageModel = remember(uri) {
                ImageRequest.Builder(context)
                    .data(uri)
                    .size(256)
                    .crossfade(true)
                    .build()
            }

            Box(modifier = Modifier.fillMaxSize()) {
                // Base full-bleed cover layer (scale = 1.45f, blur = 90.dp)
                SubcomposeAsyncImage(
                    model = imageModel,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.45f
                            scaleY = 1.45f
                        }
                        .blur(90.dp),
                    error = {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(ThemeTokens.ElevatedSurface),
                        )
                    },
                )

                // Drifting cover-art light layer 1 (biased toward top-left, 14s figure-eight)
                SubcomposeAsyncImage(
                    model = imageModel,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 2.2f
                            scaleY = 2.2f
                            val driftX = sin(continuousPhaseA) * (widthPx * 0.22f)
                            val driftY = sin(continuousPhaseA * 2f) * (heightPx * 0.14f)
                            translationX = -(widthPx * 0.28f) + driftX
                            translationY = -(heightPx * 0.24f) + driftY
                            alpha = 0.56f
                        }
                        .blur(90.dp),
                    error = {},
                )

                // Drifting cover-art light layer 2 (biased toward bottom-right, 19s figure-eight)
                SubcomposeAsyncImage(
                    model = imageModel,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 2.2f
                            scaleY = 2.2f
                            val driftX = sin(continuousPhaseB + 1.1f) * (widthPx * 0.24f)
                            val driftY = sin((continuousPhaseB + 1.1f) * 2f) * (heightPx * 0.15f)
                            translationX = (widthPx * 0.28f) + driftX
                            translationY = (heightPx * 0.24f) + driftY
                            alpha = 0.52f
                        }
                        .blur(90.dp),
                    error = {},
                )
            }
        }

        // Subtle dark readability scrim so white typography and controls stay crisp
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.44f)),
        )
    }
}
