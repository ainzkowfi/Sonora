package com.example.ui.screens

import android.app.Activity
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.data.AudioFolder
import com.example.data.AudioTrack
import com.example.ui.components.AddToPlaylistSheet
import com.example.ui.components.AlphabetIndexRail
import com.example.ui.components.EditMetadataSheet
import com.example.ui.components.LiquidGlassSegmentedPill
import com.example.ui.components.NewPlaylistInputDialog
import com.example.ui.components.PlaylistCoverCollage
import com.example.ui.components.TrackRow
import com.example.ui.components.tactilePress
import com.example.ui.state.AlbumGroup
import com.example.ui.state.AppTab
import com.example.ui.state.ArtistGroup
import com.example.ui.state.LibrarySubTab
import com.example.ui.state.PlayerCallbacks
import com.example.ui.state.PlayerUiState
import com.example.ui.state.PlaylistWithTracks
import com.example.ui.state.SortOption
import com.example.ui.theme.ThemeTokens
import com.styropyr0.prismal.sources.prismalGlassLayer
import com.styropyr0.prismal.sources.rememberPrismalGlassLayer

@Composable
fun LibraryScreen(
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    bottomDockClearance: Dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showSortMenu by remember { mutableStateOf(false) }
    var trackForPlaylistSheet by remember { mutableStateOf<AudioTrack?>(null) }
    var trackForMetadataEdit by remember { mutableStateOf<AudioTrack?>(null) }
    var pendingDeleteTrack by remember { mutableStateOf<AudioTrack?>(null) }
    val subTabGlassLayer = rememberPrismalGlassLayer()

    val deleteRequestLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            pendingDeleteTrack?.let { deleted ->
                callbacks.onTrackDeletedFromDevice(deleted.id)
            }
        }
        pendingDeleteTrack = null
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ThemeTokens.OledBlack)
            .statusBarsPadding()
            .testTag("library_screen"),
    ) {
        // Top Title Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = ThemeTokens.ScreenHorizontalPadding,
                    end = ThemeTokens.ScreenHorizontalPadding,
                    top = 12.dp,
                    bottom = 6.dp,
                ),
        ) {
            Text(
                text = "Library",
                color = ThemeTokens.TextPrimary,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
            )
            val subtitle = when {
                state.isScanning -> "Scanning lossless audio..."
                state.selectedLibrarySubTab == LibrarySubTab.SONGS -> "${state.filteredTracks.size} songs"
                state.selectedLibrarySubTab == LibrarySubTab.ARTISTS -> "${state.filteredArtists.size} artists"
                state.selectedLibrarySubTab == LibrarySubTab.ALBUMS -> "${state.filteredAlbums.size} albums"
                state.selectedLibrarySubTab == LibrarySubTab.FOLDERS -> "${state.filteredFolders.size} folders"
                else -> "${state.filteredPlaylists.size} playlists"
            }
            Text(
                text = subtitle,
                color = ThemeTokens.TextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }

        // Persistent Search Input (300ms debounced) + Inline Sort Button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = ThemeTokens.ScreenHorizontalPadding,
                    end = 8.dp,
                    top = 4.dp,
                    bottom = 4.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(ThemeTokens.ElevatedSurface)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = ThemeTokens.TextSecondary,
                    modifier = Modifier.size(18.dp),
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (state.searchQuery.isEmpty()) {
                        Text(
                            text = "Search songs, artists, albums, folders",
                            color = ThemeTokens.TextSecondary,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = state.searchQuery,
                        onValueChange = callbacks::onSearchQueryChange,
                        singleLine = true,
                        cursorBrush = SolidColor(ThemeTokens.CrimsonAccent),
                        textStyle = TextStyle(
                            color = ThemeTokens.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Normal,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("library_search_input"),
                    )
                }
                if (state.searchQuery.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .tactilePress { callbacks.onSearchQueryChange("") }
                            .testTag("library_search_clear_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear search",
                            tint = ThemeTokens.TextSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Box {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .tactilePress { showSortMenu = true }
                        .testTag("library_sort_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Sort,
                        contentDescription = "Sort tracks",
                        tint = if (state.sortOption != SortOption.TITLE) ThemeTokens.CrimsonAccent else ThemeTokens.TextPrimary,
                        modifier = Modifier.size(24.dp),
                    )
                }

                DropdownMenu(
                    expanded = showSortMenu,
                    onDismissRequest = { showSortMenu = false },
                    containerColor = ThemeTokens.ElevatedSurface,
                ) {
                    SortOption.entries.forEach { option ->
                        val isSelected = state.sortOption == option
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = option.label,
                                    color = if (isSelected) ThemeTokens.CrimsonText else ThemeTokens.TextPrimary,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            },
                            trailingIcon = {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = ThemeTokens.CrimsonAccent,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            },
                            onClick = {
                                showSortMenu = false
                                callbacks.onSelectSortOption(option)
                            },
                        )
                    }
                }
            }
        }

        // Reusable 5-Tab Liquid Glass Segmented Switcher (Songs, Artists, Albums, Folders, Playlists)
        LiquidGlassSegmentedPill(
            items = LibrarySubTab.entries,
            selectedIndex = state.selectedLibrarySubTab.index,
            onSelect = { _, subTab -> callbacks.onSelectLibrarySubTab(subTab) },
            backdrop = subTabGlassLayer,
            pillHeight = 42.dp,
            containerTint = ThemeTokens.ElevatedSurface.copy(alpha = 0.85f),
            dropletTint = ThemeTokens.CrimsonAccent.copy(alpha = 0.26f),
            dropletHoldingTint = ThemeTokens.CrimsonAccent.copy(alpha = 0.38f),
            itemTestTag = { _, subTab -> "library_subtab_${subTab.name.lowercase()}" },
            modifier = Modifier
                .padding(horizontal = ThemeTokens.ScreenHorizontalPadding, vertical = 8.dp),
        ) { subTab, _, isActive ->
            Text(
                text = subTab.label,
                color = if (isActive) ThemeTokens.TextPrimary else ThemeTokens.TextSecondary,
                fontSize = 11.5.sp,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }

        // Bidirectional HorizontalPager across Songs, Artists, Albums, Folders, Playlists
        val pagerState = rememberPagerState(
            initialPage = state.selectedLibrarySubTab.index,
            pageCount = { LibrarySubTab.entries.size },
        )
        var isProgrammaticPagerScroll by remember { mutableStateOf(false) }
        val latestSubTab by rememberUpdatedState(state.selectedLibrarySubTab)

        LaunchedEffect(state.selectedLibrarySubTab) {
            val targetIndex = state.selectedLibrarySubTab.index
            if (pagerState.currentPage != targetIndex) {
                isProgrammaticPagerScroll = true
                try {
                    pagerState.animateScrollToPage(targetIndex)
                } finally {
                    isProgrammaticPagerScroll = false
                }
            }
        }

        LaunchedEffect(pagerState) {
            snapshotFlow { pagerState.currentPage }
                .collect { page ->
                    if (!isProgrammaticPagerScroll) {
                        val targetSubTab = LibrarySubTab.entries.getOrNull(page)
                        if (targetSubTab != null && targetSubTab != latestSubTab) {
                            callbacks.onSelectLibrarySubTab(targetSubTab)
                        }
                    }
                }
        }

        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            key = { page -> LibrarySubTab.entries[page].name },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .prismalGlassLayer(subTabGlassLayer)
                .testTag("library_subtab_pager"),
        ) { page ->
            when (LibrarySubTab.entries[page]) {
                LibrarySubTab.SONGS -> SongsSubTabContent(
                    state = state,
                    callbacks = callbacks,
                    bottomDockClearance = bottomDockClearance,
                    highlightedTrackId = trackForPlaylistSheet?.id,
                    onOpenPlaylistSheet = { trackForPlaylistSheet = it },
                )
                LibrarySubTab.ARTISTS -> ArtistsSubTabContent(
                    state = state,
                    callbacks = callbacks,
                    bottomDockClearance = bottomDockClearance,
                    highlightedTrackId = trackForPlaylistSheet?.id,
                    onOpenPlaylistSheet = { trackForPlaylistSheet = it },
                )
                LibrarySubTab.ALBUMS -> AlbumsSubTabContent(
                    state = state,
                    callbacks = callbacks,
                    bottomDockClearance = bottomDockClearance,
                    highlightedTrackId = trackForPlaylistSheet?.id,
                    onOpenPlaylistSheet = { trackForPlaylistSheet = it },
                )
                LibrarySubTab.FOLDERS -> FoldersSubTabContent(
                    state = state,
                    callbacks = callbacks,
                    bottomDockClearance = bottomDockClearance,
                    highlightedTrackId = trackForPlaylistSheet?.id,
                    onOpenPlaylistSheet = { trackForPlaylistSheet = it },
                )
                LibrarySubTab.PLAYLISTS -> PlaylistsSubTabContent(
                    state = state,
                    callbacks = callbacks,
                    bottomDockClearance = bottomDockClearance,
                    highlightedTrackId = trackForPlaylistSheet?.id,
                    onOpenPlaylistSheet = { trackForPlaylistSheet = it },
                )
            }
        }
    }

    trackForPlaylistSheet?.let { selectedTrack ->
        AddToPlaylistSheet(
            track = selectedTrack,
            playlists = state.playlists,
            onDismiss = { trackForPlaylistSheet = null },
            onPlayNext = callbacks::playNext,
            onAddToQueue = callbacks::addToQueue,
            onAddToPlaylist = callbacks::addTrackToPlaylist,
            onCreatePlaylistAndAdd = callbacks::createPlaylistAndAddTrack,
            onHideSong = { track -> callbacks.hideTrack(track.id) },
            onDeleteFromDevice = { track ->
                pendingDeleteTrack = track
                trackForPlaylistSheet = null
                val deletePendingIntent = MediaStore.createDeleteRequest(
                    context.contentResolver,
                    listOf(track.contentUri),
                )
                deleteRequestLauncher.launch(
                    IntentSenderRequest.Builder(deletePendingIntent.intentSender).build()
                )
            },
            onEditMetadata = { track ->
                trackForMetadataEdit = track
            },
        )
    }

    trackForMetadataEdit?.let { editTrack ->
        EditMetadataSheet(
            track = editTrack,
            onDismiss = { trackForMetadataEdit = null },
            onMetadataSaved = { trackId, edited ->
                callbacks.onTrackMetadataUpdated(trackId, edited)
            },
        )
    }
}

