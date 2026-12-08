package com.example.ui.components

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.data.AudioTrack
import com.example.ui.state.PlaylistWithTracks
import com.example.ui.theme.ThemeTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(
    track: AudioTrack,
    playlists: List<PlaylistWithTracks>,
    onDismiss: () -> Unit,
    onPlayNext: (AudioTrack) -> Unit,
    onAddToQueue: (AudioTrack) -> Unit,
    onAddToPlaylist: (playlistId: Long, trackId: Long) -> Unit,
    onCreatePlaylistAndAdd: (name: String, trackId: Long) -> Unit,
    onHideSong: (AudioTrack) -> Unit,
    onDeleteFromDevice: (AudioTrack) -> Unit,
    onEditMetadata: (AudioTrack) -> Unit = {},
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    var showNewPlaylistDialog by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ThemeTokens.ElevatedSurface,
        contentColor = ThemeTokens.TextPrimary,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                color = ThemeTokens.TextSecondary.copy(alpha = 0.45f),
            )
        },
        modifier = Modifier.testTag("add_to_playlist_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 18.dp),
        ) {
            // Selected track preview header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ThemeTokens.ElevatedSurfaceSecondary),
                    contentAlignment = Alignment.Center,
                ) {
                    SubcomposeAsyncImage(
                        model = remember(track.artworkUri) {
                            ImageRequest.Builder(context)
                                .data(track.artworkUri)
                                .crossfade(true)
                                .build()
                        },
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                        error = {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = ThemeTokens.TextSecondary,
                                modifier = Modifier.size(22.dp),
                            )
                        },
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        color = ThemeTokens.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${track.artist} • ${track.album}",
                        color = ThemeTokens.TextSecondary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Side-by-side Queue Actions: Play Next & Add to Queue
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(ThemeTokens.ElevatedSurfaceSecondary)
                        .tactilePress {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onPlayNext(track)
                            onDismiss()
                        }
                        .padding(horizontal = 12.dp, vertical = 13.dp)
                        .testTag("track_action_play_next"),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                        contentDescription = null,
                        tint = ThemeTokens.CrimsonAccent,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Play Next",
                        color = ThemeTokens.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(ThemeTokens.ElevatedSurfaceSecondary)
                        .tactilePress {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onAddToQueue(track)
                            onDismiss()
                        }
                        .padding(horizontal = 12.dp, vertical = 13.dp)
                        .testTag("track_action_add_to_queue"),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                        contentDescription = null,
                        tint = ThemeTokens.CrimsonAccent,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Add to Queue",
                        color = ThemeTokens.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "ADD TO PLAYLIST",
                color = ThemeTokens.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.6.sp,
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 2.dp),
            )

            // Crimson '+ New Playlist' CTA
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(ThemeTokens.ElevatedSurfaceSecondary)
                    .tactilePress { showNewPlaylistDialog = true }
                    .padding(horizontal = 16.dp, vertical = 13.dp)
                    .testTag("add_to_playlist_new_button"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ThemeTokens.CrimsonAccent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = ThemeTokens.TextPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "New Playlist",
                    color = ThemeTokens.CrimsonAccent,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            if (playlists.isNotEmpty()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                ) {
                    itemsIndexed(
                        items = playlists,
                        key = { _, playlist -> playlist.id },
                    ) { index, playlist ->
                        val alreadyAdded = playlist.tracks.any { it.id == track.id }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onAddToPlaylist(playlist.id, track.id)
                                    onDismiss()
                                }
                                .padding(horizontal = 20.dp, vertical = 9.dp)
                                .testTag("sheet_playlist_row_${playlist.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PlaylistCoverCollage(
                                artworks = playlist.collageArtworks,
                                size = 42.dp,
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = playlist.name,
                                    color = ThemeTokens.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${playlist.trackCount} ${if (playlist.trackCount == 1) "song" else "songs"}",
                                    color = ThemeTokens.TextSecondary,
                                    fontSize = 12.sp,
                                )
                            }
                            if (alreadyAdded) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Already in playlist",
                                    tint = ThemeTokens.CrimsonAccent,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        if (index < playlists.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 74.dp, end = 20.dp),
                                thickness = ThemeTokens.DividerThickness,
                                color = ThemeTokens.HairlineDivider,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "LIBRARY & FILE",
                color = ThemeTokens.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.6.sp,
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(ThemeTokens.ElevatedSurfaceSecondary),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tactilePress {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onDismiss()
                            onEditMetadata(track)
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("track_action_edit_metadata"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        tint = ThemeTokens.TextPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Edit Metadata",
                        color = ThemeTokens.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }

                HorizontalDivider(
                    modifier = Modifier.padding(start = 48.dp),
                    thickness = ThemeTokens.DividerThickness,
                    color = ThemeTokens.HairlineDivider,
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tactilePress {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onHideSong(track)
                            onDismiss()
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("track_action_hide_song"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VisibilityOff,
                        contentDescription = null,
                        tint = ThemeTokens.TextPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Hide Song",
                        color = ThemeTokens.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }

                HorizontalDivider(
                    modifier = Modifier.padding(start = 48.dp),
                    thickness = ThemeTokens.DividerThickness,
                    color = ThemeTokens.HairlineDivider,
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tactilePress {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onDeleteFromDevice(track)
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("track_action_delete_from_device"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = ThemeTokens.CrimsonAccent,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Delete from Device",
                        color = ThemeTokens.CrimsonAccent,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }

    if (showNewPlaylistDialog) {
        NewPlaylistInputDialog(
            onDismiss = { showNewPlaylistDialog = false },
            onConfirm = { name ->
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onCreatePlaylistAndAdd(name, track.id)
                showNewPlaylistDialog = false
                onDismiss()
            },
        )
    }
}

@Composable
fun NewPlaylistInputDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var playlistName by remember { mutableStateOf("") }
    val canSave = playlistName.trim().isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ThemeTokens.ElevatedSurface,
        titleContentColor = ThemeTokens.TextPrimary,
        textContentColor = ThemeTokens.TextSecondary,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = "New Playlist",
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            OutlinedTextField(
                value = playlistName,
                onValueChange = { playlistName = it },
                singleLine = true,
                placeholder = {
                    Text(
                        text = "Playlist Name",
                        color = ThemeTokens.TextSecondary,
                    )
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = ThemeTokens.TextPrimary,
                    unfocusedTextColor = ThemeTokens.TextPrimary,
                    focusedBorderColor = ThemeTokens.CrimsonAccent,
                    unfocusedBorderColor = ThemeTokens.HairlineDivider,
                    cursorColor = ThemeTokens.CrimsonAccent,
                    focusedContainerColor = ThemeTokens.ElevatedSurfaceSecondary,
                    unfocusedContainerColor = ThemeTokens.ElevatedSurfaceSecondary,
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("new_playlist_dialog_input"),
            )
        },
        confirmButton = {
            Button(
                onClick = { if (canSave) onConfirm(playlistName.trim()) },
                enabled = canSave,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ThemeTokens.CrimsonAccent,
                    contentColor = ThemeTokens.TextPrimary,
                    disabledContainerColor = ThemeTokens.ElevatedSurfaceSecondary,
                    disabledContentColor = ThemeTokens.TextSecondary,
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("new_playlist_dialog_create_button"),
            ) {
                Text(
                    text = "Create",
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "Cancel",
                    color = ThemeTokens.TextSecondary,
                    fontWeight = FontWeight.Medium,
                )
            }
        },
    )
}

@Composable
fun PlaylistCoverCollage(
    artworks: List<Uri>,
    size: Dp,
    cornerRadius: Dp = 10.dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(ThemeTokens.ElevatedSurfaceSecondary),
        contentAlignment = Alignment.Center,
    ) {
        when {
            artworks.isEmpty() -> {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                    contentDescription = null,
                    tint = ThemeTokens.CrimsonAccent,
                    modifier = Modifier.size(size * 0.45f),
                )
            }
            artworks.size < 4 -> {
                SubcomposeAsyncImage(
                    model = remember(artworks.first()) {
                        ImageRequest.Builder(context)
                            .data(artworks.first())
                            .crossfade(true)
                            .build()
                    },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    error = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = null,
                            tint = ThemeTokens.CrimsonAccent,
                            modifier = Modifier.size(size * 0.45f),
                        )
                    },
                )
            }
            else -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        CollageTile(uri = artworks[0], modifier = Modifier.weight(1f).fillMaxSize())
                        CollageTile(uri = artworks[1], modifier = Modifier.weight(1f).fillMaxSize())
                    }
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        CollageTile(uri = artworks[2], modifier = Modifier.weight(1f).fillMaxSize())
                        CollageTile(uri = artworks[3], modifier = Modifier.weight(1f).fillMaxSize())
                    }
                }
            }
        }
    }
}

@Composable
private fun CollageTile(
    uri: Uri,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    SubcomposeAsyncImage(
        model = remember(uri) {
            ImageRequest.Builder(context).data(uri).crossfade(true).build()
        },
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier,
        error = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ThemeTokens.ElevatedSurfaceSecondary),
            )
        },
    )
}
