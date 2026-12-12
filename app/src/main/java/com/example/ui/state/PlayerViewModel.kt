package com.example.ui.state

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.example.data.AppDatabase
import com.example.data.AppSettingsEntity
import com.example.data.AudioFolder
import com.example.data.AudioTrack
import com.example.data.EditableTrackMetadata
import com.example.data.ExcludedFolderEntity
import com.example.data.LibraryPreferencesRepository
import com.example.data.LyricsContent
import com.example.data.LyricsLoader
import com.example.data.MediaStoreScanner
import com.example.data.PlaylistEntity
import com.example.data.PlaylistTrackCrossRef
import com.example.data.TrackOverrideEntity
import com.example.data.TrackPlaybackStatsEntity
import com.example.playback.AudioEffectsManager
import com.example.playback.AudioSpecReader
import com.example.playback.EqState
import com.example.playback.PlaybackRuntimeInfo
import com.example.playback.PlaybackService
import com.example.playback.SleepTimerOption
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@OptIn(FlowPreview::class)
class PlayerViewModel(application: Application) : AndroidViewModel(application), PlayerCallbacks {

    private val appContext = application.applicationContext
    private val repository = LibraryPreferencesRepository(AppDatabase.getInstance(appContext))
    private val effectsManager = AudioEffectsManager.getInstance(appContext)

    private val _searchQueryFlow = MutableStateFlow("")
    private val mediaStoreRefreshFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var mediaStoreObserver: ContentObserver? = null

    private val _uiState = MutableStateFlow(
        PlayerUiState(
            hasAudioPermission = isAudioPermissionGranted(),
            isIgnoringBatteryOptimizations = AudioEffectsManager.isIgnoringBatteryOptimizations(appContext),
        )
    )
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null

    private var allScannedTracks: List<AudioTrack> = emptyList()
    private var allDeviceFoldersCache: List<AudioFolder> = emptyList()
    private var excludedFolderPaths: Set<String> = emptySet()
    private var hiddenTrackIdsSet: Set<Long> = emptySet()
    private var autoIgnoreSystemAudio: Boolean = true
    private var hasReceivedInitialSettings: Boolean = false
    private var statsMap: Map<Long, TrackPlaybackStatsEntity> = emptyMap()
    private var rawPlaylists: List<PlaylistEntity> = emptyList()
    private var rawPlaylistRefs: List<PlaylistTrackCrossRef> = emptyList()
    private var trackOverridesMap: Map<Long, TrackOverrideEntity> = emptyMap()

    private var activeTrackMetadataJob: Job? = null
    private var libraryScanJob: Job? = null
    private var positionTickerJob: Job? = null
    private var pendingLibraryRefresh: Boolean = false
    private var pendingLibraryRefreshSpinner: Boolean = false
    private var pendingRescanAfterActive: Boolean = false
    private var attemptedColdRestore: Boolean = false
    private var userInteractedBeforeColdRestore: Boolean = false
    private val pendingSkipDirections = ArrayDeque<Int>()
    private var transitionSequenceCounter: Int = 0
    private val pendingControllerActions = mutableListOf<(MediaController) -> Unit>()
    private var isConnectingController: Boolean = false

    private var pendingSeekPositionMs: Long? = null
    private var lastExplicitSeekTargetMs: Long = 0L
    private var lastExplicitSeekElapsedMs: Long = 0L
    private val lastSeenHomeStatCounters = HashMap<String, Int>()

    @Volatile
    private var anchorPositionMs: Long = 0L

    @Volatile
    private var anchorElapsedRealtimeMs: Long = 0L