@Composable
private fun SongsSubTabContent(
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    bottomDockClearance: Dp,
    highlightedTrackId: Long?,
    onOpenPlaylistSheet: (AudioTrack) -> Unit,
) {
    val listState = rememberLazyListState()
    val showRail = state.sortOption == SortOption.TITLE || state.sortOption == SortOption.ARTIST

    val indexLetters = remember(state.filteredTracks, state.sortOption) {
        state.filteredTracks.map { track ->
            val source = if (state.sortOption == SortOption.ARTIST) track.artist else track.title
            val ch = source.trim().firstOrNull()?.uppercaseChar()
            if (ch != null && ch in 'A'..'Z') ch else '#'
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (state.filteredTracks.isEmpty() && !state.isScanning) {
            EmptyLibraryPlaceholder(
                icon = Icons.Rounded.LibraryMusic,
                title = if (state.debouncedSearchQuery.isNotBlank()) "No Matching Songs" else "No Local Songs Found",
                subtitle = if (state.debouncedSearchQuery.isNotBlank()) {
                    "Try searching a different title, artist, or album."
                } else {
                    "Add FLAC, ALAC, WAV, or other audio files (15s+) and rescan in Settings."
                },
                bottomDockClearance = bottomDockClearance,
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("library_track_list"),
                contentPadding = PaddingValues(bottom = bottomDockClearance),
            ) {
                itemsIndexed(
                    items = state.filteredTracks,
                    key = { _, track -> track.id },
                ) { index, track ->
                    TrackRow(
                        track = track,
                        isActive = state.currentTrack?.id == track.id,
                        isPlaying = state.isPlaying && state.currentTrack?.id == track.id,
                        isFavorite = track.id in state.favoriteTrackIds,
                        showDivider = index < state.filteredTracks.lastIndex,
                        onClick = { callbacks.onPlayTrack(track, state.filteredTracks) },
                        onToggleFavorite = { callbacks.onToggleFavorite(track.id) },
                        onLongPress = { onOpenPlaylistSheet(track) },
                        isActionSheetOpen = highlightedTrackId == track.id,
                        isNew = track.id in state.newTrackIds,
                        endPadding = ThemeTokens.TrackRowEndPaddingForRail,
                        modifier = Modifier.animateItem(),
                    )
                }
            }

            if (showRail) {
                AlphabetIndexRail(
                    itemIndexLetters = indexLetters,
                    listState = listState,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 2.dp, bottom = bottomDockClearance),
                )
            }
        }
    }
}

