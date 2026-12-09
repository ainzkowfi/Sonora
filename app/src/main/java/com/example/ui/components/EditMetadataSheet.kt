package com.example.ui.components

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.AudioTrack
import com.example.data.EditableTrackMetadata
import com.example.data.MetadataCandidate
import com.example.data.MetadataFinder
import com.example.data.MetadataSearchResult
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
    val focusManager = LocalFocusManager.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var title by remember(track.id) { mutableStateOf(track.title) }
    var artist by remember(track.id) { mutableStateOf(track.artist) }
    var album by remember(track.id) { mutableStateOf(track.album) }
    var albumArtist by remember(track.id) { mutableStateOf("") }
    var trackNumber by remember(track.id) { mutableStateOf("") }
    var year by remember(track.id) { mutableStateOf("") }
    var genre by remember(track.id) { mutableStateOf("") }
    var embeddedLyrics by remember(track.id) { mutableStateOf("") }
    var stagedArtworkBytes by remember(track.id) { mutableStateOf<ByteArray?>(null) }

    val initialAutoFindQuery = remember(track.id) {
        val cleanArtist = track.artist
            .takeUnless {
                it.equals("Unknown Artist", ignoreCase = true) ||
                    it.equals("<unknown>", ignoreCase = true)
            }
            .orEmpty()
        listOf(track.title, cleanArtist)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" ")
    }
    var autoFindQuery by remember(track.id) { mutableStateOf(initialAutoFindQuery) }
    var isSearchingOnline by remember(track.id) { mutableStateOf(false) }
    var hasSearchedOnline by remember(track.id) { mutableStateOf(false) }
    var onlineSearchError by remember(track.id) { mutableStateOf<String?>(null) }
    var candidates by remember(track.id) { mutableStateOf<List<MetadataCandidate>>(emptyList()) }
    var showCandidateList by remember(track.id) { mutableStateOf(false) }
    var isDownloadingCover by remember(track.id) { mutableStateOf(false) }
    var appliedCandidateLabel by remember(track.id) { mutableStateOf<String?>(null) }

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
        year = full.year
        genre = full.genre
        embeddedLyrics = full.embeddedLyrics
        val cleanArtist = full.artist
            .takeUnless {
                it.equals("Unknown Artist", ignoreCase = true) ||
                    it.equals("<unknown>", ignoreCase = true)
            }
            .orEmpty()
        val refreshedQuery = listOf(full.title, cleanArtist)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" ")
        if (refreshedQuery.isNotEmpty()) {
            autoFindQuery = refreshedQuery
        }
        isLoadingInitial = false
    }

    fun runAutoFindSearch() {
        val query = autoFindQuery.trim()
        if (query.isEmpty()) return
        focusManager.clearFocus()
        scope.launch {
            isSearchingOnline = true
            hasSearchedOnline = true
            onlineSearchError = null
            showCandidateList = true
            when (val result = MetadataFinder.searchMetadata(query)) {
                is MetadataSearchResult.Success -> {
                    candidates = result.candidates
                    onlineSearchError = null
                }
                is MetadataSearchResult.Error -> {
                    candidates = emptyList()
                    onlineSearchError = result.message
                }
            }
            isSearchingOnline = false
        }
    }

    fun applyCandidate(candidate: MetadataCandidate) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        title = candidate.trackName
        artist = candidate.artistName
        if (candidate.collectionName.isNotBlank()) {
            album = candidate.collectionName
        }
        if (candidate.trackNumber > 0) {
            trackNumber = candidate.trackNumber.toString()
        }
        if (candidate.releaseYear.isNotBlank()) {
            year = candidate.releaseYear
        }
        if (candidate.primaryGenreName.isNotBlank()) {
            genre = candidate.primaryGenreName
        }
        if (albumArtist.isBlank()) {
            albumArtist = candidate.artistName
        }
        appliedCandidateLabel = "${candidate.trackName} — ${candidate.artistName}"
        showCandidateList = false

        val coverUrl = candidate.highResArtworkUrl.ifBlank { candidate.artworkUrl100 }
        if (coverUrl.isNotBlank()) {
            scope.launch {
                isDownloadingCover = true
                val fetched = MetadataFinder.downloadCoverBytes(coverUrl)
                    ?: candidate.artworkUrl100
                        .takeIf { it.isNotBlank() && it != coverUrl }
                        ?.let { MetadataFinder.downloadCoverBytes(it) }
                if (fetched != null) {
                    stagedArtworkBytes = fetched
                }
                isDownloadingCover = false
            }
        }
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
                when (
                    val result = TagWriter.writeAfterPermission(
                        context = context,
                        track = track,
                        edited = payload,
                        newArtworkBytes = payload.newArtworkBytes,
                    )
                ) {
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
            // Top Editor Header with Live Cover Art Preview (Existing or Newly Staged Cover)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ThemeTokens.ElevatedSurfaceSecondary)
                        .border(
                            width = 0.8.dp,
                            color = if (stagedArtworkBytes != null) {
                                ThemeTokens.CrimsonAccent.copy(alpha = 0.7f)
                            } else {
                                ThemeTokens.HairlineDivider
                            },
                            shape = RoundedCornerShape(12.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    val coverModel: Any = stagedArtworkBytes ?: track.artworkUri
                    AsyncImage(
                        model = remember(coverModel) {
                            ImageRequest.Builder(context)
                                .data(coverModel)
                                .size(256)
                                .crossfade(true)
                                .build()
                        },
                        contentDescription = "Track cover preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (isDownloadingCover) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.55f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                color = ThemeTokens.CrimsonAccent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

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
                    if (stagedArtworkBytes != null) {
                        Row(
                            modifier = Modifier.padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "New cover art staged",
                                color = ThemeTokens.CrimsonAccent,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Revert",
                                color = ThemeTokens.TextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.clickable { stagedArtworkBytes = null },
                            )
                        }
                    }
                }

                if (isLoadingInitial) {
                    CircularProgressIndicator(
                        color = ThemeTokens.CrimsonAccent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            // Sleek Auto-Find Metadata Section
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(ThemeTokens.ElevatedSurfaceSecondary)
                    .border(
                        width = 0.6.dp,
                        color = ThemeTokens.HairlineDivider,
                        shape = RoundedCornerShape(16.dp),
                    )
                    .padding(14.dp)
                    .testTag("auto_find_metadata_section"),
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
                            imageVector = Icons.Rounded.AutoFixHigh,
                            contentDescription = null,
                            tint = ThemeTokens.CrimsonAccent,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Auto-Find Metadata",
                            color = ThemeTokens.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    if (candidates.isNotEmpty()) {
                        Text(
                            text = if (showCandidateList) "Hide" else "Results (${candidates.size})",
                            color = ThemeTokens.CrimsonAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showCandidateList = !showCandidateList }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = autoFindQuery,
                        onValueChange = { autoFindQuery = it },
                        placeholder = {
                            Text(
                                text = "Search song & artist...",
                                color = ThemeTokens.TextSecondary,
                                fontSize = 13.sp,
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { runAutoFindSearch() }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = ThemeTokens.TextPrimary,
                            unfocusedTextColor = ThemeTokens.TextPrimary,
                            focusedBorderColor = ThemeTokens.CrimsonAccent,
                            unfocusedBorderColor = ThemeTokens.HairlineDivider,
                            cursorColor = ThemeTokens.CrimsonAccent,
                            focusedContainerColor = ThemeTokens.ElevatedSurface,
                            unfocusedContainerColor = ThemeTokens.ElevatedSurface,
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("auto_find_meta_query_input"),
                    )

                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            runAutoFindSearch()
                        },
                        enabled = !isSearchingOnline && autoFindQuery.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ThemeTokens.CrimsonAccent,
                            contentColor = ThemeTokens.TextPrimary,
                            disabledContainerColor = ThemeTokens.ElevatedSurface,
                            disabledContentColor = ThemeTokens.TextSecondary,
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        modifier = Modifier
                            .height(52.dp)
                            .testTag("auto_find_meta_search_button"),
                    ) {
                        if (isSearchingOnline) {
                            CircularProgressIndicator(
                                color = ThemeTokens.TextPrimary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "Search metadata",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                if (appliedCandidateLabel != null && !showCandidateList) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Applied: $appliedCandidateLabel",
                        color = ThemeTokens.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                AnimatedVisibility(
                    visible = showCandidateList,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                    ) {
                        when {
                            isSearchingOnline -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CircularProgressIndicator(
                                        color = ThemeTokens.CrimsonAccent,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = "Searching catalog...",
                                        color = ThemeTokens.TextSecondary,
                                        fontSize = 13.sp,
                                    )
                                }
                            }

                            onlineSearchError != null -> {
                                Text(
                                    text = onlineSearchError.orEmpty(),
                                    color = ThemeTokens.CrimsonAccent,
                                    fontSize = 12.5.sp,
                                    modifier = Modifier.padding(vertical = 8.dp),
                                )
                            }

                            hasSearchedOnline && candidates.isEmpty() -> {
                                Text(
                                    text = "No matching tracks found. Try simplifying your query.",
                                    color = ThemeTokens.TextSecondary,
                                    fontSize = 12.5.sp,
                                    modifier = Modifier.padding(vertical = 8.dp),
                                )
                            }

                            else -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(ThemeTokens.ElevatedSurface),
                                ) {
                                    candidates.forEachIndexed { index, candidate ->
                                        MetadataCandidateRow(
                                            candidate = candidate,
                                            onClick = { applyCandidate(candidate) },
                                        )
                                        if (index < candidates.lastIndex) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(start = 72.dp),
                                                thickness = ThemeTokens.DividerThickness,
                                                color = ThemeTokens.HairlineDivider,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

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
                Box(modifier = Modifier.weight(0.5f)) {
                    MetadataInputField(
                        label = "Track #",
                        value = trackNumber,
                        onValueChange = { trackNumber = it },
                        keyboardType = KeyboardType.Number,
                        testTag = "edit_meta_track_number",
                    )
                }
                Box(modifier = Modifier.weight(0.5f)) {
                    MetadataInputField(
                        label = "Year",
                        value = year,
                        onValueChange = { year = it },
                        keyboardType = KeyboardType.Number,
                        testTag = "edit_meta_year",
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            MetadataInputField(
                label = "Genre",
                value = genre,
                onValueChange = { genre = it },
                testTag = "edit_meta_genre",
            )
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
                            year = year.trim(),
                            newArtworkBytes = stagedArtworkBytes,
                        )
                        scope.launch {
                            isSaving = true
                            errorMessage = null
                            when (
                                val result = TagWriter.writeTrackMetadata(
                                    context = context,
                                    track = track,
                                    edited = payload,
                                    newArtworkBytes = payload.newArtworkBytes,
                                )
                            ) {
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
                    enabled = !isSaving && !isLoadingInitial && !isDownloadingCover,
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
private fun MetadataCandidateRow(
    candidate: MetadataCandidate,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    var thumbFailed by remember(candidate.artworkUrl100) { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("metadata_candidate_${candidate.trackId}"),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(ThemeTokens.ElevatedSurfaceSecondary),
            contentAlignment = Alignment.Center,
        ) {
            if (thumbFailed || candidate.artworkUrl100.isBlank()) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = ThemeTokens.TextSecondary,
                    modifier = Modifier.size(20.dp),
                )
            } else {
                AsyncImage(
                    model = remember(candidate.artworkUrl100) {
                        ImageRequest.Builder(context)
                            .data(candidate.artworkUrl100)
                            .size(192)
                            .crossfade(true)
                            .build()
                    },
                    contentDescription = "${candidate.collectionName} cover",
                    contentScale = ContentScale.Crop,
                    onError = { thumbFailed = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = candidate.trackName,
                color = ThemeTokens.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = buildString {
                    append(candidate.artistName)
                    if (candidate.collectionName.isNotBlank()) {
                        append(" • ")
                        append(candidate.collectionName)
                    }
                },
                color = ThemeTokens.TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (candidate.releaseYear.isNotBlank()) {
            Text(
                text = candidate.releaseYear,
                color = ThemeTokens.TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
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
