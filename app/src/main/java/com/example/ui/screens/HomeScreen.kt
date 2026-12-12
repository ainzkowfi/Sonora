package com.example.ui.screens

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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

private enum class HomeTimeRange(val label: String) {
    ALL("All Time"),
    DAYS_30("30 Days"),
    DAYS_7("7 Days"),
}

@Composable
fun HomeScreen(
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    bottomDockClearance: Dp,
    modifier: Modifier = Modifier,
) {
    val stats = state.homeStats
    val fullLibraryQueue = remember(state.tracks) { state.tracks }
    var selectedRange by rememberSaveable { mutableStateOf(HomeTimeRange.ALL) }

    val displayedListeningMs = when (selectedRange) {
        HomeTimeRange.ALL -> stats.totalListeningDurationMs
        HomeTimeRange.DAYS_30 -> stats.last30Days.listeningDurationMs
        HomeTimeRange.DAYS_7 -> stats.last7Days.listeningDurationMs
    }
    val displayedMostPlayed = when (selectedRange) {
        HomeTimeRange.ALL -> stats.mostPlayedTracks
        HomeTimeRange.DAYS_30 -> stats.last30Days.mostPlayedTracks
        HomeTimeRange.DAYS_7 -> stats.last7Days.mostPlayedTracks
    }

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
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column {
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

                    // Time-Range Filter: All Time / 30 Days / 7 Days
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        HomeTimeRange.entries.forEach { range ->
                            val selected = selectedRange == range
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        if (selected) ThemeTokens.CrimsonAccent.copy(alpha = 0.22f)
                                        else ThemeTokens.ElevatedSurface
                                    )
                                    .border(
                                        width = 0.6.dp,
                                        color = if (selected) ThemeTokens.CrimsonAccent.copy(alpha = 0.65f)
                                        else Color.White.copy(alpha = 0.10f),
                                        shape = RoundedCornerShape(16.dp),
                                    )
                                    .tactilePress { selectedRange = range }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                    .testTag("home_range_${range.name.lowercase()}"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = range.label,
                                    color = if (selected) ThemeTokens.CrimsonText else ThemeTokens.TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                )
                            }
                        }
                    }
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
                        value = stats.totalTracks.toString(),
                        modifier = Modifier.weight(1f),
                    )
                    StatSummaryTile(
                        icon = Icons.Rounded.Headphones,
                        label = when (selectedRange) {
                            HomeTimeRange.ALL -> "Listening Time"
                            HomeTimeRange.DAYS_30 -> "30d Listening"
                            HomeTimeRange.DAYS_7 -> "7d Listening"
                        },
                        value = formatListeningDuration(displayedListeningMs),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_listening_time_tile"),
                    )
                    StatSummaryTile(
                        icon = Icons.Filled.Favorite,
                        label = "Liked Songs",
                        value = stats.likedSongsCount.toString(),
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

        // Most Played Section (filtered by selected time range)
        if (displayedMostPlayed.isNotEmpty() || (selectedRange != HomeTimeRange.ALL && stats.mostPlayedTracks.isNotEmpty())) {
            item(key = "most_played_header") {
                Text(
                    text = if (selectedRange == HomeTimeRange.ALL) {
                        "Most Played"
                    } else {
                        "Most Played • ${selectedRange.label}"
                    },
                    color = ThemeTokens.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(
                        horizontal = ThemeTokens.ScreenHorizontalPadding,
                        vertical = 8.dp,
                    ),
                )
            }
            if (displayedMostPlayed.isEmpty()) {
                item(key = "most_played_period_empty") {
                    Text(
                        text = "No plays recorded in the last ${if (selectedRange == HomeTimeRange.DAYS_30) "30" else "7"} days.",
                        color = ThemeTokens.TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(
                            horizontal = ThemeTokens.ScreenHorizontalPadding,
                            vertical = 6.dp,
                        ),
                    )
                }
            } else {
                itemsIndexed(
                    items = displayedMostPlayed,
                    key = { _, item -> "most_${selectedRange.name}_${item.track.id}" },
                ) { index, summary ->
                    HomeTrackStatRow(
                        summary = summary,
                        trailingStat = "${summary.playCount}×",
                        isActive = state.currentTrack?.id == summary.track.id,
                        isPlaying = state.isPlaying && state.currentTrack?.id == summary.track.id,
                        showDivider = index < displayedMostPlayed.lastIndex,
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
                HomeTrackStatRow(
                    summary = summary,
                    trailingStat = formatRelativeTime(summary.lastPlayedTimestamp),
                    isActive = state.currentTrack?.id == summary.track.id,
                    isPlaying = state.isPlaying && state.currentTrack?.id == summary.track.id,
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
    value: String,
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
        Text(
            text = value,
            color = ThemeTokens.TextPrimary,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            style = TextStyle(fontFeatureSettings = "tnum"),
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
            Text(
                text = "$totalTracks total",
                color = ThemeTokens.TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                style = TextStyle(fontFeatureSettings = "tnum"),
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
                    Text(
                        text = count.toString(),
                        color = ThemeTokens.CrimsonText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                }
            }
        }
    }
}

@Composable
private fun FavoriteSongCard(
    summary: TrackPlaySummary,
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
            val statMeta = if (summary.playCount > 0) {
                val unit = if (summary.playCount == 1) "play" else "plays"
                "${track.artist} • ${summary.playCount} $unit"
            } else {
                "${track.artist} • Liked Track"
            }
            Text(
                text = statMeta,
                color = ThemeTokens.TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
            Text(
                text = "${summary.totalPlays} plays • ${formatListeningDuration(summary.totalListeningDurationMs)} • ${summary.trackCount} tracks",
                color = ThemeTokens.TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HomeTrackStatRow(
    summary: TrackPlaySummary,
    trailingStat: String,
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

            Text(
                text = trailingStat,
                color = if (isActive) ThemeTokens.CrimsonText else ThemeTokens.TextSecondary,
                fontSize = 12.sp,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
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
