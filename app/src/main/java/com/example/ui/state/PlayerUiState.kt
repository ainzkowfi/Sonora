package com.example.ui.state

import android.net.Uri
import androidx.compose.runtime.Immutable
import com.example.data.AudioFolder
import com.example.data.AudioTrack
import com.example.data.EditableTrackMetadata
import com.example.data.ExcludedFolderEntity
import com.example.data.LyricsContent
import com.example.playback.AudioSpec
import com.example.playback.EqState
import com.example.playback.SleepTimerOption

enum class AppTab(val index: Int) {
    HOME(0),
    LIBRARY(1),
    EQUALIZER(2),
    SETTINGS(3);

    companion object {
        fun fromIndex(index: Int): AppTab = entries.firstOrNull { it.index == index } ?: HOME
    }
}

enum class SettingsDestination(
    val title: String,
    val subtitle: String,
) {
    HUB("Settings", "Audio transitions, library & system preferences"),
    AUDIO_PLAYBACK("Audio & Playback", "Gapless, crossfade, visualizer & ReplayGain"),
    LIBRARY_FOLDERS("Library & Folders", "Excluded folders, auto-ignore & local storage"),
    SYSTEM_POWER("System & Power", "Background survival & lossless engine"),
    APP_UPDATES("App Updates & About", "Version info & in-app release installer"),
}

sealed interface NavDestination {
    data class Tab(val tab: AppTab) : NavDestination
    data class LibraryArtist(val artistName: String) : NavDestination
    data class LibraryAlbum(val albumName: String) : NavDestination
    data class LibraryFolder(val folderPath: String, val folderName: String) : NavDestination
    data class LibraryPlaylist(val playlistId: Long) : NavDestination
    data object LibraryLikedSongs : NavDestination
    data class SettingsSubPage(val destination: SettingsDestination) : NavDestination
}

enum class LibrarySubTab(val index: Int, val label: String) {
    SONGS(0, "Songs"),
    ARTISTS(1, "Artists"),
    ALBUMS(2, "Albums"),
    FOLDERS(3, "Folders"),
    PLAYLISTS(4, "Playlists");

    companion object {
        fun fromIndex(index: Int): LibrarySubTab = entries.firstOrNull { it.index == index } ?: SONGS
    }
}

enum class SortOption(val label: String) {
    TITLE("Title"),
    ARTIST("Artist"),
    RECENTLY_ADDED("Recently Added"),
    MOST_PLAYED("Most Played"),
}

enum class RepeatModeState {
    OFF,
    ALL,
    ONE,
}

enum class VisualizerStyle(val id: String, val label: String) {
    BARS("BARS", "Mirrored Bars"),
    WAVE("WAVE", "Mirrored Wave"),
    DOTS("DOTS", "Mirrored Dots");

    companion object {
        fun fromId(id: String?): VisualizerStyle {
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: BARS
        }
    }
}

@Immutable
data class TrackTransitionState(
    val track: AudioTrack,
    val sequenceId: Int = 0,
    val direction: Int = 1,
)

@Immutable
data class ArtistGroup(
    val name: String,
    val trackCount: Int,
    val albumCount: Int,
    val artworkUri: Uri?,
    val tracks: List<AudioTrack>,
) {
    val indexLetter: Char
        get() {
            val first = name.trim().firstOrNull()?.uppercaseChar() ?: return '#'
            return if (first in 'A'..'Z') first else '#'
        }
}

@Immutable
data class AlbumGroup(
    val name: String,
    val artist: String,
    val trackCount: Int,
    val artworkUri: Uri?,
    val tracks: List<AudioTrack>,
)

@Immutable
data class PlaylistWithTracks(
    val id: Long,
    val name: String,
    val createdAt: Long,
    val tracks: List<AudioTrack>,
) {
    val trackCount: Int get() = tracks.size
    val collageArtworks: List<Uri>
        get() = tracks.map { it.artworkUri }.distinct().take(4)
}

@Immutable
data class TrackPlaySummary(
    val track: AudioTrack,
    val playCount: Int,
    val lastPlayedTimestamp: Long,
    val totalListeningDurationMs: Long,
)

@Immutable
data class FavoriteArtistSummary(
    val artistName: String,
    val totalPlays: Int,
    val totalListeningDurationMs: Long,
    val trackCount: Int,
    val artworkUri: Uri?,
)

@Immutable
data class HomePeriodStats(
    val listeningDurationMs: Long = 0L,
    val mostPlayedTracks: List<TrackPlaySummary> = emptyList(),
)