@Composable
private fun ArtistsSubTabContent(
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    bottomDockClearance: Dp,
    highlightedTrackId: Long?,
    onOpenPlaylistSheet: (AudioTrack) -> Unit,
) {
    BackHandler(
        enabled = state.selectedTab == AppTab.LIBRARY &&
            state.selectedLibrarySubTab == LibrarySubTab.ARTISTS &&
            state.selectedArtistName != null,
    ) {
        callbacks.onOpenArtist(null)
    }

    AnimatedContent(
        targetState = state.selectedArtistName,
        transitionSpec = { sharedAxisTransition(forward = targetState != null) },
        label = "artist_drilldown",
    ) { openedArtist ->
        if (openedArtist == null) {
            val listState = rememberLazyListState()
            val letters = remember(state.filteredArtists) {
                state.filteredArtists.map { it.indexLetter }
            }
            Box(modifier = Modifier.fillMaxSize()) {
                if (state.filteredArtists.isEmpty()) {
                    EmptyLibraryPlaceholder(
                        icon = Icons.Rounded.Person,
                        title = "No Artists Found",
                        subtitle = "Artists from your local music library appear here.",
                        bottomDockClearance = bottomDockClearance,
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = bottomDockClearance),
                    ) {
                        itemsIndexed(
                            items = state.filteredArtists,
                            key = { _, artist -> artist.name },
                        ) { index, artist ->
                            ArtistRow(
                                artist = artist,
                                showDivider = index < state.filteredArtists.lastIndex,
                                onClick = { callbacks.onOpenArtist(artist.name) },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }

                    AlphabetIndexRail(
                        itemIndexLetters = letters,
                        listState = listState,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 2.dp, bottom = bottomDockClearance),
                    )
                }
            }
        } else {
            ArtistDetailView(
                artistName = openedArtist,
                tracks = state.selectedArtistTracks,
                state = state,
                callbacks = callbacks,
                bottomDockClearance = bottomDockClearance,
                highlightedTrackId = highlightedTrackId,
                onBack = { callbacks.onOpenArtist(null) },
                onOpenPlaylistSheet = onOpenPlaylistSheet,
            )
        }
    }
}

@Composable
private fun AlbumsSubTabContent(
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    bottomDockClearance: Dp,
    highlightedTrackId: Long?,
    onOpenPlaylistSheet: (AudioTrack) -> Unit,
) {
    BackHandler(
        enabled = state.selectedTab == AppTab.LIBRARY &&
            state.selectedLibrarySubTab == LibrarySubTab.ALBUMS &&
            state.selectedAlbumName != null,
    ) {
        callbacks.onOpenAlbum(null)
    }

    AnimatedContent(
        targetState = state.selectedAlbumName,
        transitionSpec = { sharedAxisTransition(forward = targetState != null) },
        label = "album_drilldown",
    ) { openedAlbum ->
        if (openedAlbum == null) {
            if (state.filteredAlbums.isEmpty()) {
                EmptyLibraryPlaceholder(
                    icon = Icons.Rounded.Album,
                    title = "No Albums Found",
                    subtitle = "Albums from your local audio library appear here.",
                    bottomDockClearance = bottomDockClearance,
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = ThemeTokens.ScreenHorizontalPadding,
                        end = ThemeTokens.ScreenHorizontalPadding,
                        top = 6.dp,
                        bottom = bottomDockClearance,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    items(
                        items = state.filteredAlbums,
                        key = { album -> "${album.name}__${album.artist}" },
                    ) { album ->
                        AlbumGridTile(
                            album = album,
                            onClick = { callbacks.onOpenAlbum(album.name) },
                        )
                    }
                }
            }
        } else {
            AlbumDetailView(
                albumName = openedAlbum,
                tracks = state.selectedAlbumTracks,
                state = state,
                callbacks = callbacks,
                bottomDockClearance = bottomDockClearance,
                highlightedTrackId = highlightedTrackId,
                onBack = { callbacks.onOpenAlbum(null) },
                onOpenPlaylistSheet = onOpenPlaylistSheet,
            )
        }
    }
}

