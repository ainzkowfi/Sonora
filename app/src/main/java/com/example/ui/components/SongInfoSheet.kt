package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AudioTrack
import com.example.data.FullTrackMetadata
import com.example.data.TagWriter
import com.example.playback.AudioSpec
import com.example.ui.theme.ThemeTokens
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongInfoSheet(
    track: AudioTrack,
    spec: AudioSpec?,
    playCount: Int,
    replayGainDb: Float?,
    onDismiss: () -> Unit,
    onEditMetadata: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val fullMetadata by produceState<FullTrackMetadata?>(
        initialValue = null,
        key1 = track.id,
        key2 = track.title,
        key3 = track.artist,
    ) {
        value = TagWriter.readTrackMetadata(context, track)
    }

    val fullPath = remember(track.folderPath, track.fileName) {
        TagWriter.resolveFullPath(track)
    }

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
        modifier = Modifier.testTag("song_info_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
        ) {
            // Header with top-right "Edit Metadata" button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = ThemeTokens.CrimsonAccent,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = fullMetadata?.title ?: track.title,
                        color = ThemeTokens.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = spec?.toDisplayLabel() ?: "Inspecting audio stream...",
                        color = ThemeTokens.CrimsonAccent,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ThemeTokens.CrimsonAccent.copy(alpha = 0.18f))
                        .tactilePress {
                            onDismiss()
                            onEditMetadata()
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("song_info_edit_metadata_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit Metadata",
                        tint = ThemeTokens.CrimsonAccent,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = "Edit Metadata",
                        color = ThemeTokens.CrimsonAccent,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Section 1: Song Metadata
            InfoSectionLabel(title = "SONG METADATA")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(ThemeTokens.ElevatedSurfaceSecondary),
            ) {
                InfoDetailRow(label = "Title", value = fullMetadata?.title ?: track.title)
                InfoDetailDivider()
                InfoDetailRow(label = "Artist", value = fullMetadata?.artist ?: track.artist)
                InfoDetailDivider()
                InfoDetailRow(label = "Album", value = fullMetadata?.album ?: track.album)
                InfoDetailDivider()
                InfoDetailRow(
                    label = "Album Artist",
                    value = fullMetadata?.albumArtist?.takeIf { it.isNotBlank() } ?: "—",
                )
                InfoDetailDivider()
                InfoDetailRow(
                    label = "Genre",
                    value = fullMetadata?.genre?.takeIf { it.isNotBlank() } ?: "—",
                )
                InfoDetailDivider()
                InfoDetailRow(
                    label = "Year",
                    value = fullMetadata?.year?.takeIf { it.isNotBlank() } ?: "—",
                )
                InfoDetailDivider()
                InfoDetailRow(
                    label = "Track Number",
                    value = fullMetadata?.trackNumber?.takeIf { it.isNotBlank() } ?: "—",
                )
                InfoDetailDivider()
                InfoDetailRow(
                    label = "Duration",
                    value = formatInfoDuration(track.durationMs),
                )
                InfoDetailDivider()
                InfoDetailRow(
                    label = "Play Count",
                    value = "$playCount ${if (playCount == 1) "play" else "plays"}",
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Section 2: File & Stream Specs
            InfoSectionLabel(title = "FILE & AUDIO DETAILS")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(ThemeTokens.ElevatedSurfaceSecondary),
            ) {
                InfoDetailRow(label = "Codec / Format", value = spec?.codec ?: "Detecting...")
                InfoDetailDivider()
                InfoDetailRow(
                    label = "Bit Depth",
                    value = spec?.bitDepth?.let { "$it-bit PCM" }
                        ?: if (spec == null) "..." else "Floating / Encoded",
                )
                InfoDetailDivider()
                InfoDetailRow(
                    label = "Sample Rate",
                    value = if (spec != null && spec.sampleRateHz > 0) {
                        "${spec.sampleRateHz} Hz (${spec.formattedSampleRate()})"
                    } else {
                        "Unknown"
                    },
                )
                InfoDetailDivider()
                InfoDetailRow(label = "Bitrate", value = spec?.formattedBitrate() ?: "Variable")
                InfoDetailDivider()
                InfoDetailRow(label = "Channels", value = spec?.formattedChannels() ?: "Unknown")
                InfoDetailDivider()
                InfoDetailRow(label = "File Size", value = spec?.formattedFileSize() ?: "Unknown")
                val gainText = replayGainDb?.let { String.format(Locale.US, "%+.2f dB", it) }
                    ?: fullMetadata?.replayGainTrack
                if (!gainText.isNullOrBlank()) {
                    InfoDetailDivider()
                    InfoDetailRow(label = "ReplayGain", value = gainText)
                }
                InfoDetailDivider()
                InfoDetailRow(
                    label = "Storage Path",
                    value = fullMetadata?.fullPath?.ifBlank { fullPath } ?: fullPath,
                )
            }
        }
    }
}

@Composable
private fun InfoSectionLabel(title: String) {
    Text(
        text = title,
        color = ThemeTokens.TextSecondary,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.6.sp,
        modifier = Modifier.padding(start = 6.dp, bottom = 6.dp),
    )
}

@Composable
private fun InfoDetailRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            color = ThemeTokens.TextSecondary,
            fontSize = 13.sp,
            modifier = Modifier.padding(end = 16.dp),
        )
        Text(
            text = value,
            color = ThemeTokens.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End,
            style = TextStyle(fontFeatureSettings = "tnum"),
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

@Composable
private fun InfoDetailDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 16.dp),
        thickness = ThemeTokens.DividerThickness,
        color = ThemeTokens.HairlineDivider,
    )
}

private fun formatInfoDuration(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}
