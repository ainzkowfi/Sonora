package com.example.ui.components

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AudioTrack
import com.example.data.LyricCandidate
import com.example.data.LyricLine
import com.example.data.LyricsContent
import com.example.data.LyricsFinder
import com.example.data.LyricsImportResult
import com.example.data.LyricsLoader
import com.example.data.LyricsSearchResult
import com.example.ui.theme.ThemeTokens
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun LyricsView(
    currentTrackId: Long,
    lyrics: LyricsContent?,
    isLoading: Boolean,
    isPlaying: Boolean,
    positionProvider: () -> Long,
    onSeekToLine: (Long) -> Unit,
    dragPositionMs: Long? = null,
    track: AudioTrack? = null,
    lyricOffsetMs: Long = 0L,
    showOffsetControls: Boolean = false,
    onAdjustOffset: (Long) -> Unit = {},
    onResetOffset: () -> Unit = {},
    showLyricFinder: Boolean = false,
    onOpenLyricFinder: () -> Unit = {},
    onDismissLyricFinder: () -> Unit = {},
    onLyricsImported: (LyricsContent) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    var framePositionMs by remember(currentTrackId) { mutableLongStateOf(dragPositionMs ?: positionProvider()) }

    // Immediately snap lyrics back to top on song change before synced line tracking resumes
    LaunchedEffect(currentTrackId) {
        framePositionMs = dragPositionMs ?: positionProvider()
        listState.scrollToItem(0)
    }

    // 120Hz / 144Hz display-synced lyric clock while playing or actively scrubbing
    val isActivelyScrubbing = dragPositionMs != null
    LaunchedEffect(currentTrackId, lyrics, isPlaying, isActivelyScrubbing) {
        if (lyrics == null || !lyrics.isSynced) {
            framePositionMs = dragPositionMs ?: positionProvider()
            return@LaunchedEffect
        }
        if (!isPlaying && !isActivelyScrubbing) {
            framePositionMs = positionProvider()
            return@LaunchedEffect
        }
        while (true) {
            withFrameNanos {
                framePositionMs = dragPositionMs ?: positionProvider()
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("lyrics_view"),
        contentAlignment = Alignment.Center,
    ) {
        val viewportHeight = maxHeight
        val viewportHeightPx = with(density) { viewportHeight.toPx() }.coerceAtLeast(1f)
        val focalTopOffsetPx = (viewportHeightPx * 0.28f).roundToInt()

        when {
            isLoading -> {
                Text(
                    text = "Loading lyrics...",
                    color = ThemeTokens.TextSecondary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            lyrics == null || lyrics.lines.isEmpty() -> {
                Column(
                    modifier = Modifier.padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lyrics,
                        contentDescription = null,
                        tint = ThemeTokens.TextSecondary.copy(alpha = 0.65f),
                        modifier = Modifier.size(40.dp),
                    )
                    Text(
                        text = "No Lyrics Available",
                        color = ThemeTokens.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "Search LRCLIB online, embed LYRICS tags, or place a matching .lrc file alongside the song.",
                        color = ThemeTokens.TextSecondary,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                    )
                    if (track != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(Color.White.copy(alpha = 0.12f))
                                .border(
                                    width = 0.6.dp,
                                    color = Color.White.copy(alpha = 0.22f),
                                    shape = RoundedCornerShape(24.dp),
                                )
                                .tactilePress {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onOpenLyricFinder()
                                }
                                .padding(horizontal = 20.dp, vertical = 12.dp)
                                .testTag("find_lyrics_empty_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = ThemeTokens.TextPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Find Lyrics",
                                color = ThemeTokens.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            lyrics.isSynced -> {
                val activeBasePosMs = dragPositionMs ?: framePositionMs
                val effectivePositionMs = (activeBasePosMs + lyricOffsetMs).coerceAtLeast(0L)
                val activeIndex = findActiveLyricIndex(lyrics.lines, effectivePositionMs)

                // Scroll active lyric line to the upper-third focal point (~28% from top)
                LaunchedEffect(activeIndex, focalTopOffsetPx) {
                    if (activeIndex >= 0 && !listState.isScrollInProgress) {
                        val jumpDistance = kotlin.math.abs(listState.firstVisibleItemIndex - activeIndex)
                        if (dragPositionMs != null && jumpDistance > 18) {
                            listState.scrollToItem(
                                index = activeIndex,
                                scrollOffset = -focalTopOffsetPx,
                            )
                        } else {
                            listState.animateScrollToItem(
                                index = activeIndex,
                                scrollOffset = -focalTopOffsetPx,
                            )
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                            .drawWithContent {
                                drawContent()
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        0.00f to Color.Transparent,
                                        0.24f to Color.Black,
                                        0.85f to Color.Black,
                                        1.00f to Color.Transparent,
                                    ),
                                    blendMode = BlendMode.DstIn,
                                )
                            },
                        contentPadding = PaddingValues(
                            start = 8.dp,
                            end = 8.dp,
                            top = viewportHeight * 0.28f,
                            bottom = viewportHeight * 0.60f,
                        ),
                        verticalArrangement = Arrangement.spacedBy(22.dp),
                    ) {
                        itemsIndexed(
                            items = lyrics.lines,
                            key = { index, line -> "${currentTrackId}_${index}_${line.timestampMs}" },
                        ) { index, line ->
                            val isPast = activeIndex >= 0 && index < activeIndex
                            val isActive = index == activeIndex

                            SyncedLyricLineItem(
                                text = line.text,
                                isActive = isActive,
                                isPast = isPast,
                                onClick = {
                                    line.timestampMs?.let { ts ->
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSeekToLine((ts - lyricOffsetMs).coerceAtLeast(0L))
                                    }
                                },
                            )
                        }

                        if (track != null) {
                            item(key = "replace_synced_lyrics_footer") {
                                SearchAgainLyricsFooterButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onOpenLyricFinder()
                                    },
                                )
                            }
                        }
                    }

                    // Compact offset stepper tucked right below the docked top header inside the faded zone
                    AnimatedVisibility(
                        visible = showOffsetControls,
                        enter = expandVertically(animationSpec = ThemeTokens.fluidSpring()) + fadeIn(),
                        exit = shrinkVertically(animationSpec = ThemeTokens.fluidSpring()) + fadeOut(),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 6.dp),
                    ) {
                        LyricSyncOffsetBar(
                            offsetMs = lyricOffsetMs,
                            onAdjustOffset = { delta ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onAdjustOffset(delta)
                            },
                            onResetOffset = {
                                if (lyricOffsetMs != 0L) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onResetOffset()
                                }
                            },
                        )
                    }
                }
            }

            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0.00f to Color.Transparent,
                                    0.12f to Color.Black,
                                    0.85f to Color.Black,
                                    1.00f to Color.Transparent,
                                ),
                                blendMode = BlendMode.DstIn,
                            )
                        },
                    contentPadding = PaddingValues(
                        start = 8.dp,
                        end = 8.dp,
                        top = 28.dp,
                        bottom = 80.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    itemsIndexed(
                        items = lyrics.lines,
                        key = { index, _ -> "${currentTrackId}_$index" },
                    ) { _, line ->
                        Text(
                            text = line.text,
                            color = ThemeTokens.TextPrimary.copy(alpha = 0.88f),
                            fontSize = 21.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 29.sp,
                            textAlign = TextAlign.Start,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (track != null) {
                        item(key = "replace_plain_lyrics_footer") {
                            SearchAgainLyricsFooterButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onOpenLyricFinder()
                                },
                            )
                        }
                    }
                    item { Spacer(modifier = Modifier.height(24.dp)) }
                }
            }
        }
    }

    if (showLyricFinder && track != null) {
        LyricFinderModalSheet(
            track = track,
            onDismiss = onDismissLyricFinder,
            onLyricsImported = onLyricsImported,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LyricFinderModalSheet(
    track: AudioTrack,
    onDismiss: () -> Unit,
    onLyricsImported: (LyricsContent) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var titleQuery by remember(track.id) { mutableStateOf(track.title) }
    var artistQuery by remember(track.id) {
        mutableStateOf(
            track.artist
                .takeUnless { it.equals("Unknown Artist", ignoreCase = true) }
                .orEmpty()
        )
    }
    var isSearching by remember(track.id) { mutableStateOf(true) }
    var errorMessage by remember(track.id) { mutableStateOf<String?>(null) }
    var candidates by remember(track.id) { mutableStateOf<List<LyricCandidate>>(emptyList()) }
    var importingCandidateId by remember { mutableStateOf<Long?>(null) }
    var importError by remember { mutableStateOf<String?>(null) }
    var pendingBakeRequest by remember { mutableStateOf<Pair<String, LyricsContent>?>(null) }

    val writePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val pending = pendingBakeRequest
        pendingBakeRequest = null
        if (pending == null) {
            importingCandidateId = null
            return@rememberLauncherForActivityResult
        }
        val (rawLyrics, fallbackLyrics) = pending
        scope.launch {
            val resolvedLyrics = if (result.resultCode == Activity.RESULT_OK) {
                LyricsLoader.completeLyricsImportAfterPermission(
                    context = context,
                    track = track,
                    rawLyrics = rawLyrics,
                ) ?: fallbackLyrics
            } else {
                fallbackLyrics
            }
            importingCandidateId = null
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            onLyricsImported(resolvedLyrics)
            onDismiss()
        }
    }

    fun executeSearch(useExactMatch: Boolean) {
        scope.launch {
            isSearching = true
            errorMessage = null
            importError = null
            when (
                val res = LyricsFinder.searchLyrics(
                    trackName = titleQuery,
                    artistName = artistQuery,
                    albumName = if (useExactMatch) track.album else "",
                    durationMs = if (useExactMatch) track.durationMs else 0L,
                    useExactGet = useExactMatch,
                )
            ) {
                is LyricsSearchResult.Success -> {
                    candidates = res.candidates
                    errorMessage = null
                }
                is LyricsSearchResult.Error -> {
                    candidates = emptyList()
                    errorMessage = res.message
                }
            }
            isSearching = false
        }
    }

    LaunchedEffect(track.id) {
        isSearching = true
        errorMessage = null
        importError = null
        when (
            val res = LyricsFinder.searchLyrics(
                trackName = track.title,
                artistName = artistQuery,
                albumName = track.album,
                durationMs = track.durationMs,
                useExactGet = true,
            )
        ) {
            is LyricsSearchResult.Success -> {
                candidates = res.candidates
                errorMessage = null
            }
            is LyricsSearchResult.Error -> {
                candidates = emptyList()
                errorMessage = res.message
            }
        }
        isSearching = false
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ThemeTokens.ElevatedSurface,
        contentColor = ThemeTokens.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .testTag("lyric_finder_modal_sheet"),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Find Lyrics",
                        color = ThemeTokens.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Search LRCLIB & save offline",
                        color = ThemeTokens.TextSecondary,
                        fontSize = 13.sp,
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            val fieldColors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = ThemeTokens.ElevatedSurfaceSecondary,
                unfocusedContainerColor = ThemeTokens.ElevatedSurfaceSecondary,
                focusedBorderColor = ThemeTokens.CrimsonAccent,
                unfocusedBorderColor = ThemeTokens.HairlineDivider,
                focusedTextColor = ThemeTokens.TextPrimary,
                unfocusedTextColor = ThemeTokens.TextPrimary,
                focusedLabelColor = ThemeTokens.CrimsonText,
                unfocusedLabelColor = ThemeTokens.TextSecondary,
                cursorColor = ThemeTokens.CrimsonAccent,
            )

            OutlinedTextField(
                value = titleQuery,
                onValueChange = { titleQuery = it },
                label = { Text("Song Title") },
                singleLine = true,
                colors = fieldColors,
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        focusManager.clearFocus()
                        executeSearch(useExactMatch = false)
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("lyric_finder_title_input"),
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = artistQuery,
                    onValueChange = { artistQuery = it },
                    label = { Text("Artist") },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            focusManager.clearFocus()
                            executeSearch(useExactMatch = false)
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("lyric_finder_artist_input"),
                )

                Button(
                    onClick = {
                        focusManager.clearFocus()
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        executeSearch(useExactMatch = false)
                    },
                    enabled = !isSearching && (titleQuery.isNotBlank() || artistQuery.isNotBlank()),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ThemeTokens.CrimsonFill,
                        contentColor = ThemeTokens.TextPrimary,
                        disabledContainerColor = ThemeTokens.ElevatedSurfaceSecondary,
                        disabledContentColor = ThemeTokens.TextSecondary,
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .height(54.dp)
                        .testTag("lyric_finder_search_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search LRCLIB",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            if (importError != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = importError.orEmpty(),
                    color = ThemeTokens.CrimsonText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                when {
                    isSearching -> {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(
                                color = ThemeTokens.CrimsonAccent,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(32.dp),
                            )
                            Text(
                                text = "Searching LRCLIB...",
                                color = ThemeTokens.TextSecondary,
                                fontSize = 14.sp,
                            )
                        }
                    }

                    errorMessage != null -> {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = errorMessage ?: "Search failed",
                                color = ThemeTokens.TextSecondary,
                                fontSize = 14.sp,
                                textAlign = TextAlign.Center,
                            )
                            Row(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(ThemeTokens.ElevatedSurfaceSecondary)
                                    .tactilePress { executeSearch(useExactMatch = false) }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    tint = ThemeTokens.TextPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Retry",
                                    color = ThemeTokens.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }

                    candidates.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "No matching lyrics found",
                                color = ThemeTokens.TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Try trimming featured artists or parentheses from the song title.",
                                color = ThemeTokens.TextSecondary,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(
                                items = candidates,
                                key = { it.id },
                            ) { candidate ->
                                LyricCandidateCard(
                                    candidate = candidate,
                                    isImporting = importingCandidateId == candidate.id,
                                    isAnyImporting = importingCandidateId != null,
                                    onImport = {
                                        scope.launch {
                                            importingCandidateId = candidate.id
                                            importError = null
                                            when (
                                                val importResult = LyricsLoader.importLyrics(
                                                    context = context,
                                                    track = track,
                                                    candidate = candidate,
                                                )
                                            ) {
                                                is LyricsImportResult.Success -> {
                                                    importingCandidateId = null
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    onLyricsImported(importResult.lyrics)
                                                    onDismiss()
                                                }
                                                is LyricsImportResult.RequiresWritePermission -> {
                                                    if (context is Activity) {
                                                        pendingBakeRequest = importResult.rawLyrics to importResult.fallbackLyrics
                                                        writePermissionLauncher.launch(
                                                            IntentSenderRequest.Builder(
                                                                importResult.pendingIntent.intentSender
                                                            ).build()
                                                        )
                                                    } else {
                                                        importingCandidateId = null
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        onLyricsImported(importResult.fallbackLyrics)
                                                        onDismiss()
                                                    }
                                                }
                                                is LyricsImportResult.Failure -> {
                                                    importingCandidateId = null
                                                    importError = importResult.message
                                                }
                                            }
                                        }
                                    },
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
private fun LyricCandidateCard(
    candidate: LyricCandidate,
    isImporting: Boolean,
    isAnyImporting: Boolean,
    onImport: () -> Unit,
) {
    val snippet = remember(candidate.id, candidate.syncedLyrics, candidate.plainLyrics) {
        LyricsLoader.extractPreviewSnippet(
            rawLyrics = candidate.preferredRawLyrics.orEmpty(),
            maxLines = 3,
        )
    }
    val durationLabel = remember(candidate.durationSec) {
        if (candidate.durationSec <= 0) {
            null
        } else {
            val m = candidate.durationSec / 60
            val s = candidate.durationSec % 60
            String.format(Locale.US, "%d:%02d", m, s)
        }
    }
    val subtitleText = buildString {
        append(candidate.artistName)
        if (candidate.albumName.isNotBlank()) {
            append(" • ")
            append(candidate.albumName)
        }
        if (durationLabel != null) {
            append(" • ")
            append(durationLabel)
        }
    }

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
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = candidate.trackName,
                    color = ThemeTokens.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitleText,
                    color = ThemeTokens.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (candidate.isSynced) {
                            ThemeTokens.CrimsonAccent.copy(alpha = 0.16f)
                        } else {
                            Color.White.copy(alpha = 0.08f)
                        }
                    )
                    .border(
                        width = 0.6.dp,
                        color = if (candidate.isSynced) {
                            ThemeTokens.CrimsonAccent.copy(alpha = 0.50f)
                        } else {
                            Color.White.copy(alpha = 0.14f)
                        },
                        shape = RoundedCornerShape(8.dp),
                    )
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = if (candidate.isSynced) "SYNCED" else "PLAIN",
                    color = if (candidate.isSynced) ThemeTokens.CrimsonText else ThemeTokens.TextSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                )
            }
        }

        if (snippet.isNotBlank()) {
            Text(
                text = snippet,
                color = Color.White.copy(alpha = 0.74f),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (isAnyImporting && !isImporting) {
                            ThemeTokens.CrimsonFill.copy(alpha = 0.4f)
                        } else {
                            ThemeTokens.CrimsonFill
                        }
                    )
                    .clickable(enabled = !isAnyImporting, onClick = onImport)
                    .padding(horizontal = 18.dp, vertical = 9.dp)
                    .testTag("lyric_candidate_import_${candidate.id}"),
                contentAlignment = Alignment.Center,
            ) {
                if (isImporting) {
                    CircularProgressIndicator(
                        color = ThemeTokens.TextPrimary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp),
                    )
                } else {
                    Text(
                        text = "Import",
                        color = ThemeTokens.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchAgainLyricsFooterButton(
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Color.White.copy(alpha = 0.08f))
                .border(
                    width = 0.6.dp,
                    color = Color.White.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(24.dp),
                )
                .tactilePress(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .testTag("search_again_replace_lyrics_button"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = ThemeTokens.TextSecondary,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = "Wrong lyrics? Search again",
                color = ThemeTokens.TextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun SyncedLyricLineItem(
    text: String,
    isActive: Boolean,
    isPast: Boolean,
    onClick: () -> Unit,
) {
    // Pre-measure at final 26.sp Bold size and animate only GPU scale/alpha with TransformOrigin(0f, 0.5f)
    // so text never re-wraps or jitters at 120Hz.
    val targetScale = when {
        isActive -> 1.0f
        isPast -> 0.86f
        else -> 0.90f
    }
    val targetAlpha = when {
        isActive -> 1.0f
        isPast -> 0.15f
        else -> 0.45f
    }

    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = ThemeTokens.fluidSpring(),
        label = "lyric_line_scale",
    )
    val alpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = ThemeTokens.fluidSpring(),
        label = "lyric_line_alpha",
    )

    Text(
        text = text,
        color = ThemeTokens.TextPrimary,
        fontSize = 26.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 34.sp,
        textAlign = TextAlign.Start,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .graphicsLayer {
                transformOrigin = TransformOrigin(0f, 0.5f)
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            },
    )
}

@Composable
private fun LyricSyncOffsetBar(
    offsetMs: Long,
    onAdjustOffset: (Long) -> Unit,
    onResetOffset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color.Black.copy(alpha = 0.68f))
            .border(
                width = 0.6.dp,
                color = Color.White.copy(alpha = 0.16f),
                shape = RoundedCornerShape(18.dp),
            )
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .testTag("lyric_sync_offset_pill"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "-0.1s",
            color = ThemeTokens.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            style = TextStyle(fontFeatureSettings = "tnum"),
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .tactilePress { onAdjustOffset(-100L) }
                .padding(horizontal = 10.dp, vertical = 7.dp)
                .testTag("lyric_offset_minus"),
        )

        Box(
            modifier = Modifier
                .padding(horizontal = 2.dp)
                .width(1.dp)
                .height(14.dp)
                .background(Color.White.copy(alpha = 0.16f)),
        )

        Text(
            text = "Reset",
            color = if (offsetMs != 0L) ThemeTokens.CrimsonText else ThemeTokens.TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onResetOffset,
                )
                .padding(horizontal = 10.dp, vertical = 7.dp)
                .testTag("lyric_offset_reset"),
        )

        Box(
            modifier = Modifier
                .padding(horizontal = 2.dp)
                .width(1.dp)
                .height(14.dp)
                .background(Color.White.copy(alpha = 0.16f)),
        )

        Text(
            text = "+0.1s",
            color = ThemeTokens.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            style = TextStyle(fontFeatureSettings = "tnum"),
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .tactilePress { onAdjustOffset(100L) }
                .padding(horizontal = 10.dp, vertical = 7.dp)
                .testTag("lyric_offset_plus"),
        )
    }
}

private fun findActiveLyricIndex(lines: List<LyricLine>, positionMs: Long): Int {
    var active = -1
    for (i in lines.indices) {
        val ts = lines[i].timestampMs ?: continue
        if (ts <= positionMs) {
            active = i
        } else {
            break
        }
    }
    return active
}
