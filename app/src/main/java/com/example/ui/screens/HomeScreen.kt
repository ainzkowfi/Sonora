package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.ui.components.AnimatedEqualizerBars
import com.example.ui.components.tactilePress
import com.example.ui.state.AppTab
import com.example.ui.state.FavoriteArtistSummary
import com.example.ui.state.LibrarySubTab
import com.example.ui.state.PlayerCallbacks
import com.example.ui.state.PlayerUiState
import com.example.ui.state.TrackPlaySummary
import com.example.ui.theme.ThemeTokens

@Composable
fun HomeScreen(
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    bottomDockClearance: Dp,
    modifier: Modifier = Modifier,
) {
    val stats = state.homeStats
    val fullLibraryQueue = remember(state.tracks) { state.tracks }
    val listeningMinutes = (stats.totalListeningDurationMs / 60_000L).toInt().coerceAtLeast(0)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ThemeTokens.OledBlack)
            .testTag("home_screen"),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(bottom = bottomDockClearance + 24.dp),
        ) {
            item(key = "home_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ThemeTokens.ScreenHorizontalPadding, vertical = 12.dp),
                ) {
                    Text(
                        text = "Home",
                        color = ThemeTokens.TextPrimary,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                    )
                    Text(
                        text = "Lossless listening stats",
                        color = ThemeTokens.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            // KPI Summary Row: Total Songs | Listening Time | Liked Songs
            item(key = "summary_tiles") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ThemeTokens.ScreenHorizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StatSummaryTile(
                        icon = Icons.Rounded.LibraryMusic,
                        label = "Total Songs",
                        statKey = "total_songs",
                        targetValue = stats.totalTracks,
                        callbacks = callbacks,
                        formatter = { it.toString() },
                        modifier = Modifier.weight(1f),
                    )
                    StatSummaryTile(
                        icon = Icons.Rounded.Headphones,
                        label = "Listening Time",
                        statKey = "listening_minutes",
                        targetValue = listeningMinutes,
                        callbacks = callbacks,
                        formatter = { mins ->
                            if (mins == 0 && stats.totalListeningDurationMs > 0L) "<1m"
                            else formatListeningDuration(mins * 60_000L)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_listening_time_tile"),
                    )
                    StatSummaryTile(
                        icon = Icons.Filled.Favorite,
                        label = "Liked Songs",
                        statKey = "liked_songs",
                        targetValue = stats.likedSongsCount,
                        callbacks = callbacks,
                        formatter = { it.toString() },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_liked_songs_tile"),
                        onClick = {
                            callbacks.onSelectTab(AppTab.LIBRARY)
                            callbacks.onSelectLibrarySubTab(LibrarySubTab.PLAYLISTS)
                            callbacks.onOpenLikedSongs(true)
                        },
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            if (stats.formatBreakdown.isNotEmpty()) {
                item(key = "library_formats_card") {
                    LibraryFormatsCard(
                        formatBreakdown = stats.formatBreakdown,
                        totalTracks = stats.totalTracks,
                        callbacks = callbacks,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = ThemeTokens.ScreenHorizontalPadding),
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                }
            } else {
                item(key = "library_formats_spacer") {
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }

        // Spotlights: Favorite Song + Favorite Artist
        if (stats.favoriteTrack != null || stats.favoriteArtist != null) {
            item(key = "spotlights_header") {
                Text(
                    text = "Spotlights",
                    color = ThemeTokens.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(
                        horizontal = ThemeTokens.ScreenHorizontalPadding,
                        vertical = 6.dp,
                    ),
                )
            }
        }

        stats.favoriteTrack?.let { favTrack ->
            item(key = "favorite_song_spotlight") {
                val quickQueue = remember(favTrack.track.id, stats.mostPlayedTracks, state.tracks) {
                    val base = stats.mostPlayedTracks.map { it.track }.ifEmpty { state.tracks }
                    if (base.any { it.id == favTrack.track.id }) base else listOf(favTrack.track) + base
                }
                FavoriteSongCard(
                    summary = favTrack,
                    callbacks = callbacks,
                    onClick = { callbacks.onPlayTrack(favTrack.track, quickQueue) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ThemeTokens.ScreenHorizontalPadding),
                )
                Spacer(modifier = Modifier.height(10.dp))
            }
        }

        stats.favoriteArtist?.let { favArtist ->
            item(key = "favorite_artist_spotlight") {
                FavoriteArtistCard(
                    summary = favArtist,
                    callbacks = callbacks,
                    onClick = {
                        val artistTracks = state.tracks.filter {
                            it.artist.equals(favArtist.artistName, ignoreCase = true)
                        }
                        if (artistTracks.isNotEmpty()) {
                            callbacks.onPlayTrack(artistTracks.first(), artistTracks)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ThemeTokens.ScreenHorizontalPadding),
                )
            }
        }

        if (stats.favoriteTrack != null || stats.favoriteArtist != null) {
            item(key = "spotlights_spacer") {
                Spacer(modifier = Modifier.height(18.dp))
            }
        }

        if (stats.favoriteTrack == null && stats.mostPlayedTracks.isEmpty() && stats.recentlyPlayedTracks.isEmpty()) {
            item(key = "empty_stats_hint") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ThemeTokens.ScreenHorizontalPadding, vertical = 20.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(ThemeTokens.ElevatedSurface)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = ThemeTokens.CrimsonAccent,
                        modifier = Modifier.size(34.dp),
                    )
                    Text(
                        text = "No Listening History Yet",
                        color = ThemeTokens.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "Play songs through or heart your favorites to unlock your top tracks, favorite artist, and listening time.",
                        color = ThemeTokens.TextSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        // Most Played Section
        if (stats.mostPlayedTracks.isNotEmpty()) {
            item(key = "most_played_header") {
                Text(
                    text = "Most Played",
                    color = ThemeTokens.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(
                        horizontal = ThemeTokens.ScreenHorizontalPadding,
                        vertical = 8.dp,
                    ),
                )
            }
            itemsIndexed(
                items = stats.mostPlayedTracks,
                key = { _, item -> "most_${item.track.id}" },
            ) { index, summary ->
                HomeTrackStatRow(
                    summary = summary,
                    trailingContent = {
                        RollingOdometerText(
                            statKey = "most_played_${summary.track.id}",
                            targetValue = summary.playCount,
                            callbacks = callbacks,
                            formatter = { "${it}×" },
                            color = if (state.currentTrack?.id == summary.track.id) {
                                ThemeTokens.CrimsonText
                            } else {
                                ThemeTokens.TextSecondary
                            },
                            fontSize = 12.sp,
                            fontWeight = if (state.currentTrack?.id == summary.track.id) {
                                FontWeight.SemiBold
                            } else {
                                FontWeight.Medium
                            },
                        )
                    },
                    isActive = state.currentTrack?.id == summary.track.id,
                    isPlaying = state.isPlaying && state.currentTrack?.id == summary.track.id,
                    showDivider = index < stats.mostPlayedTracks.lastIndex,
                    onClick = {
                        val queue = if (fullLibraryQueue.any { it.id == summary.track.id }) {
                            fullLibraryQueue
                        } else {
                            listOf(summary.track) + fullLibraryQueue
                        }
                        callbacks.onPlayTrack(summary.track, queue)
                    },
                )
            }
            item(key = "most_played_spacer") {
                Spacer(modifier = Modifier.height(18.dp))
            }
        }

        // Recently Played Section
        if (stats.recentlyPlayedTracks.isNotEmpty()) {
            item(key = "recently_played_header") {
                Text(
                    text = "Recently Played",
                    color = ThemeTokens.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(
                        horizontal = ThemeTokens.ScreenHorizontalPadding,
                        vertical = 8.dp,
                    ),
                )
            }
            itemsIndexed(
                items = stats.recentlyPlayedTracks,
                key = { _, item -> "recent_${item.track.id}" },
            ) { index, summary ->
                val isActive = state.currentTrack?.id == summary.track.id
                HomeTrackStatRow(
                    summary = summary,
                    trailingContent = {
                        Text(
                            text = formatRelativeTime(summary.lastPlayedTimestamp),
                            color = if (isActive) ThemeTokens.CrimsonText else ThemeTokens.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                    },
                    isActive = isActive,
                    isPlaying = state.isPlaying && isActive,
                    showDivider = index < stats.recentlyPlayedTracks.lastIndex,
                    onClick = {
                        val queue = if (fullLibraryQueue.any { it.id == summary.track.id }) {
                            fullLibraryQueue
                        } else {
                            listOf(summary.track) + fullLibraryQueue
                        }
                        callbacks.onPlayTrack(summary.track, queue)
                    },
                )
            }
        }
        }

        // Smooth bottom gradient fade above floating mini-player & navigation dock
        if (bottomDockClearance > 0.dp) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(bottomDockClearance + 28.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                ThemeTokens.OledBlack.copy(alpha = 0.86f),
                                ThemeTokens.OledBlack,
                            )
                        )
                    ),
            )
        }
    }
}

@Composable
private fun StatSummaryTile(
    icon: ImageVector,
    label: String,
    statKey: String,
    targetValue: Int,
    callbacks: PlayerCallbacks,
    formatter: (Int) -> String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(ThemeTokens.ElevatedSurface)
            .then(if (onClick != null) Modifier.tactilePress(onClick = onClick) else Modifier)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ThemeTokens.CrimsonAccent,
            modifier = Modifier.size(20.dp),
        )
        RollingOdometerText(
            statKey = statKey,
            targetValue = targetValue,
            callbacks = callbacks,
            formatter = formatter,
            color = ThemeTokens.TextPrimary,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = label,
            color = ThemeTokens.TextSecondary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryFormatsCard(
    formatBreakdown: Map<String, Int>,
    totalTracks: Int,
    callbacks: PlayerCallbacks,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(ThemeTokens.ElevatedSurface)
            .padding(14.dp)
            .testTag("home_library_formats_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = ThemeTokens.CrimsonAccent,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Library Formats",
                    color = ThemeTokens.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            RollingOdometerText(
                statKey = "formats_total",
                targetValue = totalTracks,
                callbacks = callbacks,
                formatter = { "$it total" },
                color = ThemeTokens.TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            formatBreakdown.forEach { (format, count) ->
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(ThemeTokens.ElevatedSurfaceSecondary)
                        .border(
                            width = 0.6.dp,
                            color = Color.White.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(12.dp),
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("home_format_chip_${format.lowercase()}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = format,
                        color = ThemeTokens.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "•",
                        color = ThemeTokens.TextSecondary.copy(alpha = 0.6f),
                        fontSize = 11.sp,
                    )
                    RollingOdometerText(
                        statKey = "format_${format.lowercase()}",
                        targetValue = count,
                        callbacks = callbacks,
                        formatter = { it.toString() },
                        color = ThemeTokens.CrimsonText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun FavoriteSongCard(
    summary: TrackPlaySummary,
    callbacks: PlayerCallbacks,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val track = summary.track

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(ThemeTokens.ElevatedSurface)
            .tactilePress(onClick = onClick)
            .padding(14.dp)
            .testTag("home_favorite_song_card"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(ThemeTokens.ElevatedSurfaceSecondary),
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = remember(track.artworkUri) {
                    ImageRequest.Builder(context)
                        .data(track.artworkUri)
                        .size(256)
                        .crossfade(true)
                        .build()
                },
                contentDescription = "${track.title} cover art",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "FAVORITE SONG",
                color = ThemeTokens.CrimsonText,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
            )
            Text(
                text = track.title,
                color = ThemeTokens.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (summary.playCount > 0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = track.artist,
                        color = ThemeTokens.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Text(
                        text = " • ",
                        color = ThemeTokens.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                    )
                    RollingOdometerText(
                        statKey = "fav_song_plays_${track.id}",
                        targetValue = summary.playCount,
                        callbacks = callbacks,
                        formatter = { count ->
                            val unit = if (count == 1) "play" else "plays"
                            "$count $unit"
                        },
                        color = ThemeTokens.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                    )
                }
            } else {
                Text(
                    text = "${track.artist} • Liked Track",
                    color = ThemeTokens.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(17.dp))
                .background(ThemeTokens.CrimsonAccent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "Play ${track.title}",
                tint = ThemeTokens.CrimsonAccent,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun FavoriteArtistCard(
    summary: FavoriteArtistSummary,
    callbacks: PlayerCallbacks,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(ThemeTokens.ElevatedSurface)
            .tactilePress(onClick = onClick)
            .padding(14.dp)
            .testTag("home_favorite_artist_card"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(ThemeTokens.ElevatedSurfaceSecondary),
            contentAlignment = Alignment.Center,
        ) {
            if (summary.artworkUri != null) {
                SubcomposeAsyncImage(
                    model = remember(summary.artworkUri) {
                        ImageRequest.Builder(context)
                            .data(summary.artworkUri)
                            .crossfade(true)
                            .build()
                    },
                    contentDescription = "${summary.artistName} artwork",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    error = {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null,
                            tint = ThemeTokens.TextSecondary,
                            modifier = Modifier.size(28.dp),
                        )
                    },
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = null,
                    tint = ThemeTokens.TextSecondary,
                    modifier = Modifier.size(28.dp),
                )
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "FAVORITE ARTIST",
                color = ThemeTokens.CrimsonText,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
            )
            Text(
                text = summary.artistName,
                color = ThemeTokens.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RollingOdometerText(
                    statKey = "fav_artist_plays",
                    targetValue = summary.totalPlays,
                    callbacks = callbacks,
                    formatter = { "$it plays" },
                    color = ThemeTokens.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                )
                Text(
                    text = " • ${formatListeningDuration(summary.totalListeningDurationMs)} • ",
                    color = ThemeTokens.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                )
                RollingOdometerText(
                    statKey = "fav_artist_tracks",
                    targetValue = summary.trackCount,
                    callbacks = callbacks,
                    formatter = { "$it tracks" },
                    color = ThemeTokens.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
        }
    }
}

@Composable
private fun HomeTrackStatRow(
    summary: TrackPlaySummary,
    trailingContent: @Composable () -> Unit,
    isActive: Boolean,
    isPlaying: Boolean,
    showDivider: Boolean,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val track = summary.track

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ThemeTokens.ScreenHorizontalPadding, vertical = 9.dp),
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
                        .graphicsLayer { alpha = if (isActive) 0.55f else 1.0f },
                    error = {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = ThemeTokens.TextSecondary,
                            modifier = Modifier.size(22.dp),
                        )
                    },
                )
                if (isActive) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(ThemeTokens.OledBlack.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        AnimatedEqualizerBars(isPlaying = isPlaying)
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    color = if (isActive) ThemeTokens.CrimsonText else ThemeTokens.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.artist,
                    color = ThemeTokens.TextSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            trailingContent()
        }

        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = ThemeTokens.DividerIndent, end = 16.dp),
                thickness = ThemeTokens.DividerThickness,
                color = ThemeTokens.HairlineDivider,
            )
        }
    }
}

@Composable
private fun RollingOdometerText(
    statKey: String,
    targetValue: Int,
    callbacks: PlayerCallbacks,
    formatter: (Int) -> String,
    color: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    textStyle: TextStyle = TextStyle(fontFeatureSettings = "tnum"),
) {
    var settledValue by remember(statKey) {
        mutableIntStateOf(callbacks.getLastSeenHomeStat(statKey) ?: targetValue)
    }
    var animFromValue by remember(statKey) {
        mutableIntStateOf(settledValue)
    }
    val rollProgress = remember(statKey) {
        Animatable(if (settledValue != targetValue) 0f else 1f)
    }

    LaunchedEffect(statKey, targetValue) {
        callbacks.markHomeStatSeen(statKey, targetValue)
        if (settledValue != targetValue) {
            animFromValue = settledValue
            rollProgress.snapTo(0f)
            rollProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
            )
            settledValue = targetValue
        }
    }

    val fromText = formatter(animFromValue)
    val toText = formatter(targetValue)
    val isRolling = (settledValue != targetValue || rollProgress.isRunning) && fromText != toText

    if (!isRolling) {
        Text(
            text = toText,
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            style = textStyle,
            maxLines = maxLines,
            overflow = overflow,
            modifier = modifier,
        )
        return
    }

    val maxLen = maxOf(fromText.length, toText.length)
    val paddedFrom = fromText.padStart(maxLen, ' ')
    val paddedTo = toText.padStart(maxLen, ' ')
    val t = rollProgress.value.coerceIn(0f, 1f)
    val dir = if (targetValue >= animFromValue) 1f else -1f
    val density = LocalDensity.current
    val slotHeightPx = with(density) { (fontSize.value * 1.35f).dp.toPx() }

    Row(
        modifier = modifier.clipToBounds(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until maxLen) {
            val chFrom = paddedFrom[i]
            val chTo = paddedTo[i]
            if (chFrom == chTo) {
                if (chTo != ' ') {
                    Text(
                        text = chTo.toString(),
                        color = color,
                        fontSize = fontSize,
                        fontWeight = fontWeight,
                        style = textStyle,
                        maxLines = 1,
                    )
                }
            } else {
                Box(
                    modifier = Modifier.clipToBounds(),
                    contentAlignment = Alignment.Center,
                ) {
                    if (chFrom != ' ') {
                        Text(
                            text = chFrom.toString(),
                            color = color,
                            fontSize = fontSize,
                            fontWeight = fontWeight,
                            style = textStyle,
                            maxLines = 1,
                            modifier = Modifier.graphicsLayer {
                                translationY = -dir * t * slotHeightPx
                                alpha = (1f - t * 1.15f).coerceIn(0f, 1f)
                            },
                        )
                    }
                    if (chTo != ' ') {
                        Text(
                            text = chTo.toString(),
                            color = color,
                            fontSize = fontSize,
                            fontWeight = fontWeight,
                            style = textStyle,
                            maxLines = 1,
                            modifier = Modifier.graphicsLayer {
                                translationY = dir * (1f - t) * slotHeightPx
                                alpha = (t * 1.25f).coerceIn(0f, 1f)
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun formatListeningDuration(durationMs: Long): String {
    val totalMinutes = (durationMs / 60_000L).coerceAtLeast(0L)
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return when {
        hours > 0L -> "${hours}h ${mins}m"
        totalMinutes > 0L -> "${totalMinutes}m"
        durationMs > 0L -> "<1m"
        else -> "0m"
    }
}

private fun formatRelativeTime(timestampMs: Long): String {
    if (timestampMs <= 0L) return ""
    val diffMs = (System.currentTimeMillis() - timestampMs).coerceAtLeast(0L)
    val minutes = diffMs / 60_000L
    val hours = minutes / 60L
    val days = hours / 24L
    return when {
        minutes < 1L -> "Just now"
        minutes < 60L -> "${minutes}m ago"
        hours < 24L -> "${hours}h ago"
        else -> "${days}d ago"
    }
}