@Immutable
data class HomeStats(
    val totalTracks: Int = 0,
    val losslessTracksCount: Int = 0,
    val formatBreakdown: Map<String, Int> = emptyMap(),
    val totalListeningDurationMs: Long = 0L,
    val likedSongsCount: Int = 0,
    val favoriteTrack: TrackPlaySummary? = null,
    val favoriteArtist: FavoriteArtistSummary? = null,
    val mostPlayedTracks: List<TrackPlaySummary> = emptyList(),
    val recentlyPlayedTracks: List<TrackPlaySummary> = emptyList(),
    val last30Days: HomePeriodStats = HomePeriodStats(),
    val last7Days: HomePeriodStats = HomePeriodStats(),
)

@Immutable
data class PlayerUiState(
    val hasAudioPermission: Boolean = false,
    val isScanning: Boolean = false,
    val selectedTab: AppTab = AppTab.HOME,
    val selectedLibrarySubTab: LibrarySubTab = LibrarySubTab.SONGS,
    val settingsDestination: SettingsDestination = SettingsDestination.HUB,
    val navigationHistory: List<NavDestination> = listOf(NavDestination.Tab(AppTab.HOME)),
    val sortOption: SortOption = SortOption.TITLE,
    val tracks: List<AudioTrack> = emptyList(),
    val filteredTracks: List<AudioTrack> = emptyList(),
    val filteredArtists: List<ArtistGroup> = emptyList(),
    val filteredAlbums: List<AlbumGroup> = emptyList(),
    val filteredFolders: List<AudioFolder> = emptyList(),
    val filteredPlaylists: List<PlaylistWithTracks> = emptyList(),
    val likedTracks: List<AudioTrack> = emptyList(),
    val isLikedSongsDetailOpen: Boolean = false,
    val searchQuery: String = "",
    val debouncedSearchQuery: String = "",
    val showFavoritesOnly: Boolean = false,
    val folders: List<AudioFolder> = emptyList(),
    val allDeviceFolders: List<AudioFolder> = emptyList(),
    val excludedFolders: List<ExcludedFolderEntity> = emptyList(),
    val playlists: List<PlaylistWithTracks> = emptyList(),
    val selectedArtistName: String? = null,
    val selectedArtistTracks: List<AudioTrack> = emptyList(),
    val selectedAlbumName: String? = null,
    val selectedAlbumTracks: List<AudioTrack> = emptyList(),
    val selectedFolderPath: String? = null,
    val selectedFolderName: String = "",
    val selectedFolderTracks: List<AudioTrack> = emptyList(),
    val selectedPlaylistId: Long? = null,
    val selectedPlaylist: PlaylistWithTracks? = null,
    val favoriteTrackIds: Set<Long> = emptySet(),
    val homeStats: HomeStats = HomeStats(),
    val currentTrack: AudioTrack? = null,
    val trackTransitionState: TrackTransitionState? = null,
    val trackTransitionSequence: Int = 0,
    val queue: List<AudioTrack> = emptyList(),
    val currentQueueIndex: Int = -1,
    val trackTransitionDirection: Int = 1,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatModeState = RepeatModeState.ALL,
    val activeAudioSpec: AudioSpec? = null,
    val lyrics: LyricsContent? = null,
    val isLoadingLyrics: Boolean = false,
    val isLyricsExpanded: Boolean = false,
    val eqState: EqState = EqState(),
    val isIgnoringBatteryOptimizations: Boolean = true,
    val replayGainEnabled: Boolean = true,
    val bluetoothAutoResumeEnabled: Boolean = false,
    val autoIgnoreSystemAudioEnabled: Boolean = true,
    val gaplessPlaybackEnabled: Boolean = true,
    val crossfadeDurationSec: Int = 0,
    val playPauseFadeEnabled: Boolean = true,
    val playPauseFadeMs: Int = 350,
    val sleepTimerOption: SleepTimerOption = SleepTimerOption.OFF,
    val sleepTimerRemainingMs: Long = 0L,
    val activeReplayGainDb: Float? = null,
    val trackLyricOffsets: Map<Long, Long> = emptyMap(),
    val activeLyricOffsetMs: Long = 0L,
    val hiddenTrackIds: Set<Long> = emptySet(),
    val newTrackIds: Set<Long> = emptySet(),
    val trackPlayCounts: Map<Long, Int> = emptyMap(),
    val hasLoadedSettings: Boolean = false,
    val hasPromptedBackgroundUsage: Boolean = false,
    val coverVisualizerEnabled: Boolean = true,
    val visualizerStyle: VisualizerStyle = VisualizerStyle.BARS,
)

