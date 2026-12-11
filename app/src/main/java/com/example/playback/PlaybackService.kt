package com.example.playback

import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.example.MainActivity
import com.example.R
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
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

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
    private var outgoingPlayer: ExoPlayer? = null
    private var activePrimaryVisualizerSink: AudioSink? = null
    private var mediaSession: MediaSession? = null
    private lateinit var effectsManager: AudioEffectsManager
    private lateinit var repository: LibraryPreferencesRepository
    private lateinit var audioManager: AudioManager
    private lateinit var renderersFactory: DefaultRenderersFactory

    private var replayGainEnabled: Boolean = true
    private var directBypassEnabled: Boolean = false
    private var playbackSpeed: Float = 1.0f
    private var bluetoothAutoResumeEnabled: Boolean = false
    private var gaplessPlaybackEnabled: Boolean = true
    private var crossfadeDurationSec: Int = 0
    private var playPauseFadeEnabled: Boolean = true
    private var playPauseFadeMs: Int = 350

    private var hasRestoredRepeatMode: Boolean = false
    private var userModifiedRepeatMode: Boolean = false
    private var isApplyingRestoredRepeatMode: Boolean = false
    private var desiredRepeatMode: Int = Player.REPEAT_MODE_ALL
    private var consecutivePlaybackErrors: Int = 0
    private var lastMediaItemTransitionElapsedMs: Long = 0L
    private var lastMediaItemTransitionReason: Int = Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED
    private var lastErroredTrackMediaId: String? = null
    private var currentTrackErrorAttempts: Int = 0
    private var lastErrorAdvanceFromMediaId: String? = null
    private var lastArtworkAttemptedMediaId: String? = null
    private var activeReplayGainDb: Float? = null
    private var replayGainTargetLinear: Float = 1.0f
    private var currentNormalizedVolume: Float = 1.0f
    private var sleepFadeMultiplier: Float = 1.0f
    private var playPauseFadeMultiplier: Float = 1.0f
    private var crossfadeIncomingGain: Float = 1.0f
    private var eqTransitionDuckMultiplier: Float = 1.0f
    private var audioFocusVolumeMultiplier: Float = 1.0f
    private var audioFocusDuckMultiplier: Float = 1.0f

    private var favoriteTrackIdsCache: Set<Long> = emptySet()

    private var sleepTimerOption: SleepTimerOption = SleepTimerOption.OFF
    private var sleepDeadlineElapsedMs: Long = 0L
    private var sleepEndOfTrackMediaId: String? = null

    private var serviceStartedElapsedMs: Long = 0L
    private var lastAutoResumeElapsedMs: Long = 0L

    // Play/Pause fade, AudioFocus fade & Dual-player crossfade control
    private var isPausingWithFade: Boolean = false
    private var isCrossfadeHandoffActive: Boolean = false
    private var crossfadeTriggeredTransition: Boolean = false
    private val isCrossfadingTrackId = AtomicReference<String?>(null)
    private var outgoingStartLinearGain: Float = 1.0f
    private var hasAudioFocus: Boolean = false
    private var wasPlayingBeforeFocusLoss: Boolean = false
    private var audioFocusRequest: AudioFocusRequest? = null

    // Persistent Listening Duration, 5s Recent Play & Strict Natural Completion (>= 90%) Play Count tracking
    private var activeStatsTrackId: Long? = null
    private var activeStatsTrackDurationMs: Long = 0L
    private var activeTrackAccumulatedPlayMs: Long = 0L
    private var activeListeningLastTickElapsedMs: Long = 0L
    private var activeUnflushedListeningMs: Long = 0L
    private var activePlayCountRecorded: Boolean = false
    private var activeRecentPlayRecorded: Boolean = false

    private var replayGainJob: Job? = null
    private var artworkJob: Job? = null
    private var volumeEaseJob: Job? = null
    private var playPauseFadeJob: Job? = null
    private var audioFocusFadeJob: Job? = null
    private var crossfadeMonitorJob: Job? = null
    private var crossfadeRampJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var periodicSnapshotJob: Job? = null

    private lateinit var loadControl: DefaultLoadControl

    private val mainHandler = Handler(Looper.getMainLooper())

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        handleAudioFocusChange(focusChange)
    }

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
            desiredRepeatMode = repeatMode
            if (!isApplyingRestoredRepeatMode) {
                userModifiedRepeatMode = true
                hasRestoredRepeatMode = true
                ioStatsScope.launch {
                    repository.setRepeatMode(repeatMode)
                }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val p = player
            if (isPlaying) {
                consecutivePlaybackErrors = 0
                currentTrackErrorAttempts = 0
                lastErroredTrackMediaId = null
                lastErrorAdvanceFromMediaId = null
                if (playPauseFadeJob?.isActive != true && !isPausingWithFade && playPauseFadeMultiplier < 0.99f) {
                    playPauseFadeMultiplier = 1.0f
                    applyCombinedVolume()
                }
                if (activeStatsTrackId == null) {
                    activeStatsTrackId = p?.currentMediaItem?.mediaId?.toLongOrNull()
                    activeStatsTrackDurationMs = resolveTrackDurationMs(p, p?.currentMediaItem)
                } else if (activeStatsTrackDurationMs <= 0L) {
                    activeStatsTrackDurationMs = resolveTrackDurationMs(p, p?.currentMediaItem)
                }
                activeListeningLastTickElapsedMs = SystemClock.elapsedRealtime()
            } else {
                if (isCrossfadeHandoffActive && p?.playWhenReady == false) {
                    cancelActiveCrossfade()
                }
                accumulateActiveListeningDelta()
                flushListeningDurationOnly()
                persistCurrentPlaybackSnapshot()
            }
            updateNotificationMediaButtons()
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                if (!crossfadeTriggeredTransition && isCrossfadeHandoffActive) {
                    cancelActiveCrossfade()
                }
                persistCurrentPlaybackSnapshot()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val p = player
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED &&
                mediaItem != null &&
                mediaItem.mediaId.toLongOrNull() == activeStatsTrackId
            ) {
                if (mediaItem.mediaMetadata.artworkData == null) {
                    updateActiveTrackVinylArtwork(mediaItem)
                }
                updateNotificationMediaButtons()
                return
            }

            val wasCrossfadeTransition = crossfadeTriggeredTransition
            crossfadeTriggeredTransition = false

            if (!wasCrossfadeTransition && isCrossfadeHandoffActive) {
                cancelActiveCrossfade()
            }

            accumulateActiveListeningDelta()

            val prevTrackId = activeStatsTrackId
            val prevDurationMs = activeStatsTrackDurationMs
            val prevAccumulatedPlayMs = activeTrackAccumulatedPlayMs
            val prevPlayCountRecorded = activePlayCountRecorded
            val isNaturalCompletion = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT ||
                wasCrossfadeTransition

            val effectiveMinRatio = if (wasCrossfadeTransition) 0.72 else COMPLETION_THRESHOLD_RATIO
            val meetsCompletionThreshold = prevDurationMs > 0L &&
                prevAccumulatedPlayMs >= (prevDurationMs * effectiveMinRatio).toLong()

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

            val incomingMediaId = mediaItem?.mediaId
            if (incomingMediaId != lastErroredTrackMediaId) {
                currentTrackErrorAttempts = 0
                lastErroredTrackMediaId = null
            }
            if (incomingMediaId != lastArtworkAttemptedMediaId) {
                lastArtworkAttemptedMediaId = null
            }
            lastMediaItemTransitionElapsedMs = SystemClock.elapsedRealtime()
            lastMediaItemTransitionReason = reason

            // Reset session counters for the newly active track
            activeStatsTrackId = incomingMediaId?.toLongOrNull()
            activeStatsTrackDurationMs = resolveTrackDurationMs(p, mediaItem)
            activeTrackAccumulatedPlayMs = 0L
            activeUnflushedListeningMs = 0L
            activePlayCountRecorded = false
            activeRecentPlayRecorded = false
            activeListeningLastTickElapsedMs = if (p?.isPlaying == true) SystemClock.elapsedRealtime() else 0L

            if (sleepTimerOption == SleepTimerOption.END_OF_TRACK && p != null) {
                val currentId = mediaItem?.mediaId
                if (sleepEndOfTrackMediaId != null && currentId != sleepEndOfTrackMediaId) {
                    p.pause()
                    clearSleepTimerState()
                }
            }
            applyReplayGainForMediaItem(mediaItem)
            updateActiveTrackVinylArtwork(mediaItem)
            updateNotificationMediaButtons()
            persistCurrentPlaybackSnapshot()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val p = player ?: return
            if (playbackState == Player.STATE_READY) {
                consecutivePlaybackErrors = 0
            }
            val resolvedDuration = resolveTrackDurationMs(p, p.currentMediaItem)
            if (resolvedDuration > 0L) {
                activeStatsTrackDurationMs = resolvedDuration
            }

            if (playbackState == Player.STATE_ENDED) {
                cancelActiveCrossfade()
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
                    p.pause()
                    clearSleepTimerState()
                    VisualizerAudioTap.clear()
                    return
                }

                // ExoPlayer natively handles REPEAT_MODE_ALL and REPEAT_MODE_ONE transitions
                // before STATE_ENDED. Never call seekTo/seekToNextMediaItem here to prevent double-skips.
                if (p.repeatMode == Player.REPEAT_MODE_OFF) {
                    p.playWhenReady = false
                }
                VisualizerAudioTap.clear()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val p = player ?: return
            handlePlayerError(p, error)
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                val p = player
                if (p != null) {
                    p.pauseAtEndOfMediaItems = false
                    if ((hasRestoredRepeatMode || userModifiedRepeatMode) && p.repeatMode != desiredRepeatMode) {
                        isApplyingRestoredRepeatMode = true
                        try {
                            p.repeatMode = desiredRepeatMode
                        } finally {
                            isApplyingRestoredRepeatMode = false
                        }
                    }
                }
                val current = p?.currentMediaItem
                if (current != null &&
                    current.mediaMetadata.artworkData == null &&
                    current.mediaId != lastArtworkAttemptedMediaId
                ) {
                    updateActiveTrackVinylArtwork(current)
                }
                persistCurrentPlaybackSnapshot()
            }
        }
    }

    internal fun handlePlayerError(p: ExoPlayer, error: PlaybackException) {
        val currentIdx = p.currentMediaItemIndex
        val nextIdx = p.nextMediaItemIndex
        val activeMediaId = p.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() } ?: "idx:$currentIdx"
        val posMs = p.currentPosition.coerceAtLeast(0L)
        val durMs = p.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
        val msSinceTransition = if (lastMediaItemTransitionElapsedMs > 0L) {
            (SystemClock.elapsedRealtime() - lastMediaItemTransitionElapsedMs).coerceAtLeast(0L)
        } else {
            Long.MAX_VALUE
        }

        Log.e(
            TAG,
            "Playback error [${error.errorCodeName}/${error.errorCode}] mediaId=$activeMediaId " +
                "idx=$currentIdx nextIdx=$nextIdx posMs=$posMs durMs=$durMs " +
                "transitionReason=$lastMediaItemTransitionReason msSinceTransition=$msSinceTransition " +
                "consecutiveErrors=$consecutivePlaybackErrors playWhenReady=${p.playWhenReady}",
            error,
        )

        cancelActiveCrossfade()
        VisualizerAudioTap.clear()
        if (p.mediaItemCount == 0 || !p.playWhenReady) return

        if (lastErroredTrackMediaId != activeMediaId) {
            lastErroredTrackMediaId = activeMediaId
            currentTrackErrorAttempts = 0
        }
        val attemptForTrack = currentTrackErrorAttempts
        currentTrackErrorAttempts++
        val errorIdx = consecutivePlaybackErrors
        consecutivePlaybackErrors++

        val nearTransitionOrStart = (
            (lastMediaItemTransitionReason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                lastMediaItemTransitionReason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) &&
                msSinceTransition in 0L..2_500L
            ) || (posMs in 0L..1_500L && lastMediaItemTransitionReason != Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)
        val nearTrackEnd = durMs > 2_000L && posMs >= (durMs - 1_500L)

        when {
            // If ExoPlayer already transitioned into the incoming track (or hit a transient sink/decoder
            // error mid-track), recover the current track once instead of skipping ahead to nextIdx.
            attemptForTrack == 0 && !nearTrackEnd && (nearTransitionOrStart || errorIdx == 0) -> {
                val retryPos = if (nearTransitionOrStart || posMs < 1_500L) 0L else posMs
                if (currentIdx in 0 until p.mediaItemCount) {
                    p.seekTo(currentIdx, retryPos)
                }
                p.prepare()
                p.play()
            }
            nextIdx != C.INDEX_UNSET &&
                nextIdx != currentIdx &&
                errorIdx < 2 &&
                lastErrorAdvanceFromMediaId != activeMediaId -> {
                lastErrorAdvanceFromMediaId = activeMediaId
                p.seekTo(nextIdx, 0L)
                p.prepare()
                p.play()
            }
            attemptForTrack == 0 && p.mediaItemCount > 0 -> {
                p.prepare()
                p.play()
            }
            else -> {
                p.pause()
            }
        }
    }

    private inner class SmoothFadeForwardingPlayer(
        wrapped: ExoPlayer,
    ) : ForwardingPlayer(wrapped) {

        override fun play() {
            if (super.getPlaybackState() == Player.STATE_ENDED && super.getMediaItemCount() > 0) {
                val restartIdx = if (super.getRepeatMode() == Player.REPEAT_MODE_OFF &&
                    super.getMediaItemCount() > 1 &&
                    super.getCurrentMediaItemIndex() == super.getMediaItemCount() - 1
                ) {
                    0
                } else {
                    super.getCurrentMediaItemIndex()
                }
                super.seekTo(restartIdx, 0L)
            }
            if (super.getPlaybackState() == Player.STATE_IDLE && super.getMediaItemCount() > 0) {
                super.prepare()
            }
            audioFocusFadeJob?.cancel()
            wasPlayingBeforeFocusLoss = false
            audioFocusVolumeMultiplier = 1.0f
            audioFocusDuckMultiplier = 1.0f
            requestAudioFocusIfNeeded()

            val targetMs = if (playPauseFadeEnabled) playPauseFadeMs.coerceIn(0, 800) else 0
            playPauseFadeJob?.cancel()
            isPausingWithFade = false

            if (targetMs <= 0) {
                playPauseFadeMultiplier = 1.0f
                applyCombinedVolume()
                super.play()
                return
            }

            val startGain = if (super.isPlaying()) playPauseFadeMultiplier.coerceIn(0f, 1f) else 0f
            playPauseFadeMultiplier = startGain
            applyCombinedVolume()
            if (!super.isPlaying()) {
                super.play()
            }

            playPauseFadeJob = mainScope.launch {
                val steps = (targetMs / 16).coerceIn(6, 50)
                val stepDelay = (targetMs.toLong() / steps).coerceAtLeast(10L)
                for (i in 1..steps) {
                    val t = i / steps.toFloat()
                    playPauseFadeMultiplier = startGain + (1.0f - startGain) * t
                    applyCombinedVolume()
                    delay(stepDelay)
                }
                playPauseFadeMultiplier = 1.0f
                applyCombinedVolume()
            }
        }

        override fun seekTo(positionMs: Long) {
            if (isPausingWithFade) {
                playPauseFadeJob?.cancel()
                isPausingWithFade = false
                playPauseFadeMultiplier = 1.0f
                applyCombinedVolume()
            }
            super.seekTo(positionMs)
        }

        override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
            if (isPausingWithFade) {
                playPauseFadeJob?.cancel()
                isPausingWithFade = false
                playPauseFadeMultiplier = 1.0f
                applyCombinedVolume()
            }
            super.seekTo(mediaItemIndex, positionMs)
        }

        override fun pause() {
            audioFocusFadeJob?.cancel()
            wasPlayingBeforeFocusLoss = false
            val targetMs = if (playPauseFadeEnabled) playPauseFadeMs.coerceIn(0, 800) else 0
            if (targetMs <= 0 || !super.isPlaying() || isPausingWithFade) {
                playPauseFadeJob?.cancel()
                isPausingWithFade = false
                super.pause()
                playPauseFadeMultiplier = 1.0f
                audioFocusVolumeMultiplier = 1.0f
                applyCombinedVolume()
                return
            }

            playPauseFadeJob?.cancel()
            isPausingWithFade = true
            val startGain = playPauseFadeMultiplier.coerceIn(0.05f, 1f)

            playPauseFadeJob = mainScope.launch {
                val steps = (targetMs / 16).coerceIn(6, 50)
                val stepDelay = (targetMs.toLong() / steps).coerceAtLeast(10L)
                for (i in 1..steps) {
                    val t = i / steps.toFloat()
                    playPauseFadeMultiplier = startGain * (1.0f - t)
                    applyCombinedVolume()
                    delay(stepDelay)
                }
                playPauseFadeMultiplier = 0.0f
                applyCombinedVolume()
                super.pause()
                isPausingWithFade = false
                playPauseFadeMultiplier = 1.0f
                audioFocusVolumeMultiplier = 1.0f
                applyCombinedVolume()
            }
        }

        override fun stop() {
            playPauseFadeJob?.cancel()
            isPausingWithFade = false
            playPauseFadeMultiplier = 1.0f
            abandonAudioFocus()
            super.stop()
        }
    }

    override fun onCreate() {
        super.onCreate()
        serviceStartedElapsedMs = SystemClock.elapsedRealtime()
        effectsManager = AudioEffectsManager.getInstance(applicationContext)
        effectsManager.setVolumeDuckCallback { multiplier ->
            eqTransitionDuckMultiplier = multiplier.coerceIn(0f, 1f)
            applyCombinedVolume()
        }
        repository = LibraryPreferencesRepository(AppDatabase.getInstance(applicationContext))
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager

        loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 50_000,
                /* bufferForPlaybackMs = */ 1_500,
                /* bufferForPlaybackAfterRebufferMs = */ 3_000,
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink {
                val freeverbProcessor = FreeverbAudioProcessor { effectsManager.currentFreeverbParams() }
                val delegate = DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(freeverbProcessor))
                    .build()
                var sinkRef: AudioSink? = null
                val sink = SyncingVisualizerAudioSink(delegate) {
                    val active = activePrimaryVisualizerSink
                    active != null && active === sinkRef
                }
                sinkRef = sink
                activePrimaryVisualizerSink = sink
                return sink
            }
        }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.CONTENT_TYPE_MUSIC)
            .build()

        val initialEq = effectsManager.state.value
        directBypassEnabled = initialEq.directBypassEnabled
        playbackSpeed = initialEq.playbackSpeed.coerceIn(0.50f, 1.50f)

        val exoPlayer = ExoPlayer.Builder(this, renderersFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, false)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        exoPlayer.pauseAtEndOfMediaItems = false
        exoPlayer.repeatMode = Player.REPEAT_MODE_ALL
        exoPlayer.playbackParameters = PlaybackParameters(playbackSpeed, 1.0f)
        exoPlayer.addListener(playerListener)
        player = exoPlayer
        effectsManager.attachToAudioSession(exoPlayer.audioSessionId)
        applyAudioPipelineParameters()

        val sessionPlayer = SmoothFadeForwardingPlayer(exoPlayer)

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

        mediaSession = MediaSession.Builder(this, sessionPlayer)
            .setSessionActivity(sessionActivityIntent)
            .setBitmapLoader(bitmapLoader)
            .setMediaButtonPreferences(buildNotificationButtons())
            .setCallback(object : MediaSession.Callback {
                override fun onConnect(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                ): MediaSession.ConnectionResult {
                    val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                        .buildUpon()
                        .add(SessionCommand(CMD_SET_SLEEP_TIMER, Bundle.EMPTY))
                        .add(SessionCommand(CMD_TOGGLE_FAVORITE, Bundle.EMPTY))
                        .add(SessionCommand(CMD_STOP_PLAYBACK, Bundle.EMPTY))
                        .build()
                    val playerCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS
                        .buildUpon()
                        .addAll(
                            Player.COMMAND_PLAY_PAUSE,
                            Player.COMMAND_SEEK_TO_PREVIOUS,
                            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                            Player.COMMAND_SEEK_TO_NEXT,
                            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                        )
                        .build()
                    return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                        .setAvailableSessionCommands(sessionCommands)
                        .setAvailablePlayerCommands(playerCommands)
                        .setMediaButtonPreferences(buildNotificationButtons())
                        .build()
                }

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle,
                ): ListenableFuture<SessionResult> {
                    return when (customCommand.customAction) {
                        CMD_SET_SLEEP_TIMER -> {
                            val optionName = args.getString(ARG_SLEEP_TIMER_OPTION).orEmpty()
                            val option = SleepTimerOption.entries.firstOrNull { it.name == optionName }
                                ?: SleepTimerOption.OFF
                            setSleepTimer(option)
                            Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }

                        CMD_TOGGLE_FAVORITE -> {
                            val trackId = player?.currentMediaItem?.mediaId?.toLongOrNull()
                            if (trackId != null) {
                                val nextFav = trackId !in favoriteTrackIdsCache
                                ioStatsScope.launch {
                                    repository.setFavorite(trackId, nextFav)
                                }
                            }
                            Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }

                        CMD_STOP_PLAYBACK -> {
                            stopPlaybackAndDismissNotification()
                            Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }

                        else -> super.onCustomCommand(session, controller, customCommand, args)
                    }
                }
            })
            .build()

        restorePersistedRepeatMode()
        observeAppSettingsAndFavorites()
        registerAccessoryMonitors()
        startPeriodicPlaybackCheckpoint()
    }

    private fun buildNotificationButtons(): List<CommandButton> {
        val currentTrackId = player?.currentMediaItem?.mediaId?.toLongOrNull()
        val isFavorite = currentTrackId != null && currentTrackId in favoriteTrackIdsCache

        val favoriteButton = CommandButton.Builder(
            if (isFavorite) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED
        )
            .setCustomIconResId(
                if (isFavorite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite_outline
            )
            .setSessionCommand(SessionCommand(CMD_TOGGLE_FAVORITE, Bundle.EMPTY))
            .setDisplayName(if (isFavorite) "Remove favorite" else "Add favorite")
            .setSlots(CommandButton.SLOT_BACK_SECONDARY, CommandButton.SLOT_OVERFLOW)
            .build()

        val stopButton = CommandButton.Builder(CommandButton.ICON_UNDEFINED)
            .setCustomIconResId(R.drawable.ic_close_stop)
            .setSessionCommand(SessionCommand(CMD_STOP_PLAYBACK, Bundle.EMPTY))
            .setDisplayName("Stop playback")
            .setSlots(CommandButton.SLOT_FORWARD_SECONDARY, CommandButton.SLOT_OVERFLOW)
            .build()

        return listOf(favoriteButton, stopButton)
    }

    private fun updateNotificationMediaButtons() {
        mediaSession?.setMediaButtonPreferences(buildNotificationButtons())
    }

    private fun stopPlaybackAndDismissNotification() {
        playPauseFadeJob?.cancel()
        isPausingWithFade = false
        crossfadeMonitorJob?.cancel()
        crossfadeMonitorJob = null
        cancelActiveCrossfade()
        clearSleepTimerState()
        accumulateActiveListeningDelta()
        flushListeningDurationOnly()
        persistCurrentPlaybackSnapshot()

        VisualizerAudioTap.clear()
        player?.let { p ->
            p.playWhenReady = false
            p.pause()
            p.stop()
        }
        playPauseFadeMultiplier = 1.0f
        abandonAudioFocus()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun applyAudioPipelineParameters() {
        val exoPlayer = player ?: return
        exoPlayer.pauseAtEndOfMediaItems = false
        exoPlayer.skipSilenceEnabled = false
        // Keep software PCM path active so vendor audio offload HALs cannot stall gapless or repeat-all transitions.
        val offloadPreferences = TrackSelectionParameters.AudioOffloadPreferences.Builder()
            .setAudioOffloadMode(TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED)
            .setIsGaplessSupportRequired(false)
            .build()

        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setAudioOffloadPreferences(offloadPreferences)
            .build()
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
            val trackId = activeStatsTrackId
            if (trackId != null && !activeRecentPlayRecorded && activeTrackAccumulatedPlayMs >= RECENT_PLAY_MIN_THRESHOLD_MS) {
                activeRecentPlayRecorded = true
                val playedAt = System.currentTimeMillis()
                ioStatsScope.launch {
                    repository.recordRecentPlay(trackId, playedAt)
                }
            }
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
            if (userModifiedRepeatMode) {
                hasRestoredRepeatMode = true
                return@launch
            }
            val validMode = when (persistedMode) {
                Player.REPEAT_MODE_OFF,
                Player.REPEAT_MODE_ONE,
                Player.REPEAT_MODE_ALL -> persistedMode
                else -> Player.REPEAT_MODE_ALL
            }
            desiredRepeatMode = validMode
            player?.let { p ->
                p.pauseAtEndOfMediaItems = false
                if (p.repeatMode != validMode) {
                    isApplyingRestoredRepeatMode = true
                    try {
                        p.repeatMode = validMode
                    } finally {
                        isApplyingRestoredRepeatMode = false
                    }
                }
            }
            hasRestoredRepeatMode = true
        }
    }

    private fun observeAppSettingsAndFavorites() {
        mainScope.launch {
            repository.appSettings.collect { settings ->
                val replayGainChanged = settings.replayGainEnabled != replayGainEnabled
                val pipelineChanged = settings.gaplessPlaybackEnabled != gaplessPlaybackEnabled ||
                    settings.crossfadeDurationSec != crossfadeDurationSec

                replayGainEnabled = settings.replayGainEnabled
                bluetoothAutoResumeEnabled = settings.bluetoothAutoResumeEnabled
                gaplessPlaybackEnabled = settings.gaplessPlaybackEnabled
                crossfadeDurationSec = settings.crossfadeDurationSec.coerceIn(0, 12)
                playPauseFadeEnabled = settings.playPauseFadeEnabled
                playPauseFadeMs = settings.playPauseFadeMs.coerceIn(0, 800)

                if (pipelineChanged) {
                    applyAudioPipelineParameters()
                    if (crossfadeDurationSec == 0) {
                        crossfadeMonitorJob?.cancel()
                        crossfadeMonitorJob = null
                        if (isCrossfadeHandoffActive || outgoingPlayer != null) {
                            cancelActiveCrossfade()
                        }
                    } else if (crossfadeMonitorJob?.isActive != true) {
                        startCrossfadeMonitor()
                    }
                }
                if (replayGainChanged) {
                    recomputeReplayGainTargetVolume()
                }
            }
        }

        mainScope.launch {
            repository.favoriteTrackIds.collect { favorites ->
                if (favorites != favoriteTrackIdsCache) {
                    favoriteTrackIdsCache = favorites
                    updateNotificationMediaButtons()
                }
            }
        }

        mainScope.launch {
            effectsManager.state.collect { eqState ->
                val bypassChanged = eqState.directBypassEnabled != directBypassEnabled
                val clampedSpeed = eqState.playbackSpeed.coerceIn(0.50f, 1.50f)
                val speedChanged = kotlin.math.abs(clampedSpeed - playbackSpeed) > 0.001f

                if (bypassChanged) {
                    directBypassEnabled = eqState.directBypassEnabled
                    applyAudioPipelineParameters()
                    recomputeReplayGainTargetVolume()
                }
                if (speedChanged) {
                    playbackSpeed = clampedSpeed
                    player?.playbackParameters = PlaybackParameters(playbackSpeed, 1.0f)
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
            val sessionP = mediaSession?.player ?: return@post
            if (!sessionP.isPlaying && sessionP.mediaItemCount > 0) {
                if (sessionP.playbackState == Player.STATE_ENDED) {
                    sessionP.seekToDefaultPosition()
                }
                if (sessionP.playbackState == Player.STATE_IDLE) {
                    sessionP.prepare()
                }
                sessionP.play()
            }
        }
    }

    private fun ensureAudioFocusRequest(): AudioFocusRequest {
        return audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAcceptsDelayedFocusGain(true)
            .setWillPauseWhenDucked(false)
            .setOnAudioFocusChangeListener(audioFocusChangeListener, mainHandler)
            .build()
            .also { audioFocusRequest = it }
    }

    private fun requestAudioFocusIfNeeded(): Boolean {
        if (hasAudioFocus) return true
        val res = runCatching {
            audioManager.requestAudioFocus(ensureAudioFocusRequest())
        }.getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        hasAudioFocus = (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        return hasAudioFocus
    }

    private fun abandonAudioFocus() {
        audioFocusFadeJob?.cancel()
        audioFocusFadeJob = null
        audioFocusRequest?.let { req ->
            runCatching { audioManager.abandonAudioFocusRequest(req) }
        }
        hasAudioFocus = false
        wasPlayingBeforeFocusLoss = false
        audioFocusVolumeMultiplier = 1.0f
        audioFocusDuckMultiplier = 1.0f
        applyCombinedVolume()
    }

    internal fun handleAudioFocusChange(focusChange: Int) {
        val p = player ?: return
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasAudioFocus = false
                audioFocusFadeJob?.cancel()
                playPauseFadeJob?.cancel()
                isPausingWithFade = false
                if (isCrossfadeHandoffActive || outgoingPlayer != null) {
                    cancelActiveCrossfade()
                }
                val wasActive = p.isPlaying || p.playWhenReady
                if (!wasActive) {
                    wasPlayingBeforeFocusLoss = false
                    audioFocusVolumeMultiplier = 1.0f
                    audioFocusDuckMultiplier = 1.0f
                    applyCombinedVolume()
                    return
                }
                wasPlayingBeforeFocusLoss = true
                val startMultiplier = audioFocusVolumeMultiplier.coerceIn(0.05f, 1.0f)
                audioFocusFadeJob = mainScope.launch {
                    val steps = 20
                    val stepDelayMs = AUDIO_FOCUS_FADE_OUT_MS / steps
                    for (step in 1..steps) {
                        val t = step / steps.toFloat()
                        audioFocusVolumeMultiplier = startMultiplier * (1.0f - t)
                        applyCombinedVolume()
                        delay(stepDelayMs)
                    }
                    audioFocusVolumeMultiplier = 0f
                    applyCombinedVolume()
                    p.pause()
                }
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                audioFocusFadeJob?.cancel()
                val startDuck = audioFocusDuckMultiplier.coerceIn(0.10f, 1.0f)
                audioFocusFadeJob = mainScope.launch {
                    val steps = 10
                    val stepDelayMs = 18L
                    for (step in 1..steps) {
                        val t = step / steps.toFloat()
                        audioFocusDuckMultiplier = startDuck + (AUDIO_FOCUS_DUCK_FACTOR - startDuck) * t
                        applyCombinedVolume()
                        delay(stepDelayMs)
                    }
                    audioFocusDuckMultiplier = AUDIO_FOCUS_DUCK_FACTOR
                    applyCombinedVolume()
                }
            }

            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                audioFocusFadeJob?.cancel()
                if (wasPlayingBeforeFocusLoss) {
                    wasPlayingBeforeFocusLoss = false
                    playPauseFadeJob?.cancel()
                    isPausingWithFade = false
                    playPauseFadeMultiplier = 1.0f
                    audioFocusDuckMultiplier = 1.0f
                    audioFocusVolumeMultiplier = 0f
                    applyCombinedVolume()
                    if (p.playbackState == Player.STATE_ENDED && p.mediaItemCount > 0) {
                        p.seekToDefaultPosition()
                    }
                    if (p.playbackState == Player.STATE_IDLE && p.mediaItemCount > 0) {
                        p.prepare()
                    }
                    p.play()
                    audioFocusFadeJob = mainScope.launch {
                        val steps = 25
                        val stepDelayMs = AUDIO_FOCUS_FADE_IN_MS / steps
                        for (step in 1..steps) {
                            val t = step / steps.toFloat()
                            audioFocusVolumeMultiplier = t
                            applyCombinedVolume()
                            delay(stepDelayMs)
                        }
                        audioFocusVolumeMultiplier = 1.0f
                        applyCombinedVolume()
                    }
                } else {
                    val startVol = audioFocusVolumeMultiplier.coerceIn(0f, 1.0f)
                    val startDuck = audioFocusDuckMultiplier.coerceIn(0.10f, 1.0f)
                    if (startVol >= 0.99f && startDuck >= 0.99f) {
                        audioFocusVolumeMultiplier = 1.0f
                        audioFocusDuckMultiplier = 1.0f
                        applyCombinedVolume()
                    } else {
                        audioFocusFadeJob = mainScope.launch {
                            val steps = 12
                            for (step in 1..steps) {
                                val t = step / steps.toFloat()
                                audioFocusVolumeMultiplier = startVol + (1.0f - startVol) * t
                                audioFocusDuckMultiplier = startDuck + (1.0f - startDuck) * t
                                applyCombinedVolume()
                                delay(16L)
                            }
                            audioFocusVolumeMultiplier = 1.0f
                            audioFocusDuckMultiplier = 1.0f
                            applyCombinedVolume()
                        }
                    }
                }
            }
        }
    }

    private fun startCrossfadeMonitor() {
        crossfadeMonitorJob?.cancel()
        if (crossfadeDurationSec <= 0) {
            crossfadeMonitorJob = null
            return
        }
        crossfadeMonitorJob = mainScope.launch {
            while (isActive) {
                val crossfadeSec = crossfadeDurationSec.coerceIn(0, 12)
                if (crossfadeSec <= 0) {
                    break
                }
                val crossfadeMs = crossfadeSec * 1000L
                val p = player
                val isPlaying = p?.isPlaying == true
                if (p != null &&
                    isPlaying &&
                    p.playbackState == Player.STATE_READY &&
                    !isCrossfadeHandoffActive &&
                    isCrossfadingTrackId.get() == null &&
                    !isPausingWithFade &&
                    p.repeatMode != Player.REPEAT_MODE_ONE
                ) {
                    val msSinceTransition = if (lastMediaItemTransitionElapsedMs > 0L) {
                        (SystemClock.elapsedRealtime() - lastMediaItemTransitionElapsedMs).coerceAtLeast(0L)
                    } else {
                        Long.MAX_VALUE
                    }
                    val nextIndex = p.nextMediaItemIndex
                    val currentIndex = p.currentMediaItemIndex
                    val outgoingTrackKey = p.currentMediaItem?.mediaId
                        ?.takeIf { it.isNotBlank() }
                        ?: "idx:$currentIndex"
                    val duration = p.duration
                    val position = p.currentPosition.coerceAtLeast(0L)
                    if (msSinceTransition >= 600L &&
                        position > 0L &&
                        nextIndex != C.INDEX_UNSET &&
                        nextIndex in 0 until p.mediaItemCount &&
                        nextIndex != currentIndex &&
                        duration != C.TIME_UNSET &&
                        duration > crossfadeMs + 1_500L
                    ) {
                        val remainingMs = (duration - position).coerceAtLeast(0L)
                        if (remainingMs in 600L..crossfadeMs &&
                            isCrossfadingTrackId.compareAndSet(null, outgoingTrackKey)
                        ) {
                            beginDualPlayerCrossfade(
                                oldPrimary = p,
                                outgoingTrackKey = outgoingTrackKey,
                                expectedOutgoingIndex = currentIndex,
                                nextIndex = nextIndex,
                                remainingMs = remainingMs,
                            )
                            delay(250L)
                            continue
                        }
                        if (remainingMs <= crossfadeMs + 1_500L) {
                            delay(60L)
                            continue
                        }
                    }
                    delay(260L)
                } else {
                    delay(360L)
                }
            }
        }
    }

    internal fun beginDualPlayerCrossfade(
        oldPrimary: ExoPlayer,
        outgoingTrackKey: String,
        expectedOutgoingIndex: Int,
        nextIndex: Int,
        remainingMs: Long,
    ) {
        if (player !== oldPrimary || isCrossfadeHandoffActive) {
            isCrossfadingTrackId.compareAndSet(outgoingTrackKey, null)
            return
        }
        val outgoingIndex = oldPrimary.currentMediaItemIndex
        val activeOutgoingKey = oldPrimary.currentMediaItem?.mediaId
            ?.takeIf { it.isNotBlank() }
            ?: "idx:$outgoingIndex"
        val queueCount = oldPrimary.mediaItemCount
        val freshDuration = oldPrimary.duration
        val freshPosition = oldPrimary.currentPosition.coerceAtLeast(0L)
        val freshRemainingMs = if (freshDuration != C.TIME_UNSET && freshDuration > 0L) {
            (freshDuration - freshPosition).coerceAtLeast(0L)
        } else {
            0L
        }
        // Abort cleanly if oldPrimary already pre-transitioned index/track or crossed below safe EOF handoff window
        if (!oldPrimary.playWhenReady ||
            oldPrimary.playbackState != Player.STATE_READY ||
            outgoingIndex != expectedOutgoingIndex ||
            activeOutgoingKey != outgoingTrackKey ||
            nextIndex !in 0 until queueCount ||
            nextIndex == outgoingIndex ||
            oldPrimary.nextMediaItemIndex != nextIndex ||
            freshRemainingMs < 550L
        ) {
            isCrossfadingTrackId.compareAndSet(outgoingTrackKey, null)
            return
        }

        val queueItems = (0 until queueCount).map { oldPrimary.getMediaItemAt(it) }
        val currentShuffle = oldPrimary.shuffleModeEnabled
        val currentRepeat = oldPrimary.repeatMode
        val preservedShuffleIndices = if (currentShuffle && queueCount > 1) {
            extractShuffleOrderIndices(oldPrimary.currentTimeline, queueCount)
        } else {
            null
        }

        // Finalize stats on outgoing track cleanly before detaching its listener
        accumulateActiveListeningDelta()
        val prevTrackId = activeStatsTrackId
        val prevDurationMs = activeStatsTrackDurationMs
        val prevAccumulatedPlayMs = activeTrackAccumulatedPlayMs
        val prevPlayRecorded = activePlayCountRecorded
        val meetsCompletion = prevDurationMs > 0L &&
            (prevAccumulatedPlayMs + remainingMs.coerceAtMost(crossfadeDurationSec * 1000L)) >=
            (prevDurationMs * COMPLETION_THRESHOLD_RATIO).toLong()
        if (prevTrackId != null && !prevPlayRecorded && meetsCompletion) {
            activePlayCountRecorded = true
            val delta = activeUnflushedListeningMs.coerceAtLeast(0L)
            activeUnflushedListeningMs = 0L
            val playedAt = System.currentTimeMillis()
            ioStatsScope.launch {
                repository.recordQualifiedPlay(prevTrackId, playedAt, delta)
            }
        } else {
            flushListeningDurationOnly()
        }

        // Release any stale previous outgoing player just in case
        outgoingPlayer?.let { stale ->
            stale.volume = 0f
            stale.pause()
            stale.stop()
            stale.clearMediaItems()
            stale.release()
        }
        outgoingPlayer = null

        // Lock oldPrimary as single-item outgoing-only so it can NEVER replay or auto-advance
        oldPrimary.removeListener(playerListener)
        oldPrimary.repeatMode = Player.REPEAT_MODE_OFF
        if (outgoingIndex in 0 until oldPrimary.mediaItemCount) {
            if (oldPrimary.mediaItemCount - 1 > outgoingIndex) {
                oldPrimary.removeMediaItems(outgoingIndex + 1, oldPrimary.mediaItemCount)
            }
            if (outgoingIndex > 0) {
                oldPrimary.removeMediaItems(0, outgoingIndex)
            }
        }
        val nonFocusingAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.CONTENT_TYPE_MUSIC)
            .build()
        oldPrimary.setAudioAttributes(nonFocusingAttributes, false)

        outgoingStartLinearGain = (currentNormalizedVolume * sleepFadeMultiplier * eqTransitionDuckMultiplier)
            .coerceIn(0f, 1f)
        isCrossfadeHandoffActive = true
        crossfadeTriggeredTransition = true
        crossfadeIncomingGain = 0f

        val musicAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.CONTENT_TYPE_MUSIC)
            .build()
        val incomingPlayer = ExoPlayer.Builder(this, renderersFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(musicAttributes, false)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        incomingPlayer.pauseAtEndOfMediaItems = false
        incomingPlayer.volume = 0f
        incomingPlayer.repeatMode = currentRepeat
        incomingPlayer.playbackParameters = PlaybackParameters(playbackSpeed.coerceIn(0.50f, 1.50f), 1.0f)
        incomingPlayer.addListener(playerListener)

        outgoingPlayer = oldPrimary
        player = incomingPlayer
        applyAudioPipelineParameters()

        incomingPlayer.setMediaItems(queueItems, nextIndex, 0L)
        if (preservedShuffleIndices != null) {
            incomingPlayer.setShuffleOrder(
                ShuffleOrder.DefaultShuffleOrder(preservedShuffleIndices, System.nanoTime())
            )
        }
        incomingPlayer.shuffleModeEnabled = currentShuffle
        incomingPlayer.prepare()
        incomingPlayer.play()

        mediaSession?.player = SmoothFadeForwardingPlayer(incomingPlayer)
        effectsManager.attachToAudioSession(incomingPlayer.audioSessionId)
        applyCombinedVolume()

        crossfadeRampJob?.cancel()
        crossfadeRampJob = mainScope.launch {
            try {
                var waitElapsed = 0L
                while (isActive &&
                    incomingPlayer.playbackState != Player.STATE_READY &&
                    waitElapsed < 180L
                ) {
                    delay(15L)
                    waitElapsed += 15L
                }

                val fadeDurationMs = (remainingMs - 60L).coerceIn(350L, crossfadeDurationSec * 1000L)
                val steps = (fadeDurationMs / 20L).toInt().coerceIn(14, 600)
                val stepDelay = (fadeDurationMs / steps).coerceAtLeast(16L)

                for (i in 1..steps) {
                    if (!isActive) break
                    val t = (i / steps.toFloat()).coerceIn(0f, 1f)
                    val angle = t * (PI / 2.0)
                    val incomingCurve = sin(angle).toFloat()
                    val outgoingCurve = cos(angle).toFloat()

                    crossfadeIncomingGain = incomingCurve
                    applyCombinedVolume()

                    oldPrimary.volume = (outgoingStartLinearGain * outgoingCurve * sleepFadeMultiplier * playPauseFadeMultiplier)
                        .coerceIn(0f, 1f)
                    delay(stepDelay)
                }

                crossfadeIncomingGain = 1.0f
                applyCombinedVolume()
                oldPrimary.volume = 0f
                oldPrimary.pause()
                oldPrimary.stop()
                oldPrimary.clearMediaItems()
                oldPrimary.release()
                if (outgoingPlayer === oldPrimary) {
                    outgoingPlayer = null
                }
            } finally {
                isCrossfadeHandoffActive = false
                isCrossfadingTrackId.compareAndSet(outgoingTrackKey, null)
            }
        }
    }

    private fun cancelActiveCrossfade() {
        crossfadeRampJob?.cancel()
        crossfadeRampJob = null
        crossfadeTriggeredTransition = false
        isCrossfadeHandoffActive = false
        isCrossfadingTrackId.set(null)
        crossfadeIncomingGain = 1.0f
        applyCombinedVolume()
        outgoingPlayer?.let { out ->
            out.volume = 0f
            out.pause()
            out.stop()
            out.clearMediaItems()
            out.release()
        }
        outgoingPlayer = null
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

    private fun extractShuffleOrderIndices(timeline: Timeline, count: Int): IntArray? {
        if (timeline.isEmpty || timeline.windowCount != count || count <= 0) return null
        val indices = ArrayList<Int>(count)
        val seen = BooleanArray(count)
        var idx = timeline.getFirstWindowIndex(/* shuffleModeEnabled = */ true)
        while (idx != C.INDEX_UNSET && idx in 0 until count && !seen[idx]) {
            seen[idx] = true
            indices.add(idx)
            idx = timeline.getNextWindowIndex(idx, Player.REPEAT_MODE_OFF, /* shuffleModeEnabled = */ true)
        }
        return if (indices.size == count) indices.toIntArray() else null
    }

    internal fun updateActiveTrackVinylArtwork(mediaItem: MediaItem?) {
        artworkJob?.cancel()
        if (mediaItem == null || mediaItem.mediaMetadata.artworkData != null) return
        val targetMediaId = mediaItem.mediaId
        val artworkUri = mediaItem.mediaMetadata.artworkUri
        val audioUri = mediaItem.localConfiguration?.uri

        // DownscalingBitmapLoader already loads and renders vinyl notification artwork when artworkUri is present,
        // so mutating ExoPlayer's active playlist via replaceMediaItem is unnecessary and could race gapless handoffs.
        if (artworkUri != null && artworkUri != Uri.EMPTY) {
            return
        }
        if (audioUri == null || targetMediaId == lastArtworkAttemptedMediaId) return
        lastArtworkAttemptedMediaId = targetMediaId

        artworkJob = mainScope.launch {
            val vinylBytes = withContext(Dispatchers.IO) {
                val rawCover = loadCoverBitmap(applicationContext, null, audioUri, MAX_ARTWORK_DIM_PX)
                    ?: return@withContext null
                val vinylBitmap = createVinylNotificationBitmap(rawCover)
                if (rawCover !== vinylBitmap && !rawCover.isRecycled) {
                    rawCover.recycle()
                }
                ByteArrayOutputStream().use { out ->
                    vinylBitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                    if (!vinylBitmap.isRecycled) {
                        vinylBitmap.recycle()
                    }
                    out.toByteArray()
                }
            } ?: return@launch

            val currentPlayer = player ?: return@launch
            if (isCrossfadeHandoffActive || isCrossfadingTrackId.get() != null) return@launch
            if (currentPlayer.playbackState == Player.STATE_ENDED ||
                currentPlayer.playbackState == Player.STATE_IDLE
            ) {
                return@launch
            }
            val currentIdx = currentPlayer.currentMediaItemIndex
            if (currentIdx !in 0 until currentPlayer.mediaItemCount) return@launch
            val itemAtIdx = currentPlayer.getMediaItemAt(currentIdx)
            val activeItem = currentPlayer.currentMediaItem ?: return@launch
            val dur = currentPlayer.duration
            val pos = currentPlayer.currentPosition.coerceAtLeast(0L)
            if (dur != C.TIME_UNSET && dur > 0L && (dur - pos) <= 2_000L) {
                return@launch
            }
            if (activeItem.mediaId == targetMediaId &&
                itemAtIdx.mediaId == targetMediaId &&
                activeItem.mediaMetadata.artworkData == null
            ) {
                val updatedMeta = activeItem.mediaMetadata.buildUpon()
                    .setArtworkData(vinylBytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                    .build()
                currentPlayer.replaceMediaItem(
                    currentIdx,
                    activeItem.buildUpon().setMediaMetadata(updatedMeta).build(),
                )
            }
        }
    }

    private fun recomputeReplayGainTargetVolume() {
        val db = activeReplayGainDb
        val effectiveReplayGain = replayGainEnabled && !directBypassEnabled
        val linear = if (effectiveReplayGain && db != null) {
            10f.pow(db / 20f).coerceIn(MIN_REPLAY_GAIN_LINEAR, 1.0f)
        } else {
            1.0f
        }
        replayGainTargetLinear = linear
        _runtimeInfo.update { it.copy(activeReplayGainDb = if (effectiveReplayGain) db else null) }

        volumeEaseJob?.cancel()
        if (kotlin.math.abs(currentNormalizedVolume - linear) < 0.002f) {
            currentNormalizedVolume = linear
            applyCombinedVolume()
            return
        }
        volumeEaseJob = mainScope.launch {
            val start = currentNormalizedVolume
            val steps = 12
            for (step in 1..steps) {
                val t = step / steps.toFloat()
                currentNormalizedVolume = start + (linear - start) * t
                applyCombinedVolume()
                delay(15L)
            }
            currentNormalizedVolume = linear
            applyCombinedVolume()
        }
    }

    private fun applyCombinedVolume() {
        val target = (
            currentNormalizedVolume *
                sleepFadeMultiplier *
                playPauseFadeMultiplier *
                crossfadeIncomingGain *
                eqTransitionDuckMultiplier *
                audioFocusVolumeMultiplier *
                audioFocusDuckMultiplier
            ).coerceIn(0f, 1.0f)
        player?.volume = target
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
                            cancelActiveCrossfade()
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
        playPauseFadeJob?.cancel()
        audioFocusFadeJob?.cancel()
        crossfadeMonitorJob?.cancel()
        crossfadeRampJob?.cancel()
        isCrossfadingTrackId.set(null)
        replayGainJob?.cancel()
        artworkJob?.cancel()
        periodicSnapshotJob?.cancel()
        abandonAudioFocus()
        activePrimaryVisualizerSink = null
        VisualizerAudioTap.clear()
        effectsManager.setVolumeDuckCallback(null)
        outgoingPlayer?.release()
        outgoingPlayer = null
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
                val cover = loadCoverBitmap(context, uri, uri, maxDimensionPx)
                val vinyl = createVinylNotificationBitmap(cover)
                if (cover != null && cover !== vinyl && !cover.isRecycled) {
                    cover.recycle()
                }
                vinyl
            }
        }
    }

    companion object {
        private const val TAG = "SonoraPlaybackService"
        const val MAX_ARTWORK_DIM_PX = 512
        const val CMD_SET_SLEEP_TIMER = "com.example.playback.SET_SLEEP_TIMER"
        const val CMD_TOGGLE_FAVORITE = "com.example.playback.TOGGLE_FAVORITE"
        const val CMD_STOP_PLAYBACK = "com.example.playback.STOP_PLAYBACK"
        const val ARG_SLEEP_TIMER_OPTION = "sleep_timer_option"

        private const val FADE_OUT_WINDOW_MS = 10_000L
        private const val MIN_REPLAY_GAIN_LINEAR = 0.15f
        private const val DEVICE_CALLBACK_GRACE_MS = 2_500L
        private const val COMPLETION_THRESHOLD_RATIO = 0.90
        private const val RECENT_PLAY_MIN_THRESHOLD_MS = 5_000L
        private const val AUDIO_FOCUS_FADE_OUT_MS = 350L
        private const val AUDIO_FOCUS_FADE_IN_MS = 450L
        private const val AUDIO_FOCUS_DUCK_FACTOR = 0.25f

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

        fun loadCoverBitmap(
            context: Context,
            artworkUri: Uri?,
            fallbackAudioUri: Uri?,
            maxDimPx: Int = MAX_ARTWORK_DIM_PX,
        ): Bitmap? {
            if (artworkUri != null) {
                val fromStream = runCatching {
                    context.contentResolver.openInputStream(artworkUri)?.use { stream ->
                        val rawBytes = stream.readBytes()
                        decodeSampledBitmapFromBytes(rawBytes, maxDimPx)
                    }
                }.getOrNull()
                if (fromStream != null) return fromStream
            }

            val mediaUri = fallbackAudioUri ?: artworkUri ?: return null
            val retriever = MediaMetadataRetriever()
            return try {
                retriever.setDataSource(context, mediaUri)
                retriever.embeddedPicture?.let { bytes ->
                    decodeSampledBitmapFromBytes(bytes, maxDimPx)
                }
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }

        fun createVinylNotificationBitmap(coverBitmap: Bitmap?): Bitmap {
            val size = MAX_ARTWORK_DIM_PX
            val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(output)

            // Rich OLED ambient backing for lock-screen / OriginOS media cards
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    size * 0.45f,
                    size * 0.50f,
                    size * 0.72f,
                    Color.rgb(28, 28, 32),
                    Color.rgb(9, 9, 11),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), bgPaint)

            // Vinyl Disc positioned on the right so ~half peeks out from behind the sleeve
            val discCx = 330f
            val discCy = 256f
            val discRadius = 160f

            val vinylShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    discCx,
                    discCy,
                    discRadius + 16f,
                    intArrayOf(Color.argb(180, 0, 0, 0), Color.TRANSPARENT),
                    floatArrayOf(0.84f, 1.0f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawCircle(discCx, discCy, discRadius + 16f, vinylShadowPaint)

            val vinylBasePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(16, 16, 19)
            }
            canvas.drawCircle(discCx, discCy, discRadius, vinylBasePaint)

            val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                val matrix = Matrix().apply { postRotate(-35f, discCx, discCy) }
                shader = SweepGradient(
                    discCx,
                    discCy,
                    intArrayOf(
                        Color.argb(0, 255, 255, 255),
                        Color.argb(34, 255, 255, 255),
                        Color.argb(0, 255, 255, 255),
                        Color.argb(30, 255, 255, 255),
                        Color.argb(0, 255, 255, 255),
                    ),
                    floatArrayOf(0f, 0.16f, 0.46f, 0.66f, 1.0f),
                ).apply { setLocalMatrix(matrix) }
            }
            canvas.drawCircle(discCx, discCy, discRadius - 2f, sheenPaint)

            val groovePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.25f
            }
            var r = 68f
            var grooveIdx = 0
            while (r < discRadius - 4f) {
                groovePaint.color = if (grooveIdx % 2 == 0) {
                    Color.argb(36, 255, 255, 255)
                } else {
                    Color.argb(72, 0, 0, 0)
                }
                canvas.drawCircle(discCx, discCy, r, groovePaint)
                r += 5.5f
                grooveIdx++
            }

            val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f
                color = Color.argb(64, 255, 255, 255)
            }
            canvas.drawCircle(discCx, discCy, discRadius - 1f, rimPaint)

            // Center Circular Cover Art Label on the Vinyl Disc
            val labelRadius = 60f
            val labelRect = RectF(
                discCx - labelRadius,
                discCy - labelRadius,
                discCx + labelRadius,
                discCy + labelRadius,
            )
            if (coverBitmap != null && !coverBitmap.isRecycled) {
                canvas.save()
                val labelPath = Path().apply {
                    addCircle(discCx, discCy, labelRadius, Path.Direction.CW)
                }
                canvas.clipPath(labelPath)
                canvas.drawBitmap(
                    coverBitmap,
                    null,
                    labelRect,
                    Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
                )
                canvas.restore()
            } else {
                val fallbackLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(215, 0, 21)
                }
                canvas.drawCircle(discCx, discCy, labelRadius, fallbackLabelPaint)
            }

            // Center spindle hole
            canvas.drawCircle(
                discCx,
                discCy,
                10f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(18, 18, 22) },
            )
            canvas.drawCircle(
                discCx,
                discCy,
                10.5f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 1.5f
                    color = Color.argb(110, 255, 255, 255)
                },
            )

            // Album Cover Sleeve shifted slightly left over the Vinyl Disc
            val coverSize = 336f
            val coverLeft = 20f
            val coverTop = (size - coverSize) / 2f
            val coverRect = RectF(coverLeft, coverTop, coverLeft + coverSize, coverTop + coverSize)
            val cornerRadius = 24f

            val sleeveShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(165, 0, 0, 0)
            }
            canvas.drawRoundRect(
                RectF(coverRect.left + 8f, coverRect.top + 6f, coverRect.right + 14f, coverRect.bottom + 8f),
                cornerRadius,
                cornerRadius,
                sleeveShadowPaint,
            )

            canvas.save()
            val sleeveClip = Path().apply {
                addRoundRect(coverRect, cornerRadius, cornerRadius, Path.Direction.CW)
            }
            canvas.clipPath(sleeveClip)
            if (coverBitmap != null && !coverBitmap.isRecycled) {
                canvas.drawBitmap(
                    coverBitmap,
                    null,
                    coverRect,
                    Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
                )
            } else {
                val fallbackSleevePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(28, 28, 30)
                }
                canvas.drawRect(coverRect, fallbackSleevePaint)
            }
            canvas.restore()

            val sleeveBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.5f
                color = Color.argb(56, 255, 255, 255)
            }
            canvas.drawRoundRect(coverRect, cornerRadius, cornerRadius, sleeveBorderPaint)

            return output
        }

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