@Composable
private fun FoldersSubTabContent(
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    bottomDockClearance: Dp,
    highlightedTrackId: Long?,
    onOpenPlaylistSheet: (AudioTrack) -> Unit,
) {
    BackHandler(
        enabled = state.selectedTab == AppTab.LIBRARY &&
            state.selectedLibrarySubTab == LibrarySubTab.FOLDERS &&
            state.selectedFolderPath != null,
    ) {
        callbacks.onOpenFolder(null)
    }

    AnimatedContent(
        targetState = state.selectedFolderPath,
        transitionSpec = { sharedAxisTransition(forward = targetState != null) },
        label = "folder_drilldown",
    ) { openedFolder ->
        if (openedFolder == null) {
            if (state.filteredFolders.isEmpty()) {
                EmptyLibraryPlaceholder(
                    icon = Icons.Rounded.Folder,
                    title = "No Audio Folders",
                    subtitle = "Folders containing local audio tracks appear here. Check Settings > Excluded Folders if you blacklisted folders.",
                    bottomDockClearance = bottomDockClearance,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = bottomDockClearance),
                ) {
                    itemsIndexed(
                        items = state.filteredFolders,
                        key = { _, folder -> folder.path },
                    ) { index, folder ->
                        LibraryFolderRow(
                            folder = folder,
                            showDivider = index < state.filteredFolders.lastIndex,
                            onClick = { callbacks.onOpenFolder(folder.path, folder.name) },
                            onExclude = { callbacks.excludeFolder(folder.path, folder.name) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        } else {
            DrillDownTrackList(
                title = state.selectedFolderName,
                tracks = state.selectedFolderTracks,
                state = state,
                callbacks = callbacks,
                bottomDockClearance = bottomDockClearance,
                highlightedTrackId = highlightedTrackId,
                onBack = { callbacks.onOpenFolder(null) },
                onOpenPlaylistSheet = onOpenPlaylistSheet,
            )
        }
    }
}

@Composable
private fun PlaylistsSubTabContent(
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    bottomDockClearance: Dp,
    highlightedTrackId: Long?,
    onOpenPlaylistSheet: (AudioTrack) -> Unit,
) {
    var showCreateDialog by remember { mutableStateOf(false) }

    BackHandler(
        enabled = state.selectedTab == AppTab.LIBRARY &&
            state.selectedLibrarySubTab == LibrarySubTab.PLAYLISTS &&
            (state.isLikedSongsDetailOpen || state.selectedPlaylistId != null),
    ) {
        if (state.isLikedSongsDetailOpen) {
            callbacks.onOpenLikedSongs(false)
        } else {
            callbacks.onOpenPlaylist(null)
        }
    }

    val detailKey = when {
        state.isLikedSongsDetailOpen -> "liked_songs"
        state.selectedPlaylist != null -> "playlist_${state.selectedPlaylist.id}"
        else -> null
    }

    AnimatedContent(
        targetState = detailKey,
        transitionSpec = { sharedAxisTransition(forward = targetState != null) },
        label = "playlist_drilldown",
    ) { activeDetailKey ->
        when {
            activeDetailKey == "liked_songs" -> {
                LikedSongsDetailView(
                    tracks = state.likedTracks,
                    state = state,
                    callbacks = callbacks,
                    bottomDockClearance = bottomDockClearance,
                    highlightedTrackId = highlightedTrackId,
                    onBack = { callbacks.onOpenLikedSongs(false) },
                    onOpenPlaylistSheet = onOpenPlaylistSheet,
                )
            }

            activeDetailKey != null && state.selectedPlaylist != null -> {
                PlaylistDrillDownView(
                    playlist = state.selectedPlaylist,
                    state = state,
                    callbacks = callbacks,
                    bottomDockClearance = bottomDockClearance,
                    highlightedTrackId = highlightedTrackId,
                    onBack = { callbacks.onOpenPlaylist(null) },
                    onOpenPlaylistSheet = onOpenPlaylistSheet,
                )
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("playlists_list"),
                    contentPadding = PaddingValues(bottom = bottomDockClearance),
                ) {
                    item(key = "create_playlist_cta") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = ThemeTokens.ScreenHorizontalPadding, vertical = 8.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(ThemeTokens.ElevatedSurface)
                                .tactilePress { showCreateDialog = true }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                .testTag("create_playlist_button"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(ThemeTokens.CrimsonFill),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    tint = ThemeTokens.TextPrimary,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "New Playlist",
                                    color = ThemeTokens.CrimsonText,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "Create an offline lossless playlist",
                                    color = ThemeTokens.TextSecondary,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }

                    // Pinned Liked Songs Entry at the Top of Playlists
                    item(key = "pinned_liked_songs") {
                        PinnedLikedSongsRow(
                            likedCount = state.likedTracks.size,
                            showDivider = state.filteredPlaylists.isNotEmpty(),
                            onClick = { callbacks.onOpenLikedSongs(true) },
                        )
                    }

                    if (state.filteredPlaylists.isEmpty()) {
                        item(key = "empty_playlists_state") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 36.dp, vertical = 32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.QueueMusic,
                                    contentDescription = null,
                                    tint = ThemeTokens.TextSecondary,
                                    modifier = Modifier.size(40.dp),
                                )
                                Text(
                                    text = if (state.debouncedSearchQuery.isNotBlank()) "No Matching Playlists" else "No Custom Playlists Yet",
                                    color = ThemeTokens.TextPrimary,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = "Tap New Playlist or use the ••• menu on any song to build your offline collection.",
                                    color = ThemeTokens.TextSecondary,
                                    fontSize = 14.sp,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = state.filteredPlaylists,
                            key = { _, playlist -> playlist.id },
                        ) { index, playlist ->
                            PlaylistCardRow(
                                playlist = playlist,
                                showDivider = index < state.filteredPlaylists.lastIndex,
                                onClick = { callbacks.onOpenPlaylist(playlist.id) },
                                onDelete = { callbacks.deletePlaylist(playlist.id) },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        NewPlaylistInputDialog(
            onDismiss = { showCreateDialog = false },
            onConfirm = { name ->
                callbacks.createPlaylist(name)
                showCreateDialog = false
            },
        )
    }
}

@Composable
private fun PinnedLikedSongsRow(
    likedCount: Int,
    showDivider: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .testTag("pinned_liked_songs_row"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ThemeTokens.ScreenHorizontalPadding, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                ThemeTokens.CrimsonAccent,
                                Color(0xFF7D1128),
                            )
                        )
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Favorite,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(26.dp),
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Liked Songs",
                    color = ThemeTokens.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "$likedCount ${if (likedCount == 1) "song" else "songs"} • Auto Playlist",
                    color = ThemeTokens.TextSecondary,
                    fontSize = 13.sp,
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 86.dp, end = 16.dp),
                thickness = ThemeTokens.DividerThickness,
                color = ThemeTokens.HairlineDivider,
            )
        }
    }
}

@Composable
private fun LikedSongsDetailView(
    tracks: List<AudioTrack>,
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    bottomDockClearance: Dp,
    highlightedTrackId: Long?,
    onBack: () -> Unit,
    onOpenPlaylistSheet: (AudioTrack) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("liked_songs_detail_screen"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 16.dp, top = 4.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .tactilePress(onClick = onBack)
                    .testTag("liked_songs_back_button"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = ThemeTokens.TextPrimary,
                    modifier = Modifier.size(24.dp),
                )
            }
            Text(
                text = "Playlists",
                color = ThemeTokens.CrimsonText,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.tactilePress(onClick = onBack),
            )
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(bottom = bottomDockClearance),
        ) {
            item(key = "liked_songs_hero_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ThemeTokens.ScreenHorizontalPadding, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(144.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        ThemeTokens.CrimsonAccent,
                                        Color(0xFF7D1128),
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Favorite,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(62.dp),
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = "Liked Songs",
                        color = ThemeTokens.TextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "${tracks.size} ${if (tracks.size == 1) "song" else "songs"}",
                        color = ThemeTokens.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )

                    if (tracks.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(16.dp))
                        DetailPlayShuffleRow(
                            onPlay = { callbacks.onPlayTrack(tracks.first(), tracks) },
                            onShuffle = { callbacks.onPlayShuffled(tracks) },
                            playTag = "liked_songs_play_button",
                            shuffleTag = "liked_songs_shuffle_button",
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                }
            }

            if (tracks.isEmpty()) {
                item(key = "liked_songs_empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 36.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "No Liked Songs Yet",
                            color = ThemeTokens.TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "Tap the heart button or double-tap album artwork in the player to add songs here.",
                            color = ThemeTokens.TextSecondary,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = tracks,
                    key = { _, track -> "liked_${track.id}" },
                ) { index, track ->
                    TrackRow(
                        track = track,
                        isActive = state.currentTrack?.id == track.id,
                        isPlaying = state.isPlaying && state.currentTrack?.id == track.id,
                        isFavorite = track.id in state.favoriteTrackIds,
                        showDivider = index < tracks.lastIndex,
                        onClick = { callbacks.onPlayTrack(track, tracks) },
                        onToggleFavorite = { callbacks.onToggleFavorite(track.id) },
                        onLongPress = { onOpenPlaylistSheet(track) },
                        isActionSheetOpen = highlightedTrackId == track.id,
                        isNew = track.id in state.newTrackIds,
                        endPadding = 16.dp,
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistCardRow(
    playlist: PlaylistWithTracks,
    showDivider: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showMenu by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .testTag("playlist_card_${playlist.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ThemeTokens.ScreenHorizontalPadding, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlaylistCoverCollage(
                artworks = playlist.collageArtworks,
                size = 56.dp,
                cornerRadius = 10.dp,
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.name,
                    color = ThemeTokens.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${playlist.trackCount} ${if (playlist.trackCount == 1) "song" else "songs"}",
                    color = ThemeTokens.TextSecondary,
                    fontSize = 13.sp,
                )
            }
            Box {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .tactilePress { showMenu = true }
                        .testTag("playlist_menu_button_${playlist.id}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = "Playlist options",
                        tint = ThemeTokens.TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }

                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    containerColor = ThemeTokens.ElevatedSurface,
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Delete Playlist",
                                color = ThemeTokens.CrimsonText,
                                fontWeight = FontWeight.Medium,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = ThemeTokens.CrimsonAccent,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        onClick = {
                            showMenu = false
                            onDelete()
                        },
                    )
                }
            }
        }
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 86.dp, end = 16.dp),
                thickness = ThemeTokens.DividerThickness,
                color = ThemeTokens.HairlineDivider,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaylistDrillDownView(
    playlist: PlaylistWithTracks,
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    bottomDockClearance: Dp,
    highlightedTrackId: Long?,
    onBack: () -> Unit,
    onOpenPlaylistSheet: (AudioTrack) -> Unit,
) {
    var showMenu by remember { mutableStateOf(false) }
    var isEditingOrder by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("playlist_detail_${playlist.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 8.dp, top = 4.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .tactilePress(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = ThemeTokens.TextPrimary,
                    modifier = Modifier.size(24.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.name,
                    color = ThemeTokens.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${playlist.trackCount} ${if (playlist.trackCount == 1) "song" else "songs"}",
                    color = ThemeTokens.TextSecondary,
                    fontSize = 12.sp,
                )
            }

            if (playlist.tracks.size > 1) {
                Text(
                    text = if (isEditingOrder) "Done" else "Reorder",
                    color = ThemeTokens.CrimsonText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .tactilePress { isEditingOrder = !isEditingOrder }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .testTag("playlist_reorder_toggle"),
                )
            }

            Box {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .tactilePress { showMenu = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = "Playlist options",
                        tint = ThemeTokens.TextSecondary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    containerColor = ThemeTokens.ElevatedSurface,
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Delete Playlist",
                                color = ThemeTokens.CrimsonText,
                                fontWeight = FontWeight.Medium,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = ThemeTokens.CrimsonAccent,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        onClick = {
                            showMenu = false
                            callbacks.deletePlaylist(playlist.id)
                        },
                    )
                }
            }
        }

        // Play & Shuffle buttons
        if (playlist.tracks.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ThemeTokens.ScreenHorizontalPadding, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(ThemeTokens.CrimsonFill)
                        .tactilePress { callbacks.onPlayTrack(playlist.tracks.first(), playlist.tracks) }
                        .padding(vertical = 11.dp)
                        .testTag("playlist_play_button"),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = ThemeTokens.TextPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Play",
                        color = ThemeTokens.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(ThemeTokens.ElevatedSurface)
                        .tactilePress { callbacks.onPlayShuffled(playlist.tracks) }
                        .padding(vertical = 11.dp)
                        .testTag("playlist_shuffle_button"),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = null,
                        tint = ThemeTokens.CrimsonAccent,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Shuffle",
                        color = ThemeTokens.CrimsonText,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        if (playlist.tracks.isEmpty()) {
            EmptyLibraryPlaceholder(
                icon = Icons.Rounded.QueueMusic,
                title = "Playlist Is Empty",
                subtitle = "Tap ••• on any track in Songs, Artists, Albums, or Folders to add music here.",
                bottomDockClearance = bottomDockClearance,
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(bottom = bottomDockClearance),
            ) {
                itemsIndexed(
                    items = playlist.tracks,
                    key = { _, track -> "${playlist.id}_${track.id}" },
                ) { index, track ->
                    val currentOnRemove by rememberUpdatedState {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        callbacks.removeTrackFromPlaylist(playlist.id, track.id)
                    }
                    val dismissState = rememberSwipeToDismissBoxState(
                        confirmValueChange = { value ->
                            if (value == SwipeToDismissBoxValue.EndToStart) {
                                currentOnRemove()
                                true
                            } else {
                                false
                            }
                        },
                    )

                    SwipeToDismissBox(
                        state = dismissState,
                        enableDismissFromStartToEnd = false,
                        enableDismissFromEndToStart = !isEditingOrder,
                        modifier = Modifier.animateItem(),
                        backgroundContent = {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(ThemeTokens.CrimsonFill)
                                    .padding(end = 22.dp),
                                contentAlignment = Alignment.CenterEnd,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = "Remove from playlist",
                                    tint = ThemeTokens.TextPrimary,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        },
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(ThemeTokens.OledBlack),
                        ) {
                            if (isEditingOrder) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = ThemeTokens.ScreenHorizontalPadding, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = track.title,
                                            color = ThemeTokens.TextPrimary,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = track.artist,
                                            color = ThemeTokens.TextSecondary,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .tactilePress(enabled = index > 0) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                callbacks.reorderPlaylistTracks(playlist.id, index, index - 1)
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowUp,
                                            contentDescription = "Move up",
                                            tint = if (index > 0) ThemeTokens.TextPrimary else ThemeTokens.TextSecondary.copy(alpha = 0.3f),
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .tactilePress(enabled = index < playlist.tracks.lastIndex) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                callbacks.reorderPlaylistTracks(playlist.id, index, index + 1)
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = "Move down",
                                            tint = if (index < playlist.tracks.lastIndex) ThemeTokens.TextPrimary else ThemeTokens.TextSecondary.copy(alpha = 0.3f),
                                        )
                                    }
                                }
                            } else {
                                TrackRow(
                                    track = track,
                                    isActive = state.currentTrack?.id == track.id,
                                    isPlaying = state.isPlaying && state.currentTrack?.id == track.id,
                                    isFavorite = track.id in state.favoriteTrackIds,
                                    showDivider = index < playlist.tracks.lastIndex,
                                    onClick = { callbacks.onPlayTrack(track, playlist.tracks) },
                                    onToggleFavorite = { callbacks.onToggleFavorite(track.id) },
                                    onLongPress = { onOpenPlaylistSheet(track) },
                                    isActionSheetOpen = highlightedTrackId == track.id,
                                    isNew = track.id in state.newTrackIds,
                                    endPadding = 16.dp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistRow(
    artist: ArtistGroup,
    showDivider: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Column(
        modifier = modifier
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
                .padding(
                    start = ThemeTokens.ScreenHorizontalPadding,
                    end = ThemeTokens.TrackRowEndPaddingForRail,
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
                if (artist.artworkUri != null) {
                    SubcomposeAsyncImage(
                        model = remember(artist.artworkUri) {
                            ImageRequest.Builder(context).data(artist.artworkUri).crossfade(true).build()
                        },
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                        error = {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = null,
                                tint = ThemeTokens.TextSecondary,
                                modifier = Modifier.size(22.dp),
                            )
                        },
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Person,
                        contentDescription = null,
                        tint = ThemeTokens.TextSecondary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = artist.name,
                    color = ThemeTokens.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${artist.albumCount} albums • ${artist.trackCount} songs",
                    color = ThemeTokens.TextSecondary,
                    fontSize = 13.sp,
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(
                    start = ThemeTokens.DividerIndent,
                    end = ThemeTokens.TrackRowEndPaddingForRail,
                ),
                thickness = ThemeTokens.DividerThickness,
                color = ThemeTokens.HairlineDivider,
            )
        }
    }
}

@Composable
private fun AlbumGridTile(
    album: AlbumGroup,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(ThemeTokens.ElevatedSurface),
            contentAlignment = Alignment.Center,
        ) {
            if (album.artworkUri != null) {
                SubcomposeAsyncImage(
                    model = remember(album.artworkUri) {
                        ImageRequest.Builder(context).data(album.artworkUri).crossfade(true).build()
                    },
                    contentDescription = "${album.name} cover",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    error = {
                        Icon(
                            imageVector = Icons.Rounded.Album,
                            contentDescription = null,
                            tint = ThemeTokens.TextSecondary,
                            modifier = Modifier.size(40.dp),
                        )
                    },
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Album,
                    contentDescription = null,
                    tint = ThemeTokens.TextSecondary,
                    modifier = Modifier.size(40.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = album.name,
            color = ThemeTokens.TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "${album.artist} • ${album.trackCount}",
            color = ThemeTokens.TextSecondary,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LibraryFolderRow(
    folder: AudioFolder,
    showDivider: Boolean,
    onClick: () -> Unit,
    onExclude: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showMenu by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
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
                .padding(start = ThemeTokens.ScreenHorizontalPadding, end = 8.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(ThemeTokens.ThumbSize)
                    .clip(RoundedCornerShape(ThemeTokens.ThumbCornerRadius))
                    .background(ThemeTokens.ElevatedSurface),
                contentAlignment = Alignment.Center,
            ) {
                if (folder.artworkUri != null) {
                    SubcomposeAsyncImage(
                        model = remember(folder.artworkUri) {
                            ImageRequest.Builder(context).data(folder.artworkUri).crossfade(true).build()
                        },
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                        error = {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = ThemeTokens.CrimsonAccent,
                                modifier = Modifier.size(22.dp),
                            )
                        },
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = ThemeTokens.CrimsonAccent,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.name,
                    color = ThemeTokens.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${folder.trackCount} ${if (folder.trackCount == 1) "song" else "songs"}",
                    color = ThemeTokens.TextSecondary,
                    fontSize = 13.sp,
                )
            }
            Box {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .tactilePress { showMenu = true }
                        .testTag("folder_menu_button_${folder.name}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = "Folder options",
                        tint = ThemeTokens.TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }

                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    containerColor = ThemeTokens.ElevatedSurface,
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Exclude Folder",
                                color = ThemeTokens.CrimsonText,
                                fontWeight = FontWeight.Medium,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.VisibilityOff,
                                contentDescription = null,
                                tint = ThemeTokens.CrimsonAccent,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        onClick = {
                            showMenu = false
                            onExclude()
                        },
                    )
                }
            }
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
private fun ArtistDetailView(
    artistName: String,
    tracks: List<AudioTrack>,
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    bottomDockClearance: Dp,
    highlightedTrackId: Long?,
    onBack: () -> Unit,
    onOpenPlaylistSheet: (AudioTrack) -> Unit,
) {
    val context = LocalContext.current
    val albumCount = remember(tracks) { tracks.map { it.album }.distinct().size }
    val avatarUri = remember(tracks) { tracks.firstOrNull()?.artworkUri }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("artist_detail_screen"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .tactilePress(onClick = onBack)
                    .testTag("artist_detail_back_button"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = ThemeTokens.TextPrimary,
                    modifier = Modifier.size(24.dp),
                )
            }
            Text(
                text = "Artists",
                color = ThemeTokens.CrimsonText,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.tactilePress(onClick = onBack),
            )
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(bottom = bottomDockClearance),
        ) {
            item(key = "artist_hero_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ThemeTokens.ScreenHorizontalPadding, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .clip(CircleShape)
                            .background(ThemeTokens.ElevatedSurface),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (avatarUri != null) {
                            SubcomposeAsyncImage(
                                model = remember(avatarUri) {
                                    ImageRequest.Builder(context).data(avatarUri).crossfade(true).build()
                                },
                                contentDescription = "$artistName photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                                error = {
                                    Icon(
                                        imageVector = Icons.Rounded.Person,
                                        contentDescription = null,
                                        tint = ThemeTokens.TextSecondary,
                                        modifier = Modifier.size(44.dp),
                                    )
                                },
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = null,
                                tint = ThemeTokens.TextSecondary,
                                modifier = Modifier.size(44.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = artistName,
                        color = ThemeTokens.TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = "$albumCount ${if (albumCount == 1) "album" else "albums"} • ${tracks.size} ${if (tracks.size == 1) "song" else "songs"}",
                        color = ThemeTokens.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )

                    if (tracks.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(16.dp))
                        DetailPlayShuffleRow(
                            onPlay = { callbacks.onPlayTrack(tracks.first(), tracks) },
                            onShuffle = { callbacks.onPlayShuffled(tracks) },
                            playTag = "artist_detail_play_button",
                            shuffleTag = "artist_detail_shuffle_button",
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                }
            }

            itemsIndexed(
                items = tracks,
                key = { _, track -> track.id },
            ) { index, track ->
                TrackRow(
                    track = track,
                    isActive = state.currentTrack?.id == track.id,
                    isPlaying = state.isPlaying && state.currentTrack?.id == track.id,
                    isFavorite = track.id in state.favoriteTrackIds,
                    showDivider = index < tracks.lastIndex,
                    onClick = { callbacks.onPlayTrack(track, tracks) },
                    onToggleFavorite = { callbacks.onToggleFavorite(track.id) },
                    onLongPress = { onOpenPlaylistSheet(track) },
                    isActionSheetOpen = highlightedTrackId == track.id,
                    isNew = track.id in state.newTrackIds,
                    endPadding = 16.dp,
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

@Composable
private fun AlbumDetailView(
    albumName: String,
    tracks: List<AudioTrack>,
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    bottomDockClearance: Dp,
    highlightedTrackId: Long?,
    onBack: () -> Unit,
    onOpenPlaylistSheet: (AudioTrack) -> Unit,
) {
    val context = LocalContext.current
    val coverUri = remember(tracks) { tracks.firstOrNull()?.artworkUri }
    val artistLabel = remember(tracks) {
        val artists = tracks.map { it.artist }.distinct()
        when {
            artists.isEmpty() -> "Unknown Artist"
            artists.size == 1 -> artists.first()
            else -> "Various Artists"
        }
    }
    val totalMinutes = remember(tracks) {
        (tracks.sumOf { it.durationMs } / 60_000L).coerceAtLeast(1L)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("album_detail_screen"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .tactilePress(onClick = onBack)
                    .testTag("album_detail_back_button"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = ThemeTokens.TextPrimary,
                    modifier = Modifier.size(24.dp),
                )
            }
            Text(
                text = "Albums",
                color = ThemeTokens.CrimsonText,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.tactilePress(onClick = onBack),
            )
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(bottom = bottomDockClearance),
        ) {
            item(key = "album_hero_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ThemeTokens.ScreenHorizontalPadding, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(176.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(ThemeTokens.ElevatedSurface),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (coverUri != null) {
                            SubcomposeAsyncImage(
                                model = remember(coverUri) {
                                    ImageRequest.Builder(context).data(coverUri).crossfade(true).build()
                                },
                                contentDescription = "$albumName cover",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                                error = {
                                    Icon(
                                        imageVector = Icons.Rounded.Album,
                                        contentDescription = null,
                                        tint = ThemeTokens.TextSecondary,
                                        modifier = Modifier.size(64.dp),
                                    )
                                },
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Album,
                                contentDescription = null,
                                tint = ThemeTokens.TextSecondary,
                                modifier = Modifier.size(64.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = albumName,
                        color = ThemeTokens.TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Spacer(modifier = Modifier.height(2.dp))

                    Text(
                        text = artistLabel,
                        color = ThemeTokens.CrimsonText,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = "${tracks.size} ${if (tracks.size == 1) "song" else "songs"} • $totalMinutes min",
                        color = ThemeTokens.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )

                    if (tracks.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(16.dp))
                        DetailPlayShuffleRow(
                            onPlay = { callbacks.onPlayTrack(tracks.first(), tracks) },
                            onShuffle = { callbacks.onPlayShuffled(tracks) },
                            playTag = "album_detail_play_button",
                            shuffleTag = "album_detail_shuffle_button",
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                }
            }

            itemsIndexed(
                items = tracks,
                key = { _, track -> track.id },
            ) { index, track ->
                TrackRow(
                    track = track,
                    isActive = state.currentTrack?.id == track.id,
                    isPlaying = state.isPlaying && state.currentTrack?.id == track.id,
                    isFavorite = track.id in state.favoriteTrackIds,
                    showDivider = index < tracks.lastIndex,
                    onClick = { callbacks.onPlayTrack(track, tracks) },
                    onToggleFavorite = { callbacks.onToggleFavorite(track.id) },
                    onLongPress = { onOpenPlaylistSheet(track) },
                    isActionSheetOpen = highlightedTrackId == track.id,
                    isNew = track.id in state.newTrackIds,
                    endPadding = 16.dp,
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

@Composable
private fun DetailPlayShuffleRow(
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    playTag: String,
    shuffleTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(ThemeTokens.CrimsonFill)
                .tactilePress(onClick = onPlay)
                .padding(vertical = 12.dp)
                .testTag(playTag),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = ThemeTokens.TextPrimary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Play",
                color = ThemeTokens.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(ThemeTokens.ElevatedSurface)
                .tactilePress(onClick = onShuffle)
                .padding(vertical = 12.dp)
                .testTag(shuffleTag),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Shuffle,
                contentDescription = null,
                tint = ThemeTokens.CrimsonAccent,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Shuffle",
                color = ThemeTokens.CrimsonText,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun DrillDownTrackList(
    title: String,
    tracks: List<AudioTrack>,
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    bottomDockClearance: Dp,
    highlightedTrackId: Long?,
    onBack: () -> Unit,
    onOpenPlaylistSheet: (AudioTrack) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 16.dp, top = 4.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .tactilePress(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = ThemeTokens.TextPrimary,
                    modifier = Modifier.size(24.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = ThemeTokens.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${tracks.size} songs",
                    color = ThemeTokens.TextSecondary,
                    fontSize = 12.sp,
                )
            }
            if (tracks.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(ThemeTokens.CrimsonFill)
                        .tactilePress { callbacks.onPlayTrack(tracks.first(), tracks) }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = ThemeTokens.TextPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Play",
                        color = ThemeTokens.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = bottomDockClearance),
        ) {
            itemsIndexed(
                items = tracks,
                key = { _, track -> track.id },
            ) { index, track ->
                TrackRow(
                    track = track,
                    isActive = state.currentTrack?.id == track.id,
                    isPlaying = state.isPlaying && state.currentTrack?.id == track.id,
                    isFavorite = track.id in state.favoriteTrackIds,
                    showDivider = index < tracks.lastIndex,
                    onClick = { callbacks.onPlayTrack(track, tracks) },
                    onToggleFavorite = { callbacks.onToggleFavorite(track.id) },
                    onLongPress = { onOpenPlaylistSheet(track) },
                    isActionSheetOpen = highlightedTrackId == track.id,
                    isNew = track.id in state.newTrackIds,
                    endPadding = 16.dp,
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

@Composable
private fun EmptyLibraryPlaceholder(
    icon: ImageVector,
    title: String,
    subtitle: String,
    bottomDockClearance: Dp,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 36.dp)
            .padding(bottom = bottomDockClearance * 0.5f),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ThemeTokens.TextSecondary,
                modifier = Modifier.size(44.dp),
            )
            Text(
                text = title,
                color = ThemeTokens.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = subtitle,
                color = ThemeTokens.TextSecondary,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun sharedAxisTransition(forward: Boolean) = if (forward) {
    (slideInHorizontally(animationSpec = ThemeTokens.fluidIntOffsetSpring()) { it / 3 } + fadeIn())
        .togetherWith(slideOutHorizontally(animationSpec = ThemeTokens.fluidIntOffsetSpring()) { -it / 4 } + fadeOut())
} else {
    (slideInHorizontally(animationSpec = ThemeTokens.fluidIntOffsetSpring()) { -it / 3 } + fadeIn())
        .togetherWith(slideOutHorizontally(animationSpec = ThemeTokens.fluidIntOffsetSpring()) { it / 4 } + fadeOut())
}