@Immutable
interface PlayerCallbacks {
    fun onAudioPermissionResult(granted: Boolean)
    fun onSelectTab(tab: AppTab)
    fun onSelectLibrarySubTab(subTab: LibrarySubTab)
    fun onSelectSortOption(sortOption: SortOption)
    fun onRefreshLibrary()
    fun onSearchQueryChange(query: String)
    fun onToggleFavoritesFilter()
    fun onToggleFavorite(trackId: Long)
    fun onAddFavorite(trackId: Long)
    fun onOpenLikedSongs(open: Boolean)
    fun onOpenArtist(artistName: String?)
    fun onOpenAlbum(albumName: String?)
    fun onOpenFolder(folderPath: String?, folderName: String = "")
    fun onOpenPlaylist(playlistId: Long?)
    fun createPlaylist(name: String)
    fun createPlaylistAndAddTrack(name: String, trackId: Long)
    fun deletePlaylist(playlistId: Long)
    fun addTrackToPlaylist(playlistId: Long, trackId: Long)
    fun removeTrackFromPlaylist(playlistId: Long, trackId: Long)
    fun reorderPlaylistTracks(playlistId: Long, fromIndex: Int, toIndex: Int)
    fun excludeFolder(folderPath: String, folderName: String = "")
    fun includeFolder(folderPath: String)
    fun onPlayTrack(track: AudioTrack, sourceList: List<AudioTrack>)
    fun onPlayShuffled(sourceList: List<AudioTrack>)
    fun onPlayQueueIndex(index: Int)
    fun moveQueueItem(fromIndex: Int, toIndex: Int)
    fun playNext(track: AudioTrack)
    fun addToQueue(track: AudioTrack)
    fun hideTrack(trackId: Long)
    fun onTrackDeletedFromDevice(trackId: Long)
    fun onTrackMetadataUpdated(trackId: Long, edited: EditableTrackMetadata)
    fun onTogglePlayPause()
    fun onSkipNext()
    fun onSkipPrevious()
    fun onSeekTo(positionMs: Long)
    fun onToggleShuffle()
    fun onCycleRepeatMode()
    fun onToggleLyrics()
    fun onCloseLyrics()
    fun onLyricsImported(trackId: Long, lyrics: LyricsContent)
    fun adjustLyricOffset(trackId: Long, deltaMs: Long)
    fun resetLyricOffset(trackId: Long)
    fun setSleepTimer(option: SleepTimerOption)
    fun setReplayGainEnabled(enabled: Boolean)
    fun setBluetoothAutoResumeEnabled(enabled: Boolean)
    fun setAutoIgnoreSystemAudioEnabled(enabled: Boolean)
    fun setGaplessPlaybackEnabled(enabled: Boolean)
    fun setCrossfadeDurationSec(seconds: Int)
    fun setPlayPauseFadeEnabled(enabled: Boolean)
    fun setPlayPauseFadeMs(durationMs: Int)
    fun onSetDirectBypassEnabled(enabled: Boolean)
    fun onSetEqEnabled(enabled: Boolean)
    fun onSetEqBandLevel(bandIndex: Short, levelMb: Short)
    fun onApplyEqPreset(presetIndex: Int)
    fun onSetBassToneDb(gainDb: Float)
    fun onSetTrebleToneDb(gainDb: Float)
    fun onSetPreampGainDb(gainDb: Float)
    fun onSetChannelBalance(balance: Float)
    fun onSetReverbMix(mix: Float)
    fun onSetReverbRoomSize(roomSize: Float)
    fun onSetReverbDamping(damping: Float)
    fun onSetReverbStereoWidth(width: Float)
    fun onSetPlaybackSpeed(speed: Float)
    fun onResetEqFlat()
    fun onRefreshBatteryStatus()
    fun onRequestIgnoreBatteryOptimizations()
    fun markBackgroundUsagePrompted()
    fun setCoverVisualizerEnabled(enabled: Boolean)
    fun setVisualizerStyle(style: VisualizerStyle)
    fun onSelectSettingsDestination(destination: SettingsDestination)
    fun onNavigateBack()
    fun getLastSeenHomeStat(key: String): Int?
    fun markHomeStatSeen(key: String, value: Int)
}
