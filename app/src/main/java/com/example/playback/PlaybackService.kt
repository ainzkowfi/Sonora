package com.example.playback

import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.example.MainActivity
import com.example.data.AppDatabase
import com.example.data.LibraryPreferencesRepository
import com.example.data.MediaStoreScanner
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.ListeningExecutorService
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import kotlin.math.pow

enum class SleepTimerOption(val label: String, val durationMs: Long) {
    OFF("Off", 0L),
    MIN_15("15 min", 15 * 60_000L),
    MIN_30("30 min", 30 * 60_000L),
    MIN_45("45 min", 45 * 60_000L),
    MIN_60("60 min", 60 * 60_000L),
    END_OF_TRACK("End of Track", -1L),
}

@Immutable
data class PlaybackRuntimeInfo(
    val sleepTimerOption: SleepTimerOption = SleepTimerOption.OFF,
    val sleepTimerRemainingMs: Long = 0L,
    val activeReplayGainDb: Float? = null,
)

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ioStatsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private lateinit var effectsManager: AudioEffectsManager
    private lateinit var repository: LibraryPreferencesRepository
    private lateinit var audioManager: AudioManager

    private var replayGainEnabled: Boolean = true
    private var bluetoothAutoResumeEnabled: Boolean = false
    private var hasRestoredRepeatMode: Boolean = false
    private var activeReplayGainDb: Float? = null
    private var replayGainTargetLinear: Float = 1.0f
    private var currentNormalizedVolume: Float = 1.0f
    private var sleepFadeMultiplier: Float = 1.0f

    private var sleepTimerOption: SleepTimerOption = SleepTimerOption.OFF
    private var sleepDeadlineElapsedMs: Long = 0L
    private var sleepEndOfTrackMediaId: String? = null

    private var serviceStartedElapsedMs: Long = 0L
    private var lastAutoResumeElapsedMs: Long = 0L

    // Persistent Listening Duration & Strict Natural Completion (>= 90%) Play Count tracking
    private var activeStatsTrackId: Long? = null
    private var activeStatsTrackDurationMs: Long = 0L
    private var activeTrackAccumulatedPlayMs: Long = 0L
    private var activeListeningLastTickElapsedMs: Long = 0L
    private var activeUnflushedListeningMs: Long = 0L
    private var activePlayCountRecorded: Boolean = false

    private var replayGainJob: Job? = null
    private var volumeEaseJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var periodicSnapshotJob: Job? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            if (SystemClock.elapsedRealtime() - serviceStartedElapsedMs < DEVICE_CALLBACK_GRACE_MS) {
                return
            }
            val hasExternalAudioOutput = addedDevices.any { device ->
                device.isSink && device.type in EXTERNAL_AUDIO_OUTPUT_TYPES
            }
            if (hasExternalAudioOutput) {
                maybeAutoResumeOnAccessoryConnect()
            }
        }
    }

    private val hardwareConnectReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            when (intent.action) {
                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    maybeAutoResumeOnAccessoryConnect()
                }
                AudioManager.ACTION_HEADSET_PLUG -> {
                    if (intent.getIntExtra("state", 0) == 1) {
                        maybeAutoResumeOnAccessoryConnect()
                    }
                }
            }
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            effectsManager.attachToAudioSession(audioSessionId)
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            if (!hasRestoredRepeatMode) return
            ioStatsScope.launch {
                repository.setRepeatMode(repeatMode)
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val p = player
            if (isPlaying) {
                if (activeStatsTrackId == null) {
                    activeStatsTrackId = p?.currentMediaItem?.mediaId?.toLongOrNull()
                    activeStatsTrackDurationMs = resolveTrackDurationMs(p, p?.currentMediaItem)
                } else if (activeStatsTrackDurationMs <= 0L) {
                    activeStatsTrackDurationMs = resolveTrackDurationMs(p, p?.currentMediaItem)
                }
                activeListeningLastTickElapsedMs = SystemClock.elapsedRealtime()
            } else {
                accumulateActiveListeningDelta()
                flushListeningDurationOnly()
                persistCurrentPlaybackSnapshot()
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                persistCurrentPlaybackSnapshot()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val p = player
            accumulateActiveListeningDelta()

            val prevTrackId = activeStatsTrackId
            val prevDurationMs = activeStatsTrackDurationMs
            val prevAccumulatedPlayMs = activeTrackAccumulatedPlayMs
            val prevPlayCountRecorded = activePlayCountRecorded
            val isNaturalCompletion = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
            val meetsCompletionThreshold = prevDurationMs > 0L &&
                prevAccumulatedPlayMs >= (prevDurationMs * COMPLETION_THRESHOLD_RATIO).toLong()

            if (prevTrackId != null && !prevPlayCountRecorded && isNaturalCompletion && meetsCompletionThreshold) {
                val delta = activeUnflushedListeningMs.coerceAtLeast(0L)
                activeUnflushedListeningMs = 0L
                val playedAt = System.currentTimeMillis()
                ioStatsScope.launch {
                    repository.recordQualifiedPlay(prevTrackId, playedAt, delta)
                }
            } else {
                flushListeningDurationOnly()
            }

            // Reset session counters for the newly active track
            activeStatsTrackId = mediaItem?.mediaId?.toLongOrNull()
            activeStatsTrackDurationMs = resolveTrackDurationMs(p, mediaItem)
            activeTrackAccumulatedPlayMs = 0L
            activeUnflushedListeningMs = 0L
            activePlayCountRecorded = false
            activeListeningLastTickElapsedMs = if (p?.isPlaying == true) SystemClock.elapsedRealtime() else 0L

            if (sleepTimerOption == SleepTimerOption.END_OF_TRACK && p != null) {
                val currentId = mediaItem?.mediaId
                if (sleepEndOfTrackMediaId != null && currentId != sleepEndOfTrackMediaId) {
                    p.pause()
                    clearSleepTimerState()
                }
            }
            applyReplayGainForMediaItem(mediaItem)
            persistCurrentPlaybackSnapshot()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val p = player ?: return
            val resolvedDuration = resolveTrackDurationMs(p, p.currentMediaItem)
            if (resolvedDuration > 0L) {
                activeStatsTrackDurationMs = resolvedDuration
            }

            if (playbackState == Player.STATE_ENDED) {
                accumulateActiveListeningDelta()
                val trackId = activeStatsTrackId ?: p.currentMediaItem?.mediaId?.toLongOrNull()
                val durationMs = activeStatsTrackDurationMs.takeIf { it > 0L }
                    ?: resolveTrackDurationMs(p, p.currentMediaItem)
                val meetsCompletionThreshold = durationMs > 0L &&
                    activeTrackAccumulatedPlayMs >= (durationMs * COMPLETION_THRESHOLD_RATIO).toLong()

                if (trackId != null && !activePlayCountRecorded && meetsCompletionThreshold) {
                    activePlayCountRecorded = true
                    val delta = activeUnflushedListeningMs.coerceAtLeast(0L)
                    activeUnflushedListeningMs = 0L
                    val playedAt = System.currentTimeMillis()
                    ioStatsScope.launch {
                        repository.recordQualifiedPlay(trackId, playedAt, delta)
                    }
                } else {
                    flushListeningDurationOnly()
                }

                if (sleepTimerOption == SleepTimerOption.END_OF_TRACK) {
                    clearSleepTimerState()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        serviceStartedElapsedMs = SystemClock.elapsedRealtime()
        effectsManager = AudioEffectsManager.getInstance(applicationContext)
        repository = LibraryPreferencesRepository(AppDatabase.getInstance(applicationContext))
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager

        val renderersFactory = DefaultRenderersFactory(this)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.CONTENT_TYPE_MUSIC)
            .build()

        val exoPlayer = ExoPlayer.Builder(this, renderersFactory)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        val offloadPreferences = TrackSelectionParameters.AudioOffloadPreferences.Builder()
            .setAudioOffloadMode(TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED)
            .setIsGaplessSupportRequired(true)
            .build()

        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setAudioOffloadPreferences(offloadPreferences)
            .build()

        // Default to Repeat All out-of-the-box until any user-selected override loads
        exoPlayer.repeatMode = Player.REPEAT_MODE_ALL
        exoPlayer.addListener(playerListener)
        effectsManager.attachToAudioSession(exoPlayer.audioSessionId)

        val sessionActivityIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build()
        )

        val bitmapLoader = CacheBitmapLoader(DownscalingBitmapLoader(this, MAX_ARTWORK_DIM_PX))

        mediaSession = MediaSession.Builder(this, exoPlayer)
            .setSessionActivity(sessionActivityIntent)
            .setBitmapLoader(bitmapLoader)
            .setCallback(object : MediaSession.Callback {
                override fun onConnect(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                ): MediaSession.ConnectionResult {
                    val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                        .buildUpon()
                        .add(SessionCommand(CMD_SET_SLEEP_TIMER, Bundle.EMPTY))
                        .build()
                    return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                        .setAvailableSessionCommands(sessionCommands)
                        .build()
                }

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle,
                ): ListenableFuture<SessionResult> {
                    if (customCommand.customAction == CMD_SET_SLEEP_TIMER) {
                        val optionName = args.getString(ARG_SLEEP_TIMER_OPTION).orEmpty()
                        val option = SleepTimerOption.entries.firstOrNull { it.name == optionName }
                            ?: SleepTimerOption.OFF
                        setSleepTimer(option)
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    return super.onCustomCommand(session, controller, customCommand, args)
                }
            })
            .build()

        player = exoPlayer

        restorePersistedRepeatMode()
        observeAppSettings()
        registerAccessoryMonitors()
        startPeriodicPlaybackCheckpoint()
    }

    private fun resolveTrackDurationMs(p: Player?, mediaItem: MediaItem?): Long {
        val playerDur = p?.duration?.takeIf { it > 0L && it != C.TIME_UNSET }
        if (playerDur != null) return playerDur
        val metaDur = mediaItem?.mediaMetadata?.durationMs?.takeIf { it > 0L }
        return metaDur ?: 0L
    }

    private fun accumulateActiveListeningDelta() {
        val currentPlayer = player
        if (currentPlayer != null && activeStatsTrackDurationMs <= 0L) {
            val resolved = resolveTrackDurationMs(currentPlayer, currentPlayer.currentMediaItem)
            if (resolved > 0L) {
                activeStatsTrackDurationMs = resolved
            }
        }
        val now = SystemClock.elapsedRealtime()
        if (activeListeningLastTickElapsedMs > 0L && currentPlayer?.isPlaying == true) {
            val delta = (now - activeListeningLastTickElapsedMs).coerceAtLeast(0L)
            activeUnflushedListeningMs += delta
            activeTrackAccumulatedPlayMs += delta
        }
        activeListeningLastTickElapsedMs = if (currentPlayer?.isPlaying == true) now else 0L
    }

    private fun flushListeningDurationOnly(scope: CoroutineScope = ioStatsScope) {
        val trackId = activeStatsTrackId ?: return
        val delta = activeUnflushedListeningMs
        if (delta <= 0L) return
        activeUnflushedListeningMs = 0L
        scope.launch {
            repository.addListeningDuration(trackId, delta)
        }
    }

    private fun restorePersistedRepeatMode() {
        mainScope.launch {
            val persistedMode = withContext(Dispatchers.IO) {
                repository.getAppSettings().repeatMode
            }
            val validMode = when (persistedMode) {
                Player.REPEAT_MODE_OFF,
                Player.REPEAT_MODE_ONE,
                Player.REPEAT_MODE_ALL -> persistedMode
                else -> Player.REPEAT_MODE_ALL
            }
            player?.repeatMode = validMode
            hasRestoredRepeatMode = true
        }
    }

    private fun observeAppSettings() {
        mainScope.launch {
            repository.appSettings.collect { settings ->
                val replayGainChanged = settings.replayGainEnabled != replayGainEnabled
                replayGainEnabled = settings.replayGainEnabled
                bluetoothAutoResumeEnabled = settings.bluetoothAutoResumeEnabled
                if (replayGainChanged) {
                    recomputeReplayGainTargetVolume()
                }
            }
        }
    }

    private fun registerAccessoryMonitors() {
        runCatching {
            audioManager.registerAudioDeviceCallback(audioDeviceCallback, mainHandler)
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(AudioManager.ACTION_HEADSET_PLUG)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(hardwareConnectReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(hardwareConnectReceiver, filter)
            }
        }
    }

    private fun maybeAutoResumeOnAccessoryConnect() {
        if (!bluetoothAutoResumeEnabled) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastAutoResumeElapsedMs < 2_000L) return
        val currentPlayer = player ?: return
        if (currentPlayer.mediaItemCount == 0 || currentPlayer.isPlaying) return

        lastAutoResumeElapsedMs = now
        mainHandler.post {
            val p = player ?: return@post
            if (!p.isPlaying && p.mediaItemCount > 0) {
                if (p.playbackState == Player.STATE_IDLE) {
                    p.prepare()
                }
                p.play()
            }
        }
    }

    private fun applyReplayGainForMediaItem(mediaItem: MediaItem?) {
        replayGainJob?.cancel()
        val uri = mediaItem?.localConfiguration?.uri
        if (uri == null) {
            activeReplayGainDb = null
            recomputeReplayGainTargetVolume()
            return
        }

        replayGainJob = mainScope.launch {
            val gainDb = withContext(Dispatchers.IO) {
                MediaStoreScanner.readReplayGainTrackDb(applicationContext, uri)
            }
            activeReplayGainDb = gainDb
            recomputeReplayGainTargetVolume()
        }
    }

    private fun recomputeReplayGainTargetVolume() {
        val db = activeReplayGainDb
        val linear = if (replayGainEnabled && db != null) {
            10f.pow(db / 20f).coerceIn(MIN_REPLAY_GAIN_LINEAR, 1.0f)
        } else {
            1.0f
        }
        replayGainTargetLinear = linear
        _runtimeInfo.update { it.copy(activeReplayGainDb = if (replayGainEnabled) db else null) }

        volumeEaseJob?.cancel()
        volumeEaseJob = mainScope.launch {
            val start = currentNormalizedVolume
            val steps = 12
            for (step in 1..steps) {
                val t = step / steps.toFloat()
                currentNormalizedVolume = start + (linear - start) * t
                applyCombinedVolume()
                delay(24L)
            }
            currentNormalizedVolume = linear
            applyCombinedVolume()
        }
    }

    private fun applyCombinedVolume() {
        player?.volume = (currentNormalizedVolume * sleepFadeMultiplier).coerceIn(0f, 1.0f)
    }

    private fun setSleepTimer(option: SleepTimerOption) {
        sleepTimerJob?.cancel()
        sleepTimerOption = option
        sleepFadeMultiplier = 1.0f
        applyCombinedVolume()

        when (option) {
            SleepTimerOption.OFF -> {
                clearSleepTimerState()
                return
            }
            SleepTimerOption.END_OF_TRACK -> {
                val p = player
                sleepEndOfTrackMediaId = p?.currentMediaItem?.mediaId
                val remaining = if (p != null && p.duration > 0L) {
                    (p.duration - p.currentPosition).coerceAtLeast(0L)
                } else {
                    0L
                }
                _runtimeInfo.update {
                    it.copy(
                        sleepTimerOption = SleepTimerOption.END_OF_TRACK,
                        sleepTimerRemainingMs = remaining,
                    )
                }
                sleepTimerJob = mainScope.launch {
                    while (isActive && sleepTimerOption == SleepTimerOption.END_OF_TRACK) {
                        val currentP = player
                        val trackRemaining = if (currentP != null && currentP.duration > 0L) {
                            (currentP.duration - currentP.currentPosition).coerceAtLeast(0L)
                        } else {
                            0L
                        }
                        if (currentP != null && currentP.isPlaying && currentP.duration > 0L && trackRemaining <= FADE_OUT_WINDOW_MS) {
                            sleepFadeMultiplier = (trackRemaining.toFloat() / FADE_OUT_WINDOW_MS.toFloat()).coerceIn(0f, 1f)
                            applyCombinedVolume()
                        } else {
                            sleepFadeMultiplier = 1.0f
                            applyCombinedVolume()
                        }
                        _runtimeInfo.update {
                            it.copy(
                                sleepTimerOption = SleepTimerOption.END_OF_TRACK,
                                sleepTimerRemainingMs = trackRemaining,
                            )
                        }
                        delay(200L)
                    }
                }
            }
            else -> {
                sleepEndOfTrackMediaId = null
                sleepDeadlineElapsedMs = SystemClock.elapsedRealtime() + option.durationMs
                _runtimeInfo.update {
                    it.copy(
                        sleepTimerOption = option,
                        sleepTimerRemainingMs = option.durationMs,
                    )
                }
                sleepTimerJob = mainScope.launch {
                    while (isActive) {
                        val remaining = (sleepDeadlineElapsedMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                        if (remaining <= FADE_OUT_WINDOW_MS) {
                            sleepFadeMultiplier = (remaining.toFloat() / FADE_OUT_WINDOW_MS.toFloat()).coerceIn(0f, 1f)
                            applyCombinedVolume()
                        } else {
                            sleepFadeMultiplier = 1.0f
                            applyCombinedVolume()
                        }

                        _runtimeInfo.update {
                            it.copy(
                                sleepTimerOption = option,
                                sleepTimerRemainingMs = remaining,
                            )
                        }

                        if (remaining <= 0L) {
                            player?.pause()
                            clearSleepTimerState()
                            break
                        }
                        delay(200L)
                    }
                }
            }
        }
    }

    private fun clearSleepTimerState() {
        sleepTimerJob?.cancel()
        sleepTimerOption = SleepTimerOption.OFF
        sleepDeadlineElapsedMs = 0L
        sleepEndOfTrackMediaId = null
        sleepFadeMultiplier = 1.0f
        applyCombinedVolume()
        _runtimeInfo.update {
            it.copy(
                sleepTimerOption = SleepTimerOption.OFF,
                sleepTimerRemainingMs = 0L,
            )
        }
    }

    private fun startPeriodicPlaybackCheckpoint() {
        periodicSnapshotJob?.cancel()
        periodicSnapshotJob = mainScope.launch {
            var tickCount = 0
            while (isActive) {
                delay(500L)
                if (player?.isPlaying == true) {
                    accumulateActiveListeningDelta()
                    tickCount++
                    if (tickCount >= 10) {
                        tickCount = 0
                        flushListeningDurationOnly()
                        persistCurrentPlaybackSnapshot()
                    }
                }
            }
        }
    }

    private fun persistCurrentPlaybackSnapshot(scope: CoroutineScope = ioStatsScope) {
        val currentPlayer = player ?: return
        if (currentPlayer.mediaItemCount == 0) return
        val currentId = currentPlayer.currentMediaItem?.mediaId?.toLongOrNull() ?: return
        val queueIds = (0 until currentPlayer.mediaItemCount).mapNotNull { idx ->
            currentPlayer.getMediaItemAt(idx).mediaId.toLongOrNull()
        }
        val positionMs = currentPlayer.currentPosition.coerceAtLeast(0L)
        scope.launch {
            repository.savePlaybackSnapshot(
                lastTrackId = currentId,
                queueTrackIds = queueIds,
                positionMs = positionMs,
            )
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        accumulateActiveListeningDelta()
        flushListeningDurationOnly()
        persistCurrentPlaybackSnapshot()
        val currentPlayer = player
        if (currentPlayer == null || !currentPlayer.playWhenReady || currentPlayer.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        accumulateActiveListeningDelta()
        val finalPersistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        flushListeningDurationOnly(finalPersistScope)
        persistCurrentPlaybackSnapshot(finalPersistScope)
        runCatching { audioManager.unregisterAudioDeviceCallback(audioDeviceCallback) }
        runCatching { unregisterReceiver(hardwareConnectReceiver) }
        sleepTimerJob?.cancel()
        volumeEaseJob?.cancel()
        replayGainJob?.cancel()
        periodicSnapshotJob?.cancel()
        player?.removeListener(playerListener)
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        player = null
        mainScope.cancel()
        ioStatsScope.cancel()
        super.onDestroy()
    }

    private class DownscalingBitmapLoader(
        private val context: Context,
        private val maxDimensionPx: Int,
    ) : BitmapLoader {

        private val executor: ListeningExecutorService =
            MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())

        override fun supportsMimeType(mimeType: String): Boolean {
            return mimeType.startsWith("image/")
        }

        override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> {
            return executor.submit<Bitmap> {
                decodeSampledBitmapFromBytes(data, maxDimensionPx)
                    ?: throw IllegalArgumentException("Unable to decode embedded artwork bytes")
            }
        }

        override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
            return executor.submit<Bitmap> {
                val fromStream = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val rawBytes = stream.readBytes()
                        decodeSampledBitmapFromBytes(rawBytes, maxDimensionPx)
                    }
                }.getOrNull()

                if (fromStream != null) {
                    return@submit fromStream
                }

                val retriever = MediaMetadataRetriever()
                val embedded = try {
                    retriever.setDataSource(context, uri)
                    retriever.embeddedPicture?.let { bytes ->
                        decodeSampledBitmapFromBytes(bytes, maxDimensionPx)
                    }
                } catch (_: Throwable) {
                    null
                } finally {
                    runCatching { retriever.release() }
                }

                embedded ?: throw IllegalArgumentException("No artwork available for URI: $uri")
            }
        }
    }

    companion object {
        const val MAX_ARTWORK_DIM_PX = 512
        const val CMD_SET_SLEEP_TIMER = "com.example.playback.SET_SLEEP_TIMER"
        const val ARG_SLEEP_TIMER_OPTION = "sleep_timer_option"

        private const val FADE_OUT_WINDOW_MS = 10_000L
        private const val MIN_REPLAY_GAIN_LINEAR = 0.15f
        private const val DEVICE_CALLBACK_GRACE_MS = 2_500L
        private const val COMPLETION_THRESHOLD_RATIO = 0.90

        private val EXTERNAL_AUDIO_OUTPUT_TYPES = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_HEARING_AID,
        )

        private val _runtimeInfo = MutableStateFlow(PlaybackRuntimeInfo())
        val runtimeInfo: StateFlow<PlaybackRuntimeInfo> = _runtimeInfo.asStateFlow()

        fun decodeSampledBitmapFromBytes(bytes: ByteArray, maxDimPx: Int = MAX_ARTWORK_DIM_PX): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val srcW = bounds.outWidth
            val srcH = bounds.outHeight
            if (srcW <= 0 || srcH <= 0) return null

            var sampleSize = 1
            while ((srcW / sampleSize) > maxDimPx * 2 || (srcH / sampleSize) > maxDimPx * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return null
            if (decoded.width <= maxDimPx && decoded.height <= maxDimPx) {
                return decoded
            }

            val scale = minOf(
                maxDimPx.toFloat() / decoded.width.toFloat(),
                maxDimPx.toFloat() / decoded.height.toFloat(),
            )
            val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
            val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
            if (scaled !== decoded) {
                decoded.recycle()
            }
            return scaled
        }

        fun downscaleArtworkBytes(rawBytes: ByteArray, maxDimPx: Int = MAX_ARTWORK_DIM_PX): ByteArray? {
            val scaled = decodeSampledBitmapFromBytes(rawBytes, maxDimPx) ?: return null
            return ByteArrayOutputStream().use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
                if (!scaled.isRecycled) scaled.recycle()
                out.toByteArray()
            }
        }
    }
}
