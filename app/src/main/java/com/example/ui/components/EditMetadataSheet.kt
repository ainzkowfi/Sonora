package com.example.ui.components

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AudioTrack
import com.example.data.EditableTrackMetadata
import com.example.data.TagWriteResult
import com.example.data.TagWriter
import com.example.ui.theme.ThemeTokens
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditMetadataSheet(
    track: AudioTrack,
    onDismiss: () -> Unit,
    onMetadataSaved: (trackId: Long, edited: EditableTrackMetadata) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var title by remember(track.id) { mutableStateOf(track.title) }
    var artist by remember(track.id) { mutableStateOf(track.artist) }
    var album by remember(track.id) { mutableStateOf(track.album) }
    var albumArtist by remember(track.id) { mutableStateOf("") }
    var trackNumber by remember(track.id) { mutableStateOf("") }
    var genre by remember(track.id) { mutableStateOf("") }
    var embeddedLyrics by remember(track.id) { mutableStateOf("") }

    var isLoadingInitial by remember(track.id) { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var pendingSavePayload by remember { mutableStateOf<EditableTrackMetadata?>(null) }

    LaunchedEffect(track.id) {
        isLoadingInitial = true
        val full = TagWriter.readTrackMetadata(context, track)
        title = full.title
        artist = full.artist
        album = full.album
        albumArtist = full.albumArtist
        trackNumber = full.trackNumber
        genre = full.genre
        embeddedLyrics = full.embeddedLyrics
        isLoadingInitial = false
    }

    val writePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { activityResult ->
        val payload = pendingSavePayload
        pendingSavePayload = null
        if (activityResult.resultCode == Activity.RESULT_OK && payload != null) {
            scope.launch {
                isSaving = true
                errorMessage = null
                when (val result = TagWriter.writeAfterPermission(context, track, payload)) {
                    is TagWriteResult.Success -> {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onMetadataSaved(track.id, result.edited)
                        onDismiss()
                    }
                    is TagWriteResult.Error -> {
                        errorMessage = result.message
                    }
                    is TagWriteResult.RequiresWritePermission -> {
                        errorMessage = "Write permission was not granted for this file."
                    }
                }
                isSaving = false
            }
        } else {
            isSaving = false
            if (activityResult.resultCode != Activity.RESULT_OK) {
                errorMessage = "File write permission canceled."
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isSaving) onDismiss() },
        sheetState = sheetState,
        containerColor = ThemeTokens.ElevatedSurface,
        contentColor = ThemeTokens.TextPrimary,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                color = ThemeTokens.TextSecondary.copy(alpha = 0.45f),
            )
        },
        modifier = Modifier.testTag("edit_metadata_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Edit Metadata",
                        color = ThemeTokens.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = track.fileName,
                        color = ThemeTokens.TextSecondary,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (isLoadingInitial) {
                    CircularProgressIndicator(
                        color = ThemeTokens.CrimsonAccent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            MetadataInputField(
                label = "Title",
                value = title,
                onValueChange = { title = it },
                testTag = "edit_meta_title",
            )
            Spacer(modifier = Modifier.height(10.dp))
            MetadataInputField(
                label = "Artist",
                value = artist,
                onValueChange = { artist = it },
                testTag = "edit_meta_artist",
            )
            Spacer(modifier = Modifier.height(10.dp))
            MetadataInputField(
                label = "Album",
                value = album,
                onValueChange = { album = it },
                testTag = "edit_meta_album",
            )
            Spacer(modifier = Modifier.height(10.dp))
            MetadataInputField(
                label = "Album Artist",
                value = albumArtist,
                onValueChange = { albumArtist = it },
                testTag = "edit_meta_album_artist",
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(modifier = Modifier.weight(0.42f)) {
                    MetadataInputField(
                        label = "Track #",
                        value = trackNumber,
                        onValueChange = { trackNumber = it },
                        keyboardType = KeyboardType.Number,
                        testTag = "edit_meta_track_number",
                    )
                }
                Box(modifier = Modifier.weight(0.58f)) {
                    MetadataInputField(
                        label = "Genre",
                        value = genre,
                        onValueChange = { genre = it },
                        testTag = "edit_meta_genre",
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            MetadataInputField(
                label = "Embedded Lyrics (LRC or Plain Text)",
                value = embeddedLyrics,
                onValueChange = { embeddedLyrics = it },
                singleLine = false,
                minLines = 4,
                maxLines = 8,
                testTag = "edit_meta_lyrics",
            )

            errorMessage?.let { err ->
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = err,
                    color = ThemeTokens.CrimsonAccent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            color = ThemeTokens.CrimsonAccent.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(10.dp),
                        )
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onDismiss,
                    enabled = !isSaving,
                ) {
                    Text(
                        text = "Cancel",
                        color = ThemeTokens.TextSecondary,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        val payload = EditableTrackMetadata(
                            title = title.trim().ifEmpty { track.title },
                            artist = artist.trim().ifEmpty { track.artist },
                            album = album.trim().ifEmpty { track.album },
                            albumArtist = albumArtist.trim(),
                            trackNumber = trackNumber.trim(),
                            genre = genre.trim(),
                            embeddedLyrics = embeddedLyrics,
                        )
                        scope.launch {
                            isSaving = true
                            errorMessage = null
                            when (val result = TagWriter.writeTrackMetadata(context, track, payload)) {
                                is TagWriteResult.Success -> {
                                    isSaving = false
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onMetadataSaved(track.id, result.edited)
                                    onDismiss()
                                }
                                is TagWriteResult.RequiresWritePermission -> {
                                    pendingSavePayload = payload
                                    writePermissionLauncher.launch(
                                        IntentSenderRequest.Builder(result.pendingIntent.intentSender).build()
                                    )
                                }
                                is TagWriteResult.Error -> {
                                    isSaving = false
                                    errorMessage = result.message
                                }
                            }
                        }
                    },
                    enabled = !isSaving && !isLoadingInitial,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ThemeTokens.CrimsonAccent,
                        contentColor = ThemeTokens.TextPrimary,
                        disabledContainerColor = ThemeTokens.ElevatedSurfaceSecondary,
                        disabledContentColor = ThemeTokens.TextSecondary,
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("edit_meta_save_button"),
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            color = ThemeTokens.TextPrimary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = if (isSaving) "Saving..." else "Save Tags",
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun MetadataInputField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    testTag: String,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = 1,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = {
            Text(
                text = label,
                color = ThemeTokens.TextSecondary,
                fontSize = 12.sp,
            )
        },
        singleLine = singleLine,
        minLines = minLines,
        maxLines = maxLines,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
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
            .testTag(testTag),
    )
}