    private val controllerListener = object : MediaController.Listener {
        override fun onDisconnected(controller: MediaController) {
            if (mediaController === controller) {
                controller.removeListener(playerListener)
                mediaController = null
                controllerFuture?.let { MediaController.releaseFuture(it) }
                controllerFuture = null
                isConnectingController = false
                anchorPositionMs = _uiState.value.positionMs
                _uiState.update { it.copy(isPlaying = false) }
            }
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            syncAnchorFromPlayer()
            val controller = mediaController
            val effectivePlaying = if (controller != null) {
                resolveEffectivePlaying(controller)
            } else {
                isPlaying
            }
            if (effectivePlaying) {
                pendingSeekPositionMs = null
            }
            _uiState.update { it.copy(isPlaying = effectivePlaying) }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val currentId = _uiState.value.currentTrack?.id
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED &&
                mediaItem != null &&
                mediaItem.mediaId.toLongOrNull() == currentId
            ) {
                return
            }
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
            ) {
                userInteractedBeforeColdRestore = true
            }
            pendingSeekPositionMs = null
            lastExplicitSeekElapsedMs = 0L
            lastExplicitSeekTargetMs = 0L
            syncActiveTrackFromPlayer(reason = reason)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            syncAnchorFromPlayer()
            val player = mediaController ?: return
            val duration = player.duration.takeIf { it > 0L } ?: _uiState.value.currentTrack?.durationMs ?: 0L
            val resolvedPos = resolvePositionWithSeekGrace(player)
            _uiState.update {
                it.copy(
                    isPlaying = resolveEffectivePlaying(player),
                    durationMs = duration,
                    positionMs = resolvedPos,
                )
            }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            _uiState.update { it.copy(shuffleEnabled = shuffleModeEnabled) }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            _uiState.update { it.copy(repeatMode = mapRepeatMode(repeatMode)) }
        }
    }

    init {
        connectMediaController()
        observeDebouncedSearch()
        observeMediaStoreChanges()
        observePreferencesStatsPlaylistsAndEffects()
        startPositionTicker()
        if (_uiState.value.hasAudioPermission) {
            onRefreshLibrary()
        }
    }

    private fun isAudioPermissionGranted(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_MEDIA_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun connectMediaController() {
        if (mediaController?.isConnected == true || isConnectingController) return
        isConnectingController = true
        val sessionToken = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val future = MediaController.Builder(appContext, sessionToken)
            .setListener(controllerListener)
            .buildAsync()
        controllerFuture = future
        future.addListener(
            {
                isConnectingController = false
                runCatching { future.get() }.onSuccess { controller ->
                    mediaController = controller
                    controller.addListener(playerListener)
                    syncFullControllerState(controller)
                    purgeDisallowedFromPlayer()
                    maybeRestoreLastPlaybackSnapshot()
                    if (pendingControllerActions.isNotEmpty()) {
                        val queued = pendingControllerActions.toList()
                        pendingControllerActions.clear()
                        queued.forEach { action -> action(controller) }
                    }
                }.onFailure {
                    controllerFuture = null
                    pendingControllerActions.clear()
                }
            },
            ContextCompat.getMainExecutor(appContext),
        )
    }

    private inline fun withConnectedController(crossinline block: (MediaController) -> Unit) {
        val current = mediaController
        if (current != null && current.isConnected) {
            block(current)
            return
        }
        if (current != null && !current.isConnected) {
            current.removeListener(playerListener)
            mediaController = null
            controllerFuture?.let { MediaController.releaseFuture(it) }
            controllerFuture = null
        }
        pendingControllerActions.add { connected -> block(connected) }
        connectMediaController()
    }

    private fun observeDebouncedSearch() {
        viewModelScope.launch {
            _searchQueryFlow
                .debounce(300L)
                .distinctUntilChanged()
                .collect { debouncedQuery ->
                    _uiState.update { state ->
                        recomputeFilteredCollections(
                            state.copy(debouncedSearchQuery = debouncedQuery)
                        )
                    }
                }
        }
    }

    private fun observeMediaStoreChanges() {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                mediaStoreRefreshFlow.tryEmit(Unit)
            }

            override fun onChange(selfChange: Boolean, uri: Uri?) {
                mediaStoreRefreshFlow.tryEmit(Unit)
            }
        }
        mediaStoreObserver = observer
        runCatching {
            appContext.contentResolver.registerContentObserver(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                true,
                observer,
            )
        }
        viewModelScope.launch {
            mediaStoreRefreshFlow
                .debounce(500L)
                .collect {
                    if (_uiState.value.hasAudioPermission) {
                        refreshLibraryInternal(showSpinner = false)
                    }
                }
        }
    }

    private fun observePreferencesStatsPlaylistsAndEffects() {
        viewModelScope.launch {
            combine(
                repository.favoriteTrackIds,
                repository.excludedFolders,
                repository.playlists,
                repository.playlistTrackRefs,
                repository.trackStats,
                effectsManager.state,
                repository.appSettings,
                repository.trackLyricOffsets,
                PlaybackService.runtimeInfo,
                repository.hiddenTrackIds,
                repository.trackOverrides,
                repository.newTrackIds,
            ) { values ->
                @Suppress("UNCHECKED_CAST")
                PreferencesBundle(
                    favorites = values[0] as Set<Long>,
                    excluded = values[1] as List<ExcludedFolderEntity>,
                    playlists = values[2] as List<PlaylistEntity>,
                    playlistRefs = values[3] as List<PlaylistTrackCrossRef>,
                    stats = values[4] as List<TrackPlaybackStatsEntity>,
                    eq = values[5] as EqState,
                    settings = values[6] as AppSettingsEntity,
                    lyricOffsets = values[7] as Map<Long, Long>,
                    runtimeInfo = values[8] as PlaybackRuntimeInfo,
                    hiddenTracks = values[9] as Set<Long>,
                    trackOverrides = values[10] as Map<Long, TrackOverrideEntity>,
                    newTrackIds = values[11] as Set<Long>,
                )
            }.collect { bundle ->
                val rootExcludedEntities = bundle.excluded.filter {
                    MediaStoreScanner.isRootStoragePath(it.folderPath)
                }
                if (rootExcludedEntities.isNotEmpty()) {
                    viewModelScope.launch {
                        rootExcludedEntities.forEach { entity ->
                            repository.includeFolder(entity.folderPath)
                        }
                    }
                }
                val cleanExcluded = bundle.excluded.filterNot {
                    MediaStoreScanner.isRootStoragePath(it.folderPath)
                }
                val newExcludedSet = cleanExcluded.map {
                    MediaStoreScanner.normalizeFolderPath(it.folderPath)
                }.toSet()
                val wasSettingsLoaded = hasReceivedInitialSettings
                val excludedChanged = newExcludedSet != excludedFolderPaths
                val hiddenChanged = bundle.hiddenTracks != hiddenTrackIdsSet
                val autoIgnoreChanged = wasSettingsLoaded &&
                    bundle.settings.autoIgnoreSystemAudioEnabled != autoIgnoreSystemAudio
                hasReceivedInitialSettings = true
                excludedFolderPaths = newExcludedSet
                hiddenTrackIdsSet = bundle.hiddenTracks
                autoIgnoreSystemAudio = bundle.settings.autoIgnoreSystemAudioEnabled
                statsMap = bundle.stats.associateBy { it.trackId }
                rawPlaylists = bundle.playlists
                rawPlaylistRefs = bundle.playlistRefs
                trackOverridesMap = bundle.trackOverrides

                if (allScannedTracks.isNotEmpty() && bundle.trackOverrides.isNotEmpty()) {
                    allScannedTracks = allScannedTracks.map { track ->
                        MediaStoreScanner.applyTrackOverride(track, bundle.trackOverrides[track.id])
                    }
                }

                _uiState.update { state ->
                    val sourceTracks = if (allScannedTracks.isEmpty()) {
                        state.tracks.map { track ->
                            MediaStoreScanner.applyTrackOverride(track, bundle.trackOverrides[track.id])
                        }
                    } else {
                        allScannedTracks
                    }
                    val visibleTracks = sourceTracks.filterNot {
                        it.id in bundle.hiddenTracks ||
                            MediaStoreScanner.isFolderExcluded(it.folderPath, newExcludedSet)
                    }
                    val updatedQueue = state.queue.map { track ->
                        MediaStoreScanner.applyTrackOverride(track, bundle.trackOverrides[track.id])
                    }
                    val updatedCurrentTrack = state.currentTrack?.let { current ->
                        MediaStoreScanner.applyTrackOverride(current, bundle.trackOverrides[current.id])
                    }
                    val updatedTransition = state.trackTransitionState?.let { ts ->
                        val overridden = MediaStoreScanner.applyTrackOverride(
                            ts.track,
                            bundle.trackOverrides[ts.track.id],
                        )
                        if (overridden != ts.track) ts.copy(track = overridden) else ts
                    }
                    val visibleFolders = MediaStoreScanner.buildFoldersFromTracks(visibleTracks)
                    val deviceFolders = if (allDeviceFoldersCache.isNotEmpty()) {
                        allDeviceFoldersCache
                    } else {
                        state.allDeviceFolders
                    }
                    val resolvedPlaylists = buildPlaylists(rawPlaylists, rawPlaylistRefs, visibleTracks)
                    val homeStats = buildHomeStats(
                        tracks = visibleTracks,
                        statsById = statsMap,
                        favoriteTrackIds = bundle.favorites,
                    )
                    val activeTrackId = updatedCurrentTrack?.id
                    val activeOffset = if (activeTrackId != null) {
                        bundle.lyricOffsets[activeTrackId] ?: 0L
                    } else {
                        0L
                    }

                    val playCountsByTrackId = bundle.stats.associate { it.trackId to it.playCount }

                    val isControllerConnected = mediaController?.isConnected == true
                    val syncedRepeatMode = if (isControllerConnected) {
                        state.repeatMode
                    } else {
                        mapRepeatMode(bundle.settings.repeatMode)
                    }

                    recomputeFilteredCollections(
                        state.copy(
                            favoriteTrackIds = bundle.favorites,
                            excludedFolders = cleanExcluded,
                            allDeviceFolders = deviceFolders,
                            playlists = resolvedPlaylists,
                            eqState = bundle.eq,
                            tracks = visibleTracks,
                            queue = updatedQueue,
                            currentTrack = updatedCurrentTrack,
                            trackTransitionState = updatedTransition,
                            folders = visibleFolders,
                            homeStats = homeStats,
                            repeatMode = syncedRepeatMode,
                            replayGainEnabled = bundle.settings.replayGainEnabled,
                            bluetoothAutoResumeEnabled = bundle.settings.bluetoothAutoResumeEnabled,
                            autoIgnoreSystemAudioEnabled = bundle.settings.autoIgnoreSystemAudioEnabled,
                            gaplessPlaybackEnabled = bundle.settings.gaplessPlaybackEnabled,
                            crossfadeDurationSec = bundle.settings.crossfadeDurationSec,
                            playPauseFadeEnabled = bundle.settings.playPauseFadeEnabled,
                            playPauseFadeMs = bundle.settings.playPauseFadeMs,
                            sleepTimerOption = bundle.runtimeInfo.sleepTimerOption,
                            sleepTimerRemainingMs = bundle.runtimeInfo.sleepTimerRemainingMs,
                            activeReplayGainDb = bundle.runtimeInfo.activeReplayGainDb,
                            trackLyricOffsets = bundle.lyricOffsets,
                            activeLyricOffsetMs = activeOffset,
                            hiddenTrackIds = bundle.hiddenTracks,
                            newTrackIds = bundle.newTrackIds,
                            trackPlayCounts = playCountsByTrackId,
                            hasLoadedSettings = true,
                            hasPromptedBackgroundUsage = bundle.settings.hasPromptedBackgroundUsage,
                            coverVisualizerEnabled = bundle.settings.coverVisualizerEnabled,
                            visualizerStyle = VisualizerStyle.fromId(bundle.settings.visualizerStyle),
                        )
                    )
                }

                if (excludedChanged || hiddenChanged) {
                    purgeDisallowedFromPlayer()
                }
                val shouldRunDeferredScan = !wasSettingsLoaded &&
                    (pendingLibraryRefresh || (_uiState.value.hasAudioPermission && allScannedTracks.isEmpty()))
                if (_uiState.value.hasAudioPermission &&
                    (shouldRunDeferredScan || autoIgnoreChanged || (excludedChanged && allScannedTracks.isEmpty()))
                ) {
                    val useSpinner = pendingLibraryRefreshSpinner || allScannedTracks.isEmpty()
                    pendingLibraryRefresh = false
                    pendingLibraryRefreshSpinner = false
                    refreshLibraryInternal(showSpinner = useSpinner)
                } else if (!wasSettingsLoaded && (allScannedTracks.isNotEmpty() || _uiState.value.tracks.isNotEmpty())) {
                    maybeRestoreLastPlaybackSnapshot()
                }
            }
        }
    }

    private fun startPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = viewModelScope.launch {
            while (isActive) {
                val player = mediaController
                if (player != null && player.isConnected && player.isPlaying) {
                    val nowElapsed = SystemClock.elapsedRealtime()
                    val pos = resolvePositionWithSeekGrace(player)
                    anchorPositionMs = pos
                    anchorElapsedRealtimeMs = nowElapsed
                    val dur = player.duration.takeIf { it > 0L } ?: _uiState.value.durationMs
                    _uiState.update { it.copy(positionMs = pos, durationMs = dur) }
                }
                delay(250L)
            }
        }
    }

    fun currentPlaybackPositionMs(): Long {
        val state = _uiState.value
        val player = mediaController
        val basePos = when {
            pendingSeekPositionMs != null -> pendingSeekPositionMs ?: state.positionMs
            player != null && player.isConnected -> anchorPositionMs
            else -> state.positionMs
        }
        if (!state.isPlaying) return basePos
        val delta = (SystemClock.elapsedRealtime() - anchorElapsedRealtimeMs).coerceAtLeast(0L)
        val maxDur = state.durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
        return (basePos + delta).coerceIn(0L, maxDur)
    }

    override fun onAudioPermissionResult(granted: Boolean) {
        val wasGranted = _uiState.value.hasAudioPermission
        _uiState.update { it.copy(hasAudioPermission = granted) }
        if (granted && (!wasGranted || allScannedTracks.isEmpty())) {
            onRefreshLibrary()
        }
    }

    fun onAppResumed() {
        val granted = isAudioPermissionGranted()
        val wasGranted = _uiState.value.hasAudioPermission
        _uiState.update { it.copy(hasAudioPermission = granted) }
        if (granted) {
            refreshLibraryInternal(showSpinner = !wasGranted || allScannedTracks.isEmpty())
        }
    }

    override fun getLastSeenHomeStat(key: String): Int? = lastSeenHomeStatCounters[key]

    override fun markHomeStatSeen(key: String, value: Int) {
        lastSeenHomeStatCounters[key] = value
    }

    private fun pushNavDestination(
        history: List<NavDestination>,
        destination: NavDestination,
    ): List<NavDestination> {
        if (history.lastOrNull() == destination) return history
        val updated = history + destination
        return if (updated.size > 50) updated.drop(updated.size - 50) else updated
    }

    private inline fun popNavDestinationIf(
        history: List<NavDestination>,
        predicate: (NavDestination) -> Boolean,
    ): List<NavDestination> {
        if (history.size <= 1) return history
        val last = history.last()
        return if (predicate(last)) history.dropLast(1) else history
    }

    override fun onSelectTab(tab: AppTab) {
        _uiState.update { state ->
            val alreadyCleanOnTab = state.selectedTab == tab && when (tab) {
                AppTab.LIBRARY -> state.selectedArtistName == null &&
                    state.selectedAlbumName == null &&
                    state.selectedFolderPath == null &&
                    state.selectedPlaylistId == null &&
                    !state.isLikedSongsDetailOpen
                AppTab.SETTINGS -> state.settingsDestination == SettingsDestination.HUB
                else -> true
            }
            if (alreadyCleanOnTab && state.navigationHistory.lastOrNull() == NavDestination.Tab(tab)) {
                return@update state
            }
            val cleared = when (tab) {
                AppTab.LIBRARY -> state.copy(
                    selectedTab = tab,
                    isLikedSongsDetailOpen = false,
                    selectedArtistName = null,
                    selectedArtistTracks = emptyList(),
                    selectedAlbumName = null,
                    selectedAlbumTracks = emptyList(),
                    selectedFolderPath = null,
                    selectedFolderName = "",
                    selectedFolderTracks = emptyList(),
                    selectedPlaylistId = null,
                    selectedPlaylist = null,
                )
                AppTab.SETTINGS -> state.copy(
                    selectedTab = tab,
                    settingsDestination = SettingsDestination.HUB,
                )
                else -> state.copy(selectedTab = tab)
            }
            cleared.copy(
                navigationHistory = pushNavDestination(state.navigationHistory, NavDestination.Tab(tab)),
            )
        }
    }

    override fun onSelectSettingsDestination(destination: SettingsDestination) {
        _uiState.update { state ->
            val updatedHistory = if (destination == SettingsDestination.HUB) {
                popNavDestinationIf(state.navigationHistory) { it is NavDestination.SettingsSubPage }
            } else {
                pushNavDestination(state.navigationHistory, NavDestination.SettingsSubPage(destination))
            }
            state.copy(
                settingsDestination = destination,
                navigationHistory = updatedHistory,
            )
        }
    }

    override fun onNavigateBack() {
        _uiState.update { state ->
            if (state.navigationHistory.size <= 1) return@update state
            val nextHistory = state.navigationHistory.dropLast(1)
            val target = nextHistory.last()
            val clearedBase = state.copy(
                navigationHistory = nextHistory,
                isLikedSongsDetailOpen = false,
                selectedArtistName = null,
                selectedArtistTracks = emptyList(),
                selectedAlbumName = null,
                selectedAlbumTracks = emptyList(),
                selectedFolderPath = null,
                selectedFolderName = "",
                selectedFolderTracks = emptyList(),
                selectedPlaylistId = null,
                selectedPlaylist = null,
                settingsDestination = SettingsDestination.HUB,
            )
            when (target) {
                is NavDestination.Tab -> clearedBase.copy(selectedTab = target.tab)
                is NavDestination.LibraryArtist -> recomputeFilteredCollections(
                    clearedBase.copy(
                        selectedTab = AppTab.LIBRARY,
                        selectedLibrarySubTab = LibrarySubTab.ARTISTS,
                        selectedArtistName = target.artistName,
                    )
                )
                is NavDestination.LibraryAlbum -> recomputeFilteredCollections(
                    clearedBase.copy(
                        selectedTab = AppTab.LIBRARY,
                        selectedLibrarySubTab = LibrarySubTab.ALBUMS,
                        selectedAlbumName = target.albumName,
                    )
                )
                is NavDestination.LibraryFolder -> recomputeFilteredCollections(
                    clearedBase.copy(
                        selectedTab = AppTab.LIBRARY,
                        selectedLibrarySubTab = LibrarySubTab.FOLDERS,
                        selectedFolderPath = target.folderPath,
                        selectedFolderName = target.folderName,
                    )
                )
                is NavDestination.LibraryPlaylist -> recomputeFilteredCollections(
                    clearedBase.copy(
                        selectedTab = AppTab.LIBRARY,
                        selectedLibrarySubTab = LibrarySubTab.PLAYLISTS,
                        selectedPlaylistId = target.playlistId,
                    )
                )
                NavDestination.LibraryLikedSongs -> clearedBase.copy(
                    selectedTab = AppTab.LIBRARY,
                    selectedLibrarySubTab = LibrarySubTab.PLAYLISTS,
                    isLikedSongsDetailOpen = true,
                )
                is NavDestination.SettingsSubPage -> clearedBase.copy(
                    selectedTab = AppTab.SETTINGS,
                    settingsDestination = target.destination,
                )
            }
        }
    }

    override fun onSelectLibrarySubTab(subTab: LibrarySubTab) {
        _uiState.update { state ->
            state.copy(
                selectedLibrarySubTab = subTab,
                isLikedSongsDetailOpen = if (subTab == LibrarySubTab.PLAYLISTS) state.isLikedSongsDetailOpen else false,
            )
        }
    }

    override fun onSelectSortOption(sortOption: SortOption) {
        _uiState.update { state ->
            recomputeFilteredCollections(state.copy(sortOption = sortOption))
        }
    }

    override fun onRefreshLibrary() {
        refreshLibraryInternal(showSpinner = true)
    }

    private fun refreshLibraryInternal(showSpinner: Boolean) {
        if (!_uiState.value.hasAudioPermission) return
        if (!hasReceivedInitialSettings || !_uiState.value.hasLoadedSettings) {
            pendingLibraryRefresh = true
            if (showSpinner) {
                pendingLibraryRefreshSpinner = true
                _uiState.update { it.copy(isScanning = true) }
            }
            return
        }
        if (libraryScanJob?.isActive == true) {
            pendingRescanAfterActive = true
            if (showSpinner) {
                pendingLibraryRefreshSpinner = true
            }
            return
        }
        libraryScanJob = viewModelScope.launch {
            try {
                if (showSpinner) {
                    _uiState.update { it.copy(isScanning = true) }
                }
                var result = MediaStoreScanner.scanLibrary(
                    context = appContext,
                    excludedFolders = excludedFolderPaths,
                    autoIgnoreSystemAudio = autoIgnoreSystemAudio,
                )
                if ((!result.querySucceeded || (!showSpinner && result.allScannedTracks.isEmpty())) &&
                    allScannedTracks.isNotEmpty()
                ) {
                    delay(650L)
                    result = MediaStoreScanner.scanLibrary(
                        context = appContext,
                        excludedFolders = excludedFolderPaths,
                        autoIgnoreSystemAudio = autoIgnoreSystemAudio,
                    )
                    if (!result.querySucceeded || result.allScannedTracks.isEmpty()) {
                        _uiState.update { it.copy(isScanning = false) }
                        return@launch
                    }
                }
                repository.syncKnownTracks(result.allScannedTracks.map { it.id }.toSet())
                allScannedTracks = result.allScannedTracks
                allDeviceFoldersCache = result.allDeviceFolders
                val liveHidden = hiddenTrackIdsSet
                val liveExcluded = excludedFolderPaths
                val visibleTracks = result.allScannedTracks.filterNot { track ->
                    isTrackDisallowed(track, hiddenIds = liveHidden, excludedPaths = liveExcluded)
                }
                val visibleFolders = MediaStoreScanner.buildFoldersFromTracks(visibleTracks)
                _uiState.update { state ->
                    val resolvedPlaylists = buildPlaylists(rawPlaylists, rawPlaylistRefs, visibleTracks)
                    val homeStats = buildHomeStats(
                        tracks = visibleTracks,
                        statsById = statsMap,
                        favoriteTrackIds = state.favoriteTrackIds,
                    )
                    recomputeFilteredCollections(
                        state.copy(
                            isScanning = false,
                            tracks = visibleTracks,
                            folders = visibleFolders,
                            allDeviceFolders = result.allDeviceFolders,
                            playlists = resolvedPlaylists,
                            homeStats = homeStats,
                        )
                    )
                }
                purgeDisallowedFromPlayer()
                maybeRestoreLastPlaybackSnapshot()
            } finally {
                libraryScanJob = null
                if (pendingRescanAfterActive && isActive) {
                    val rescanSpinner = pendingLibraryRefreshSpinner
                    pendingRescanAfterActive = false
                    pendingLibraryRefreshSpinner = false
                    refreshLibraryInternal(showSpinner = rescanSpinner)
                }
            }
        }
    }

    override fun onSearchQueryChange(query: String) {
        _searchQueryFlow.value = query
        _uiState.update { it.copy(searchQuery = query) }
    }

    override fun onToggleFavoritesFilter() {
        _uiState.update { state ->
            recomputeFilteredCollections(
                state.copy(showFavoritesOnly = !state.showFavoritesOnly)
            )
        }
    }

    override fun onToggleFavorite(trackId: Long) {
        viewModelScope.launch {
            val isCurrentlyFav = trackId in _uiState.value.favoriteTrackIds
            repository.setFavorite(trackId, !isCurrentlyFav)
        }
    }

    override fun onAddFavorite(trackId: Long) {
        if (trackId in _uiState.value.favoriteTrackIds) return
        viewModelScope.launch {
            repository.setFavorite(trackId, true)
        }
    }

    override fun onOpenLikedSongs(open: Boolean) {
        _uiState.update { state ->
            val updatedHistory = if (open) {
                pushNavDestination(state.navigationHistory, NavDestination.LibraryLikedSongs)
            } else {
                popNavDestinationIf(state.navigationHistory) { it is NavDestination.LibraryLikedSongs }
            }
            state.copy(
                isLikedSongsDetailOpen = open,
                selectedPlaylistId = if (open) null else state.selectedPlaylistId,
                selectedPlaylist = if (open) null else state.selectedPlaylist,
                navigationHistory = updatedHistory,
            )
        }
    }

    override fun onOpenArtist(artistName: String?) {
        _uiState.update { state ->
            val artistTracks = if (artistName != null) {
                state.tracks.filter { it.artist.equals(artistName, ignoreCase = true) }
            } else {
                emptyList()
            }
            val updatedHistory = if (artistName != null) {
                pushNavDestination(state.navigationHistory, NavDestination.LibraryArtist(artistName))
            } else {
                popNavDestinationIf(state.navigationHistory) { it is NavDestination.LibraryArtist }
            }
            state.copy(
                selectedArtistName = artistName,
                selectedArtistTracks = artistTracks,
                navigationHistory = updatedHistory,
            )
        }
    }

    override fun onOpenAlbum(albumName: String?) {
        _uiState.update { state ->
            val albumTracks = if (albumName != null) {
                state.tracks.filter { it.album.equals(albumName, ignoreCase = true) }
            } else {
                emptyList()
            }
            val updatedHistory = if (albumName != null) {
                pushNavDestination(state.navigationHistory, NavDestination.LibraryAlbum(albumName))
            } else {
                popNavDestinationIf(state.navigationHistory) { it is NavDestination.LibraryAlbum }
            }
            state.copy(
                selectedAlbumName = albumName,
                selectedAlbumTracks = albumTracks,
                navigationHistory = updatedHistory,
            )
        }
    }

    override fun onOpenFolder(folderPath: String?, folderName: String) {
        _uiState.update { state ->
            val normalized = folderPath?.let { MediaStoreScanner.normalizeFolderPath(it) }
            val folderTracks = if (normalized != null) {
                state.tracks.filter { MediaStoreScanner.normalizeFolderPath(it.folderPath) == normalized }
            } else {
                emptyList()
            }
            val updatedHistory = if (normalized != null) {
                pushNavDestination(state.navigationHistory, NavDestination.LibraryFolder(normalized, folderName))
            } else {
                popNavDestinationIf(state.navigationHistory) { it is NavDestination.LibraryFolder }
            }
            state.copy(
                selectedFolderPath = normalized,
                selectedFolderName = folderName,
                selectedFolderTracks = folderTracks,
                navigationHistory = updatedHistory,
            )
        }
    }

    override fun onOpenPlaylist(playlistId: Long?) {
        _uiState.update { state ->
            val playlist = playlistId?.let { id -> state.playlists.firstOrNull { it.id == id } }
            val updatedHistory = if (playlistId != null) {
                pushNavDestination(state.navigationHistory, NavDestination.LibraryPlaylist(playlistId))
            } else {
                popNavDestinationIf(state.navigationHistory) { it is NavDestination.LibraryPlaylist }
            }
            state.copy(
                isLikedSongsDetailOpen = if (playlistId != null) false else state.isLikedSongsDetailOpen,
                selectedPlaylistId = playlistId,
                selectedPlaylist = playlist,
                navigationHistory = updatedHistory,
            )
        }
    }

    override fun createPlaylist(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            repository.createPlaylist(trimmed)
        }
    }

    override fun createPlaylistAndAddTrack(name: String, trackId: Long) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val newId = repository.createPlaylist(trimmed)
            if (newId > 0L) {
                repository.addTrackToPlaylist(newId, trackId)
            }
        }
    }

    override fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            if (_uiState.value.selectedPlaylistId == playlistId) {
                onOpenPlaylist(null)
            }
            repository.deletePlaylist(playlistId)
        }
    }

    override fun addTrackToPlaylist(playlistId: Long, trackId: Long) {
        viewModelScope.launch {
            repository.addTrackToPlaylist(playlistId, trackId)
        }
    }

    override fun removeTrackFromPlaylist(playlistId: Long, trackId: Long) {
        viewModelScope.launch {
            repository.removeTrackFromPlaylist(playlistId, trackId)
        }
    }

    override fun reorderPlaylistTracks(playlistId: Long, fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            repository.reorderPlaylistTracks(playlistId, fromIndex, toIndex)
        }
    }

    override fun excludeFolder(folderPath: String, folderName: String) {
        val normalized = MediaStoreScanner.normalizeFolderPath(folderPath)
        if (MediaStoreScanner.isRootStoragePath(normalized)) return
        val resolvedName = folderName.ifBlank {
            allDeviceFoldersCache.firstOrNull {
                MediaStoreScanner.normalizeFolderPath(it.path) == normalized
            }?.name ?: normalized.substringAfterLast('/').ifBlank { "Folder" }
        }
        viewModelScope.launch {
            repository.excludeFolder(normalized, resolvedName)
            val openFolder = _uiState.value.selectedFolderPath
            if (openFolder != null && MediaStoreScanner.isFolderExcluded(openFolder, setOf(normalized))) {
                onOpenFolder(null, "")
            }
        }
    }

    override fun includeFolder(folderPath: String) {
        val normalized = MediaStoreScanner.normalizeFolderPath(folderPath)
        viewModelScope.launch {
            repository.includeFolder(normalized)
        }
    }

    override fun onPlayTrack(track: AudioTrack, sourceList: List<AudioTrack>) {
        val queue = sourceList.ifEmpty { listOf(track) }
        val startIndex = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        userInteractedBeforeColdRestore = true
        pendingSeekPositionMs = null
        lastExplicitSeekElapsedMs = 0L
        lastExplicitSeekTargetMs = 0L
        pendingSkipDirections.clear()
        val transition = nextTransitionState(queue[startIndex], 1)

        anchorPositionMs = 0L
        anchorElapsedRealtimeMs = SystemClock.elapsedRealtime()

        _uiState.update {
            it.copy(
                queue = queue,
                currentQueueIndex = startIndex,
                currentTrack = queue[startIndex],
                trackTransitionState = transition,
                trackTransitionSequence = transition.sequenceId,
                trackTransitionDirection = 1,
                isPlaying = true,
                positionMs = 0L,
                durationMs = queue[startIndex].durationMs,
                activeLyricOffsetMs = it.trackLyricOffsets[queue[startIndex].id] ?: 0L,
            )
        }
        loadActiveTrackDetails(queue[startIndex])
        markTrackSeenAsync(queue[startIndex].id)

        val mediaItems = queue.map { it.toMediaItem() }
        withConnectedController { controller ->
            controller.setMediaItems(mediaItems, startIndex, 0L)
            controller.prepare()
            controller.play()
        }
    }

    override fun onPlayShuffled(sourceList: List<AudioTrack>) {
        if (sourceList.isEmpty()) return
        val shuffled = sourceList.shuffled()
        onPlayTrack(shuffled.first(), shuffled)
    }

    override fun onPlayQueueIndex(index: Int) {
        val queue = _uiState.value.queue
        if (index !in queue.indices) return
        markTrackSeenAsync(queue[index].id)
        val controller = mediaController ?: return
        enqueueSkipDirection(if (index >= _uiState.value.currentQueueIndex) 1 else -1)
        if (controller.playbackState == Player.STATE_IDLE) {
            controller.prepare()
        }
        controller.seekToDefaultPosition(index)
        controller.play()
    }

    override fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val controller = mediaController ?: return
        val currentState = _uiState.value
        val currentIdx = currentState.currentQueueIndex
        val queue = currentState.queue
        if (fromIndex == toIndex) return
        if (fromIndex !in queue.indices || toIndex !in queue.indices) return
        if (fromIndex >= controller.mediaItemCount || toIndex >= controller.mediaItemCount) return

        controller.moveMediaItem(fromIndex, toIndex)

        val reorderedQueue = queue.toMutableList()
        val moved = reorderedQueue.removeAt(fromIndex)
        reorderedQueue.add(toIndex, moved)
        val updatedActiveIdx = controller.currentMediaItemIndex.takeIf { it in reorderedQueue.indices }
            ?: when {
                currentIdx == fromIndex -> toIndex
                fromIndex < currentIdx && toIndex >= currentIdx -> currentIdx - 1
                fromIndex > currentIdx && toIndex <= currentIdx -> currentIdx + 1
                else -> currentIdx
            }

        _uiState.update {
            it.copy(
                queue = reorderedQueue,
                currentQueueIndex = updatedActiveIdx,
            )
        }
    }

    override fun playNext(track: AudioTrack) {
        val controller = mediaController ?: return
        if (controller.mediaItemCount == 0) {
            onPlayTrack(track, listOf(track))
            return
        }
        val currentIdx = controller.currentMediaItemIndex.takeIf { it in 0 until controller.mediaItemCount } ?: 0
        val insertIdx = (currentIdx + 1).coerceIn(0, controller.mediaItemCount)
        controller.addMediaItem(insertIdx, track.toMediaItem())
        _uiState.update { state ->
            val updatedQueue = state.queue.toMutableList()
            val safeIdx = insertIdx.coerceIn(0, updatedQueue.size)
            updatedQueue.add(safeIdx, track)
            state.copy(queue = updatedQueue)
        }
    }

    override fun addToQueue(track: AudioTrack) {
        val controller = mediaController ?: return
        if (controller.mediaItemCount == 0) {
            onPlayTrack(track, listOf(track))
            return
        }
        controller.addMediaItem(track.toMediaItem())
        _uiState.update { state ->
            state.copy(queue = state.queue + track)
        }
    }

    override fun hideTrack(trackId: Long) {
        viewModelScope.launch {
            repository.hideTrack(trackId)
        }
        removeTrackFromActiveQueue(trackId)
    }

    override fun onTrackDeletedFromDevice(trackId: Long) {
        allScannedTracks = allScannedTracks.filterNot { it.id == trackId }
        removeTrackFromActiveQueue(trackId)
        _uiState.update { state ->
            val remainingTracks = state.tracks.filterNot { it.id == trackId }
            val remainingFolders = MediaStoreScanner.buildFoldersFromTracks(remainingTracks)
            val resolvedPlaylists = buildPlaylists(rawPlaylists, rawPlaylistRefs, remainingTracks)
            val homeStats = buildHomeStats(
                tracks = remainingTracks,
                statsById = statsMap,
                favoriteTrackIds = state.favoriteTrackIds,
            )
            recomputeFilteredCollections(
                state.copy(
                    tracks = remainingTracks,
                    folders = remainingFolders,
                    playlists = resolvedPlaylists,
                    homeStats = homeStats,
                )
            )
        }
        onRefreshLibrary()
    }

    override fun onTrackMetadataUpdated(trackId: Long, edited: EditableTrackMetadata) {
        val customArtworkUri = edited.customCoverUri
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { Uri.parse(it) }

        fun AudioTrack.withEditedMetadata(): AudioTrack = if (id == trackId) {
            copy(
                title = edited.title,
                artist = edited.artist,
                album = edited.album,
                artworkUri = customArtworkUri ?: artworkUri,
            )
        } else {
            this
        }

        allScannedTracks = allScannedTracks.map { it.withEditedMetadata() }
        var updatedActiveTrack: AudioTrack? = null

        _uiState.update { state ->
            val updatedTracks = state.tracks.map { it.withEditedMetadata() }
            val updatedQueue = state.queue.map { it.withEditedMetadata() }
            val updatedCurrent = state.currentTrack?.withEditedMetadata()
            if (updatedCurrent?.id == trackId) {
                updatedActiveTrack = updatedCurrent
            }
            val updatedTransition = state.trackTransitionState?.let { ts ->
                if (ts.track.id == trackId && updatedCurrent != null) {
                    ts.copy(track = updatedCurrent)
                } else {
                    ts
                }
            }
            val resolvedPlaylists = buildPlaylists(rawPlaylists, rawPlaylistRefs, updatedTracks)
            val homeStats = buildHomeStats(
                tracks = updatedTracks,
                statsById = statsMap,
                favoriteTrackIds = state.favoriteTrackIds,
            )
            recomputeFilteredCollections(
                state.copy(
                    tracks = updatedTracks,
                    queue = updatedQueue,
                    currentTrack = updatedCurrent,
                    trackTransitionState = updatedTransition,
                    playlists = resolvedPlaylists,
                    homeStats = homeStats,
                )
            )
        }

        val controller = mediaController
        if (controller != null) {
            val activeFromQueue = _uiState.value.queue.firstOrNull { it.id == trackId }
                ?: allScannedTracks.firstOrNull { it.id == trackId }
            if (activeFromQueue != null) {
                for (i in 0 until controller.mediaItemCount) {
                    if (controller.getMediaItemAt(i).mediaId.toLongOrNull() == trackId) {
                        controller.replaceMediaItem(i, activeFromQueue.toMediaItem())
                    }
                }
            }
        }

        updatedActiveTrack?.let { loadActiveTrackDetails(it) }
        onRefreshLibrary()
    }

    private fun removeTrackFromActiveQueue(trackId: Long) {
        val controller = mediaController
        if (controller != null && controller.mediaItemCount > 0) {
            for (idx in (controller.mediaItemCount - 1) downTo 0) {
                if (controller.getMediaItemAt(idx).mediaId.toLongOrNull() == trackId) {
                    controller.removeMediaItem(idx)
                }
            }
        }
        _uiState.update { state ->
            val updatedQueue = state.queue.filterNot { it.id == trackId }
            val activeId = controller?.currentMediaItem?.mediaId?.toLongOrNull()
            val newIndex = if (activeId != null) {
                updatedQueue.indexOfFirst { it.id == activeId }
            } else {
                -1
            }
            val newCurrent = updatedQueue.getOrNull(newIndex)
                ?: if (state.currentTrack?.id == trackId) null else state.currentTrack
            state.copy(
                queue = updatedQueue,
                currentQueueIndex = newIndex,
                currentTrack = newCurrent,
            )
        }
    }

    override fun onTogglePlayPause() {
        userInteractedBeforeColdRestore = true
        val currentState = _uiState.value
        val activeController = mediaController?.takeIf { it.isConnected }
        if (activeController != null && activeController.isPlaying) {
            pendingSeekPositionMs = null
            activeController.pause()
            return
        }

        val targetStartPos = pendingSeekPositionMs
            ?: if (activeController == null || activeController.mediaItemCount == 0 || activeController.playbackState == Player.STATE_IDLE) {
                anchorPositionMs.coerceAtLeast(currentState.positionMs).coerceAtLeast(0L)
            } else {
                null
            }

        withConnectedController { controller ->
            if (controller.isPlaying) {
                pendingSeekPositionMs = null
                controller.pause()
                return@withConnectedController
            }

            if (controller.mediaItemCount == 0) {
                val queueToRestore = currentState.queue.ifEmpty {
                    currentState.currentTrack?.let { listOf(it) }.orEmpty()
                }
                if (queueToRestore.isEmpty()) return@withConnectedController
                val startIdx = currentState.currentQueueIndex.coerceIn(0, queueToRestore.lastIndex)
                val seekPos = (pendingSeekPositionMs ?: targetStartPos ?: 0L).coerceAtLeast(0L)
                if (seekPos > 0L) {
                    lastExplicitSeekTargetMs = seekPos
                    lastExplicitSeekElapsedMs = SystemClock.elapsedRealtime()
                    anchorPositionMs = seekPos
                    anchorElapsedRealtimeMs = SystemClock.elapsedRealtime()
                }
                controller.setMediaItems(queueToRestore.map { it.toMediaItem() }, startIdx, seekPos)
                controller.prepare()
                controller.play()
                pendingSeekPositionMs = null
            } else {
                val requestedSeek = pendingSeekPositionMs ?: targetStartPos
                when {
                    requestedSeek != null -> {
                        if (controller.playbackState == Player.STATE_IDLE) {
                            controller.prepare()
                        }
                        lastExplicitSeekTargetMs = requestedSeek
                        lastExplicitSeekElapsedMs = SystemClock.elapsedRealtime()
                        anchorPositionMs = requestedSeek
                        anchorElapsedRealtimeMs = SystemClock.elapsedRealtime()
                        controller.seekTo(requestedSeek)
                    }
                    controller.playbackState == Player.STATE_ENDED -> {
                        val restartIdx = if (controller.repeatMode == Player.REPEAT_MODE_OFF &&
                            controller.mediaItemCount > 1 &&
                            controller.currentMediaItemIndex == controller.mediaItemCount - 1
                        ) {
                            0
                        } else {
                            controller.currentMediaItemIndex.coerceAtLeast(0)
                        }
                        controller.seekTo(restartIdx, 0L)
                    }
                    controller.playbackState == Player.STATE_IDLE -> {
                        controller.prepare()
                    }
                }
                controller.play()
                pendingSeekPositionMs = null
            }
        }
    }

    override fun onSkipNext() {
        userInteractedBeforeColdRestore = true
        pendingSeekPositionMs = null
        lastExplicitSeekElapsedMs = 0L
        lastExplicitSeekTargetMs = 0L
        withConnectedController { controller ->
            enqueueSkipDirection(1)
            if (controller.mediaItemCount == 0 && _uiState.value.queue.isNotEmpty()) {
                val queue = _uiState.value.queue
                val idx = (_uiState.value.currentQueueIndex + 1).let { if (it in queue.indices) it else 0 }
                controller.setMediaItems(queue.map { it.toMediaItem() }, idx, 0L)
                controller.prepare()
                controller.play()
                return@withConnectedController
            }
            if (controller.playbackState == Player.STATE_IDLE && controller.mediaItemCount > 0) {
                controller.prepare()
            }
            if (controller.hasNextMediaItem()) {
                controller.seekToNextMediaItem()
                controller.play()
            } else if (controller.mediaItemCount > 0) {
                controller.seekToDefaultPosition(0)
                controller.play()
            }
        }
    }

    override fun onSkipPrevious() {
        userInteractedBeforeColdRestore = true
        pendingSeekPositionMs = null
        lastExplicitSeekElapsedMs = 0L
        lastExplicitSeekTargetMs = 0L
        withConnectedController { controller ->
            if (controller.currentPosition > 3_500L) {
                controller.seekTo(0L)
                anchorPositionMs = 0L
                anchorElapsedRealtimeMs = SystemClock.elapsedRealtime()
                _uiState.update { it.copy(positionMs = 0L) }
            } else if (controller.hasPreviousMediaItem()) {
                enqueueSkipDirection(-1)
                if (controller.playbackState == Player.STATE_IDLE) {
                    controller.prepare()
                }
                controller.seekToPreviousMediaItem()
                controller.play()
            } else {
                if (controller.mediaItemCount > 1 && controller.repeatMode == Player.REPEAT_MODE_ALL) {
                    enqueueSkipDirection(-1)
                    controller.seekToDefaultPosition(controller.mediaItemCount - 1)
                    controller.play()
                } else {
                    controller.seekTo(0L)
                    anchorPositionMs = 0L
                    anchorElapsedRealtimeMs = SystemClock.elapsedRealtime()
                    _uiState.update { it.copy(positionMs = 0L) }
                }
            }
        }
    }

    override fun onSeekTo(positionMs: Long) {
        userInteractedBeforeColdRestore = true
        val state = _uiState.value
        val activeController = mediaController?.takeIf { it.isConnected }
        val maxDurationMs = activeController?.duration?.takeIf { it > 0L }
            ?: state.durationMs.takeIf { it > 0L }
            ?: state.currentTrack?.durationMs?.takeIf { it > 0L }
            ?: 0L
        val target = if (maxDurationMs > 0L) {
            positionMs.coerceIn(0L, maxDurationMs)
        } else {
            positionMs.coerceAtLeast(0L)
        }

        val now = SystemClock.elapsedRealtime()
        lastExplicitSeekTargetMs = target
        lastExplicitSeekElapsedMs = now
        anchorPositionMs = target
        anchorElapsedRealtimeMs = now

        val isPlayingNow = activeController?.isPlaying ?: state.isPlaying
        pendingSeekPositionMs = if (!isPlayingNow || activeController == null || activeController.mediaItemCount == 0) {
            target
        } else {
            null
        }
        _uiState.update { it.copy(positionMs = target) }

        val snapshotTrackId = state.currentTrack?.id
        val snapshotQueueIds = state.queue.map { it.id }
        if (snapshotTrackId != null) {
            viewModelScope.launch {
                repository.savePlaybackSnapshot(
                    lastTrackId = snapshotTrackId,
                    queueTrackIds = snapshotQueueIds,
                    positionMs = target,
                )
            }
        }

        withConnectedController { controller ->
            if (controller.mediaItemCount == 0) {
                val queueToRestore = _uiState.value.queue.ifEmpty {
                    _uiState.value.currentTrack?.let { listOf(it) }.orEmpty()
                }
                if (queueToRestore.isNotEmpty()) {
                    val idx = _uiState.value.currentQueueIndex.coerceIn(0, queueToRestore.lastIndex)
                    controller.setMediaItems(queueToRestore.map { it.toMediaItem() }, idx, target)
                    controller.prepare()
                }
                return@withConnectedController
            }
            if (controller.playbackState == Player.STATE_IDLE) {
                controller.prepare()
            }
            controller.seekTo(target)
        }
    }

    override fun onToggleShuffle() {
        withConnectedController { controller ->
            controller.shuffleModeEnabled = !controller.shuffleModeEnabled
        }
    }

    override fun onCycleRepeatMode() {
        val currentPlayerMode = mediaController?.takeIf { it.isConnected }?.repeatMode
            ?: mapToPlayerRepeatMode(_uiState.value.repeatMode)
        val nextPlayerMode = when (currentPlayerMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        _uiState.update { it.copy(repeatMode = mapRepeatMode(nextPlayerMode)) }
        viewModelScope.launch {
            repository.setRepeatMode(nextPlayerMode)
        }
        withConnectedController { controller ->
            controller.repeatMode = nextPlayerMode
        }
    }

    override fun onToggleLyrics() {
        _uiState.update { it.copy(isLyricsExpanded = !it.isLyricsExpanded) }
    }

    override fun onCloseLyrics() {
        _uiState.update { it.copy(isLyricsExpanded = false) }
    }

    override fun onLyricsImported(trackId: Long, lyrics: LyricsContent) {
        _uiState.update { state ->
            if (state.currentTrack?.id == trackId) {
                state.copy(
                    lyrics = lyrics,
                    isLoadingLyrics = false,
                )
            } else {
                state
            }
        }
    }

    override fun adjustLyricOffset(trackId: Long, deltaMs: Long) {
        val current = _uiState.value.trackLyricOffsets[trackId] ?: 0L
        val next = (current + deltaMs).coerceIn(-10_000L, 10_000L)
        viewModelScope.launch {
            repository.setTrackLyricOffset(trackId, next)
        }
    }

    override fun resetLyricOffset(trackId: Long) {
        viewModelScope.launch {
            repository.setTrackLyricOffset(trackId, 0L)
        }
    }

    override fun setSleepTimer(option: SleepTimerOption) {
        val controller = mediaController ?: return
        val args = Bundle().apply {
            putString(PlaybackService.ARG_SLEEP_TIMER_OPTION, option.name)
        }
        controller.sendCustomCommand(
            SessionCommand(PlaybackService.CMD_SET_SLEEP_TIMER, Bundle.EMPTY),
            args,
        )
    }

    override fun setReplayGainEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setReplayGainEnabled(enabled)
        }
    }

    override fun setBluetoothAutoResumeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setBluetoothAutoResumeEnabled(enabled)
        }
    }

    override fun setAutoIgnoreSystemAudioEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setAutoIgnoreSystemAudioEnabled(enabled)
        }
    }

    override fun setGaplessPlaybackEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setGaplessPlaybackEnabled(enabled)
        }
    }

    override fun setCrossfadeDurationSec(seconds: Int) {
        viewModelScope.launch {
            repository.setCrossfadeDurationSec(seconds)
        }
    }

    override fun setPlayPauseFadeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setPlayPauseFadeEnabled(enabled)
        }
    }

    override fun setPlayPauseFadeMs(durationMs: Int) {
        viewModelScope.launch {
            repository.setPlayPauseFadeMs(durationMs)
        }
    }

    override fun onSetDirectBypassEnabled(enabled: Boolean) {
        effectsManager.setDirectBypassEnabled(enabled)
    }

    override fun onSetEqEnabled(enabled: Boolean) {
        effectsManager.setEnabled(enabled)
    }

    override fun onSetEqBandLevel(bandIndex: Short, levelMb: Short) {
        effectsManager.setBandLevel(bandIndex, levelMb)
    }

    override fun onApplyEqPreset(presetIndex: Int) {
        effectsManager.applyPreset(presetIndex)
    }

    override fun onSetBassToneDb(gainDb: Float) {
        effectsManager.setBassToneDb(gainDb)
    }

    override fun onSetTrebleToneDb(gainDb: Float) {
        effectsManager.setTrebleToneDb(gainDb)
    }

    override fun onSetPreampGainDb(gainDb: Float) {
        effectsManager.setPreampGainDb(gainDb)
    }

    override fun onSetChannelBalance(balance: Float) {
        effectsManager.setChannelBalance(balance)
    }

    override fun onSetReverbMix(mix: Float) {
        effectsManager.setReverbMix(mix)
    }

    override fun onSetReverbRoomSize(roomSize: Float) {
        effectsManager.setReverbRoomSize(roomSize)
    }

    override fun onSetReverbDamping(damping: Float) {
        effectsManager.setReverbDamping(damping)
    }

    override fun onSetReverbStereoWidth(width: Float) {
        effectsManager.setReverbStereoWidth(width)
    }

    override fun onSetPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.50f, 1.50f)
        effectsManager.setPlaybackSpeed(clamped)
        mediaController?.playbackParameters = PlaybackParameters(clamped, 1.0f)
    }

    override fun onResetEqFlat() {
        effectsManager.resetFlat()
    }

    override fun onRefreshBatteryStatus() {
        _uiState.update {
            it.copy(
                isIgnoringBatteryOptimizations = AudioEffectsManager.isIgnoringBatteryOptimizations(appContext)
            )
        }
    }

    override fun onRequestIgnoreBatteryOptimizations() {
        AudioEffectsManager.requestIgnoreBatteryOptimizations(appContext)
        onRefreshBatteryStatus()
    }

    override fun markBackgroundUsagePrompted() {
        _uiState.update { it.copy(hasPromptedBackgroundUsage = true) }
        viewModelScope.launch {
            repository.markBackgroundUsagePrompted()
        }
    }

    override fun setCoverVisualizerEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setCoverVisualizerEnabled(enabled)
        }
    }

    override fun setVisualizerStyle(style: VisualizerStyle) {
        viewModelScope.launch {
            repository.setVisualizerStyle(style.id)
        }
    }

    private fun resolveEffectivePlaying(player: Player): Boolean {
        return player.isPlaying ||
            (player.playWhenReady && player.playbackState == Player.STATE_BUFFERING)
    }

    private fun syncFullControllerState(controller: MediaController) {
        syncAnchorFromPlayer()
        val resolvedPos = resolvePositionWithSeekGrace(controller)
        _uiState.update {
            it.copy(
                isPlaying = resolveEffectivePlaying(controller),
                shuffleEnabled = controller.shuffleModeEnabled,
                repeatMode = mapRepeatMode(controller.repeatMode),
                durationMs = controller.duration.takeIf { d -> d > 0L } ?: it.durationMs,
                positionMs = resolvedPos,
            )
        }
        syncActiveTrackFromPlayer()
    }

    private fun resolvePositionWithSeekGrace(player: Player): Long {
        val reported = player.currentPosition.coerceAtLeast(0L)
        val pendingSeek = pendingSeekPositionMs
        if (pendingSeek != null) {
            return if (kotlin.math.abs(reported - pendingSeek) <= 350L && player.isPlaying) {
                pendingSeekPositionMs = null
                reported
            } else {
                pendingSeek
            }
        }
        val elapsedSinceSeek = SystemClock.elapsedRealtime() - lastExplicitSeekElapsedMs
        if (lastExplicitSeekElapsedMs > 0L &&
            elapsedSinceSeek < 900L &&
            reported < 300L &&
            lastExplicitSeekTargetMs > 500L
        ) {
            return lastExplicitSeekTargetMs
        }
        return reported
    }

    private fun syncAnchorFromPlayer() {
        val player = mediaController ?: return
        anchorPositionMs = resolvePositionWithSeekGrace(player)
        anchorElapsedRealtimeMs = SystemClock.elapsedRealtime()
    }

    private fun enqueueSkipDirection(dir: Int) {
        while (pendingSkipDirections.size >= 8) {
            pendingSkipDirections.removeFirst()
        }
        pendingSkipDirections.addLast(if (dir >= 0) 1 else -1)
    }

    private fun nextTransitionState(track: AudioTrack, direction: Int): TrackTransitionState {
        transitionSequenceCounter += 1
        return TrackTransitionState(
            track = track,
            sequenceId = transitionSequenceCounter,
            direction = if (direction >= 0) 1 else -1,
        )
    }

    private fun isTrackDisallowed(
        track: AudioTrack,
        hiddenIds: Set<Long> = hiddenTrackIdsSet,
        excludedPaths: Set<String> = excludedFolderPaths,
    ): Boolean {
        return track.id in hiddenIds ||
            MediaStoreScanner.isFolderExcluded(track.folderPath, excludedPaths)
    }

    internal fun purgeDisallowedFromPlayer() {
        if (allScannedTracks.isEmpty()) return
        val scannedById = allScannedTracks.associateBy { it.id }
        val visibleById = scannedById.filterValues { !isTrackDisallowed(it) }
        val controller = mediaController?.takeIf { it.isConnected }
        if (controller != null) {
            var removedAny = false
            for (idx in (controller.mediaItemCount - 1) downTo 0) {
                val trackId = controller.getMediaItemAt(idx).mediaId.toLongOrNull()
                val scannedTrack = trackId?.let { scannedById[it] }
                if (scannedTrack == null || isTrackDisallowed(scannedTrack)) {
                    controller.removeMediaItem(idx)
                    removedAny = true
                }
            }
            if (controller.mediaItemCount == 0) {
                if (removedAny) {
                    controller.pause()
                    controller.stop()
                }
                _uiState.update {
                    it.copy(
                        queue = emptyList(),
                        currentQueueIndex = -1,
                        currentTrack = null,
                        isPlaying = false,
                        positionMs = 0L,
                        durationMs = 0L,
                    )
                }
                return
            }
            val rebuiltQueue = (0 until controller.mediaItemCount).mapNotNull { idx ->
                controller.getMediaItemAt(idx).mediaId.toLongOrNull()?.let { visibleById[it] }
            }
            _uiState.update { it.copy(queue = rebuiltQueue) }
            syncActiveTrackFromPlayer()
        } else {
            val currentQueue = _uiState.value.queue
            if (currentQueue.isNotEmpty()) {
                val filteredQueue = currentQueue.filter { visibleById.containsKey(it.id) }
                if (filteredQueue.size != currentQueue.size) {
                    val activeId = _uiState.value.currentTrack?.id
                    val nextIdx = activeId?.let { id -> filteredQueue.indexOfFirst { it.id == id } } ?: -1
                    _uiState.update {
                        it.copy(
                            queue = filteredQueue,
                            currentQueueIndex = nextIdx,
                            currentTrack = filteredQueue.getOrNull(nextIdx),
                            isPlaying = if (nextIdx >= 0) it.isPlaying else false,
                        )
                    }
                }
            }
        }
    }

    private fun syncActiveTrackFromPlayer(reason: Int? = null) {
        val player = mediaController ?: return
        syncAnchorFromPlayer()
        val index = player.currentMediaItemIndex
        val mediaId = player.currentMediaItem?.mediaId?.toLongOrNull()

        val state = _uiState.value
        val visibleTracksById = if (allScannedTracks.isEmpty()) {
            state.tracks.associateBy { it.id }
        } else {
            allScannedTracks.filterNot { isTrackDisallowed(it) }.associateBy { it.id }
        }
        val resolvedQueue = if (player.mediaItemCount > 0 &&
            visibleTracksById.isNotEmpty() &&
            (state.queue.isEmpty() || state.queue.size != player.mediaItemCount)
        ) {
            (0 until player.mediaItemCount).mapNotNull { i ->
                player.getMediaItemAt(i).mediaId.toLongOrNull()?.let { visibleTracksById[it] }
            }
        } else {
            state.queue
        }

        val matchedTrack = resolvedQueue.getOrNull(index)
            ?: state.tracks.firstOrNull { it.id == mediaId }
            ?: visibleTracksById[mediaId]

        val oldIndex = state.currentQueueIndex
        val isNaturalTimelineAdvance = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
            reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
        val userDirection = if (!isNaturalTimelineAdvance && pendingSkipDirections.isNotEmpty()) {
            pendingSkipDirections.removeFirst()
        } else {
            null
        }
        val resolvedDirection = when {
            userDirection != null -> userDirection
            isNaturalTimelineAdvance -> 1
            oldIndex >= 0 && index in resolvedQueue.indices && index != oldIndex -> {
                when {
                    oldIndex == resolvedQueue.lastIndex && index == 0 -> 1
                    oldIndex == 0 && index == resolvedQueue.lastIndex -> -1
                    index > oldIndex -> 1
                    else -> -1
                }
            }
            else -> 1
        }

        val nextTransition = if (matchedTrack != null) {
            val prevTransition = state.trackTransitionState
            if (prevTransition == null || prevTransition.track.id != matchedTrack.id || userDirection != null || isNaturalTimelineAdvance) {
                nextTransitionState(matchedTrack, resolvedDirection)
            } else {
                prevTransition
            }
        } else {
            state.trackTransitionState
        }

        val resolvedPos = resolvePositionWithSeekGrace(player)
        val duration = player.duration.takeIf { it > 0L } ?: matchedTrack?.durationMs ?: 0L
        val resolvedOffset = matchedTrack?.let { state.trackLyricOffsets[it.id] ?: 0L } ?: 0L
        _uiState.update {
            it.copy(
                queue = resolvedQueue,
                currentTrack = matchedTrack ?: it.currentTrack,
                trackTransitionState = nextTransition,
                trackTransitionSequence = nextTransition?.sequenceId ?: it.trackTransitionSequence,
                currentQueueIndex = if (index in resolvedQueue.indices) index else it.currentQueueIndex,
                trackTransitionDirection = resolvedDirection,
                positionMs = resolvedPos,
                durationMs = duration,
                activeLyricOffsetMs = resolvedOffset,
            )
        }
        if (matchedTrack != null) {
            loadActiveTrackDetails(matchedTrack)
            markTrackSeenAsync(matchedTrack.id)
        }
    }

    private fun markTrackSeenAsync(trackId: Long) {
        if (trackId !in _uiState.value.newTrackIds) return
        viewModelScope.launch {
            repository.markTrackSeen(trackId)
        }
    }

    private fun maybeRestoreLastPlaybackSnapshot() {
        if (attemptedColdRestore || userInteractedBeforeColdRestore) return
        if (!hasReceivedInitialSettings || !_uiState.value.hasLoadedSettings) return
        val controller = mediaController ?: return
        val availableTracks = if (allScannedTracks.isEmpty()) {
            _uiState.value.tracks.filterNot { isTrackDisallowed(it) }
        } else {
            allScannedTracks.filterNot { isTrackDisallowed(it) }
        }
        if (availableTracks.isEmpty()) return

        attemptedColdRestore = true
        if (controller.mediaItemCount > 0) {
            syncActiveTrackFromPlayer()
            return
        }

        viewModelScope.launch {
            val snapshot = repository.getPlaybackSnapshot() ?: return@launch
            if (userInteractedBeforeColdRestore) return@launch
            val trackById = availableTracks.associateBy { it.id }
            val restoredQueue = snapshot.queueIds().mapNotNull { trackById[it] }
                .ifEmpty {
                    snapshot.lastTrackId?.let { trackById[it] }?.let { listOf(it) } ?: emptyList()
                }
            if (restoredQueue.isEmpty()) return@launch

            val activeController = mediaController ?: return@launch
            if (activeController.mediaItemCount > 0 || userInteractedBeforeColdRestore) {
                syncActiveTrackFromPlayer()
                return@launch
            }

            val startIndex = snapshot.lastTrackId?.let { targetId ->
                restoredQueue.indexOfFirst { it.id == targetId }
            }?.takeIf { it >= 0 } ?: 0

            val targetTrack = restoredQueue[startIndex]
            val clampedPos = snapshot.lastPositionMs.coerceIn(
                0L,
                targetTrack.durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE,
            )

            activeController.setMediaItems(
                restoredQueue.map { it.toMediaItem() },
                startIndex,
                clampedPos,
            )
            activeController.prepare()

            anchorPositionMs = clampedPos
            anchorElapsedRealtimeMs = SystemClock.elapsedRealtime()

            val restoredTransition = nextTransitionState(targetTrack, 1)
            _uiState.update { state ->
                state.copy(
                    queue = restoredQueue,
                    currentQueueIndex = startIndex,
                    currentTrack = targetTrack,
                    trackTransitionState = restoredTransition,
                    trackTransitionSequence = restoredTransition.sequenceId,
                    isPlaying = false,
                    positionMs = clampedPos,
                    durationMs = targetTrack.durationMs,
                    activeLyricOffsetMs = state.trackLyricOffsets[targetTrack.id] ?: 0L,
                )
            }
            loadActiveTrackDetails(targetTrack)
        }
    }

    private fun loadActiveTrackDetails(track: AudioTrack) {
        activeTrackMetadataJob?.cancel()
        activeTrackMetadataJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeAudioSpec = null,
                    lyrics = null,
                    isLoadingLyrics = true,
                )
            }
            val spec = AudioSpecReader.readActiveTrackSpec(
                context = appContext,
                uri = track.contentUri,
                fileNameOrPath = track.fileName,
            )
            val lyrics = LyricsLoader.loadLyrics(appContext, track)
            _uiState.update { state ->
                if (state.currentTrack?.id == track.id) {
                    state.copy(
                        activeAudioSpec = spec,
                        lyrics = lyrics,
                        isLoadingLyrics = false,
                    )
                } else {
                    state
                }
            }
        }
    }

    private fun buildPlaylists(
        entities: List<PlaylistEntity>,
        crossRefs: List<PlaylistTrackCrossRef>,
        visibleTracks: List<AudioTrack>,
    ): List<PlaylistWithTracks> {
        val trackById = visibleTracks.associateBy { it.id }
        val refsByPlaylist = crossRefs.groupBy { it.playlistId }
        return entities.map { entity ->
            val orderedTracks = refsByPlaylist[entity.id]
                .orEmpty()
                .sortedBy { it.position }
                .mapNotNull { trackById[it.trackId] }
            PlaylistWithTracks(
                id = entity.id,
                name = entity.name,
                createdAt = entity.createdAt,
                tracks = orderedTracks,
            )
        }
    }

    private fun recomputeFilteredCollections(state: PlayerUiState): PlayerUiState {
        val q = state.debouncedSearchQuery.trim().lowercase()
        val trackById = state.tracks.associateBy { it.id }
        val likedTracks = state.favoriteTrackIds.mapNotNull { favId -> trackById[favId] }

        val baseTracks = if (state.showFavoritesOnly) {
            state.tracks.filter { it.id in state.favoriteTrackIds }
        } else {
            state.tracks
        }

        val matchingTracks = if (q.isEmpty()) {
            baseTracks
        } else {
            baseTracks.filter { track ->
                track.title.lowercase().contains(q) ||
                    track.artist.lowercase().contains(q) ||
                    track.album.lowercase().contains(q) ||
                    track.folderName.lowercase().contains(q)
            }
        }

        val sortedTracks = when (state.sortOption) {
            SortOption.TITLE -> matchingTracks.sortedWith(
                compareBy<AudioTrack> { it.indexLetter == '#' }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            )
            SortOption.ARTIST -> matchingTracks.sortedWith(
                compareBy<AudioTrack, String>(String.CASE_INSENSITIVE_ORDER) { it.artist }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            )
            SortOption.RECENTLY_ADDED -> matchingTracks.sortedByDescending { it.dateAddedSec }
            SortOption.MOST_PLAYED -> matchingTracks.sortedWith(
                compareByDescending<AudioTrack> { statsMap[it.id]?.playCount ?: 0 }
                    .thenByDescending { statsMap[it.id]?.totalListeningDurationMs ?: 0L }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            )
        }

        val artists = baseTracks
            .groupBy { it.artist }
            .map { (artistName, groupTracks) ->
                ArtistGroup(
                    name = artistName,
                    trackCount = groupTracks.size,
                    albumCount = groupTracks.map { it.album }.distinct().size,
                    artworkUri = groupTracks.firstOrNull()?.artworkUri,
                    tracks = groupTracks.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }),
                )
            }
            .filter { artist ->
                q.isEmpty() || artist.name.lowercase().contains(q)
            }
            .sortedWith(
                compareBy<ArtistGroup> { it.indexLetter == '#' }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            )

        val albums = baseTracks
            .groupBy { it.album to it.artist }
            .map { (key, groupTracks) ->
                AlbumGroup(
                    name = key.first,
                    artist = key.second,
                    trackCount = groupTracks.size,
                    artworkUri = groupTracks.firstOrNull()?.artworkUri,
                    tracks = groupTracks.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }),
                )
            }
            .filter { album ->
                q.isEmpty() ||
                    album.name.lowercase().contains(q) ||
                    album.artist.lowercase().contains(q)
            }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

        val filteredFolders = state.folders.filter { folder ->
            q.isEmpty() || folder.name.lowercase().contains(q) || folder.path.lowercase().contains(q)
        }

        val filteredPlaylists = state.playlists.filter { playlist ->
            q.isEmpty() || playlist.name.lowercase().contains(q)
        }

        val artistTracks = if (state.selectedArtistName != null) {
            state.tracks.filter { it.artist.equals(state.selectedArtistName, ignoreCase = true) }
        } else {
            emptyList()
        }

        val albumTracks = if (state.selectedAlbumName != null) {
            state.tracks.filter { it.album.equals(state.selectedAlbumName, ignoreCase = true) }
        } else {
            emptyList()
        }

        val folderTracks = if (state.selectedFolderPath != null) {
            state.tracks.filter {
                MediaStoreScanner.normalizeFolderPath(it.folderPath) == state.selectedFolderPath
            }
        } else {
            emptyList()
        }

        val selectedPlaylist = state.selectedPlaylistId?.let { id ->
            state.playlists.firstOrNull { it.id == id }
        }

        return state.copy(
            filteredTracks = sortedTracks,
            filteredArtists = artists,
            filteredAlbums = albums,
            filteredFolders = filteredFolders,
            filteredPlaylists = filteredPlaylists,
            likedTracks = likedTracks,
            selectedArtistTracks = artistTracks,
            selectedAlbumTracks = albumTracks,
            selectedFolderTracks = folderTracks,
            selectedPlaylistId = if (selectedPlaylist != null) state.selectedPlaylistId else null,
            selectedPlaylist = selectedPlaylist,
        )
    }

    private fun buildHomeStats(
        tracks: List<AudioTrack>,
        statsById: Map<Long, TrackPlaybackStatsEntity>,
        favoriteTrackIds: Set<Long>,
    ): HomeStats {
        val trackById = tracks.associateBy { it.id }
        val likedSongsCount = tracks.count { it.id in favoriteTrackIds }
        val losslessTracksCount = tracks.count { track ->
            val ext = track.fileName.substringAfterLast('.', "").lowercase()
            ext in LOSSLESS_EXTENSIONS
        }

        val trackSummaries = statsById.values.mapNotNull { stat ->
            val track = trackById[stat.trackId] ?: return@mapNotNull null
            TrackPlaySummary(
                track = track,
                playCount = stat.playCount,
                lastPlayedTimestamp = stat.lastPlayedTimestamp,
                totalListeningDurationMs = stat.totalListeningDurationMs,
            )
        }
        val totalListeningMs = trackSummaries.sumOf { it.totalListeningDurationMs }

        val mostPlayed = trackSummaries
            .filter { it.playCount > 0 }
            .sortedWith(
                compareByDescending<TrackPlaySummary> { it.playCount }
                    .thenByDescending { it.totalListeningDurationMs }
                    .thenByDescending { it.lastPlayedTimestamp }
            )
            .take(5)

        val nowMs = System.currentTimeMillis()
        val cutoff30Days = nowMs - 30L * 86_400_000L
        val cutoff7Days = nowMs - 7L * 86_400_000L

        fun buildPeriodStats(cutoffMs: Long): HomePeriodStats {
            val inPeriod = trackSummaries.filter { it.lastPlayedTimestamp >= cutoffMs }
            return HomePeriodStats(
                listeningDurationMs = inPeriod.sumOf { it.totalListeningDurationMs },
                mostPlayedTracks = inPeriod
                    .filter { it.playCount > 0 }
                    .sortedWith(
                        compareByDescending<TrackPlaySummary> { it.playCount }
                            .thenByDescending { it.totalListeningDurationMs }
                            .thenByDescending { it.lastPlayedTimestamp }
                    )
                    .take(5),
            )
        }

        val recentlyPlayed = trackSummaries
            .filter { it.lastPlayedTimestamp > 0L }
            .sortedByDescending { it.lastPlayedTimestamp }
            .take(20)

        val favoriteTrack = mostPlayed.firstOrNull()
            ?: favoriteTrackIds.firstNotNullOfOrNull { favId ->
                val track = trackById[favId] ?: return@firstNotNullOfOrNull null
                val stat = statsById[favId]
                TrackPlaySummary(
                    track = track,
                    playCount = stat?.playCount ?: 0,
                    lastPlayedTimestamp = stat?.lastPlayedTimestamp ?: 0L,
                    totalListeningDurationMs = stat?.totalListeningDurationMs ?: 0L,
                )
            }

        val favoriteArtist = trackSummaries
            .filter { it.playCount > 0 || it.totalListeningDurationMs > 0L }
            .groupBy { it.track.artist }
            .map { (artistName, summaries) ->
                FavoriteArtistSummary(
                    artistName = artistName,
                    totalPlays = summaries.sumOf { it.playCount },
                    totalListeningDurationMs = summaries.sumOf { it.totalListeningDurationMs },
                    trackCount = tracks.count { it.artist == artistName },
                    artworkUri = summaries.firstOrNull()?.track?.artworkUri,
                )
            }
            .maxWithOrNull(
                compareBy<FavoriteArtistSummary> { it.totalListeningDurationMs }
                    .thenBy { it.totalPlays }
            )

        val formatCounts = HashMap<String, Int>()
        for (track in tracks) {
            val rawExt = if (track.fileName.contains('.')) {
                track.fileName.substringAfterLast('.', "").trim().uppercase()
            } else {
                ""
            }
            val key = rawExt.ifBlank { "OTHER" }
            formatCounts[key] = (formatCounts[key] ?: 0) + 1
        }
        val sortedFormatBreakdown = LinkedHashMap<String, Int>(formatCounts.size)
        formatCounts.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.value }
                    .thenBy { it.key }
            )
            .forEach { (ext, count) ->
                sortedFormatBreakdown[ext] = count
            }

        return HomeStats(
            totalTracks = tracks.size,
            losslessTracksCount = losslessTracksCount,
            formatBreakdown = sortedFormatBreakdown,
            totalListeningDurationMs = totalListeningMs,
            likedSongsCount = likedSongsCount,
            favoriteTrack = favoriteTrack,
            favoriteArtist = favoriteArtist,
            mostPlayedTracks = mostPlayed,
            recentlyPlayedTracks = recentlyPlayed,
            last30Days = buildPeriodStats(cutoff30Days),
            last7Days = buildPeriodStats(cutoff7Days),
        )
    }

    private companion object {
        private val LOSSLESS_EXTENSIONS = setOf("flac", "alac", "wav", "aiff", "aif", "ape", "wv", "dsf", "dff")
    }

    private fun AudioTrack.toMediaItem(): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setArtworkUri(artworkUri)
            .setDurationMs(durationMs.takeIf { it > 0L })
            .build()

        return MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(contentUri)
            .setMediaMetadata(metadata)
            .build()
    }

    private fun mapRepeatMode(mode: Int): RepeatModeState = when (mode) {
        Player.REPEAT_MODE_ALL -> RepeatModeState.ALL
        Player.REPEAT_MODE_ONE -> RepeatModeState.ONE
        else -> RepeatModeState.OFF
    }

    private fun mapToPlayerRepeatMode(state: RepeatModeState): Int = when (state) {
        RepeatModeState.ALL -> Player.REPEAT_MODE_ALL
        RepeatModeState.ONE -> Player.REPEAT_MODE_ONE
        RepeatModeState.OFF -> Player.REPEAT_MODE_OFF
    }

    override fun onCleared() {
        libraryScanJob?.cancel()
        positionTickerJob?.cancel()
        activeTrackMetadataJob?.cancel()
        mediaStoreObserver?.let { observer ->
            runCatching { appContext.contentResolver.unregisterContentObserver(observer) }
        }
        mediaStoreObserver = null
        mediaController?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        mediaController = null
        super.onCleared()
    }

    private data class PreferencesBundle(
        val favorites: Set<Long>,
        val excluded: List<ExcludedFolderEntity>,
        val playlists: List<PlaylistEntity>,
        val playlistRefs: List<PlaylistTrackCrossRef>,
        val stats: List<TrackPlaybackStatsEntity>,
        val eq: EqState,
        val settings: AppSettingsEntity,
        val lyricOffsets: Map<Long, Long>,
        val runtimeInfo: PlaybackRuntimeInfo,
        val hiddenTracks: Set<Long>,
        val trackOverrides: Map<Long, TrackOverrideEntity>,
        val newTrackIds: Set<Long>,
    )
}
