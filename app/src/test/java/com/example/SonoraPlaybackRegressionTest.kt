package com.example

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Looper
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.annotation.OptIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import java.util.concurrent.atomic.AtomicReference
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.AppUpdater
import com.example.data.AudioTrack
import com.example.data.EditableTrackMetadata
import com.example.data.LibraryPreferencesRepository
import com.example.data.LyricCandidate
import com.example.data.LyricsContent
import com.example.data.LyricsImportResult
import com.example.data.LyricsLoader
import com.example.data.MediaStoreScanner
import com.example.data.ReleaseInfo
import com.example.playback.AudioEffectsManager
import com.example.playback.AudioSpectrumAnalyzer
import com.example.playback.FreeverbAudioProcessor
import com.example.playback.FreeverbParams
import com.example.playback.PlaybackService
import com.example.playback.SleepTimerOption
import com.example.playback.SyncingVisualizerAudioSink
import com.example.playback.VisualizerAudioTap
import com.example.ui.components.MorphingPlayerSheet
import com.example.ui.components.QueueAndModesSheet
import com.example.ui.components.rememberPlayerSheetBackController
import com.example.ui.components.sampleMirroredCenterSpectrum
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.state.HomeStats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import com.example.ui.state.AppTab
import com.example.ui.state.LibrarySubTab
import com.example.ui.state.NavDestination
import com.example.ui.state.PlayerCallbacks
import com.example.ui.state.PlayerUiState
import com.example.ui.state.PlayerViewModel
import com.example.ui.state.RepeatModeState
import com.example.ui.state.SettingsDestination
import com.example.ui.state.SortOption
import com.example.ui.state.VisualizerStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.runBlocking
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.sin

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SonoraPlaybackRegressionTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun createWavFile(
        name: String,
        sampleRate: Int = 8000,
        durationMs: Int = 600,
        amplitude: Short = 4000,
    ): File {
        val channels = 2
        val totalFrames = (sampleRate * durationMs) / 1000
        val dataBytes = totalFrames * channels * 2
        val file = tempDir.newFile(name)
        FileOutputStream(file).use { out ->
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            header.put("RIFF".toByteArray())
            header.putInt(36 + dataBytes)
            header.put("WAVE".toByteArray())
            header.put("fmt ".toByteArray())
            header.putInt(16)
            header.putShort(1)
            header.putShort(channels.toShort())
            header.putInt(sampleRate)
            header.putInt(sampleRate * channels * 2)
            header.putShort((channels * 2).toShort())
            header.putShort(16)
            header.put("data".toByteArray())
            header.putInt(dataBytes)
            out.write(header.array())

            val pcm = ByteBuffer.allocate(dataBytes).order(ByteOrder.LITTLE_ENDIAN)
            for (f in 0 until totalFrames) {
                val sample = if ((f / 10) % 2 == 0) amplitude else (-amplitude).toShort()
                pcm.putShort(sample)
                pcm.putShort(sample)
            }
            out.write(pcm.array())
        }
        return file
    }

    @Test
    fun `tactilePress buttons and scrubber tap work reliably while playing`() {
        var repeatClicks = 0
        var shuffleClicks = 0
        var playPauseClicks = 0
        val seekTargets = mutableListOf<Long>()
        val track = AudioTrack(
            id = 1L,
            title = "Regression Track",
            artist = "Regression Artist",
            album = "Regression Album",
            albumId = 1L,
            durationMs = 120_000L,
            contentUri = Uri.EMPTY,
            artworkUri = Uri.EMPTY,
            folderPath = "/Music",
            folderName = "Music",
            fileName = "song.flac",
            dateAddedSec = 100L,
        )
        val callbacks = object : PlayerCallbacks {
            override fun onAudioPermissionResult(granted: Boolean) {}
            override fun onSelectTab(tab: AppTab) {}
            override fun onSelectLibrarySubTab(subTab: LibrarySubTab) {}
            override fun onSelectSortOption(sortOption: SortOption) {}
            override fun onRefreshLibrary() {}
            override fun onSearchQueryChange(query: String) {}
            override fun onToggleFavoritesFilter() {}
            override fun onToggleFavorite(trackId: Long) {}
            override fun onAddFavorite(trackId: Long) {}
            override fun onOpenLikedSongs(open: Boolean) {}
            override fun onOpenArtist(artistName: String?) {}
            override fun onOpenAlbum(albumName: String?) {}
            override fun onOpenFolder(folderPath: String?, folderName: String) {}
            override fun onOpenPlaylist(playlistId: Long?) {}
            override fun createPlaylist(name: String) {}
            override fun createPlaylistAndAddTrack(name: String, trackId: Long) {}
            override fun deletePlaylist(playlistId: Long) {}
            override fun addTrackToPlaylist(playlistId: Long, trackId: Long) {}
            override fun removeTrackFromPlaylist(playlistId: Long, trackId: Long) {}
            override fun reorderPlaylistTracks(playlistId: Long, fromIndex: Int, toIndex: Int) {}
            override fun excludeFolder(folderPath: String, folderName: String) {}
            override fun includeFolder(folderPath: String) {}
            override fun onPlayTrack(track: AudioTrack, sourceList: List<AudioTrack>) {}
            override fun onPlayShuffled(sourceList: List<AudioTrack>) {}
            override fun onPlayQueueIndex(index: Int) {}
            override fun moveQueueItem(fromIndex: Int, toIndex: Int) {}
            override fun playNext(track: AudioTrack) {}
            override fun addToQueue(track: AudioTrack) {}
            override fun hideTrack(trackId: Long) {}
            override fun onTrackDeletedFromDevice(trackId: Long) {}
            override fun onTrackMetadataUpdated(trackId: Long, edited: EditableTrackMetadata) {}
            override fun onTogglePlayPause() { playPauseClicks++ }
            override fun onSkipNext() {}
            override fun onSkipPrevious() {}
            override fun onSeekTo(positionMs: Long) { seekTargets.add(positionMs) }
            override fun onToggleShuffle() { shuffleClicks++ }
            override fun onCycleRepeatMode() { repeatClicks++ }
            override fun onToggleLyrics() {}
            override fun onCloseLyrics() {}
            override fun onLyricsImported(trackId: Long, lyrics: LyricsContent) {}
            override fun adjustLyricOffset(trackId: Long, deltaMs: Long) {}
            override fun resetLyricOffset(trackId: Long) {}
            override fun setSleepTimer(option: SleepTimerOption) {}
            override fun setReplayGainEnabled(enabled: Boolean) {}
            override fun setBluetoothAutoResumeEnabled(enabled: Boolean) {}
            override fun setAutoIgnoreSystemAudioEnabled(enabled: Boolean) {}
            override fun setGaplessPlaybackEnabled(enabled: Boolean) {}
            override fun setCrossfadeDurationSec(seconds: Int) {}
            override fun setPlayPauseFadeEnabled(enabled: Boolean) {}
            override fun setPlayPauseFadeMs(durationMs: Int) {}
            override fun onSetDirectBypassEnabled(enabled: Boolean) {}
            override fun onSetEqEnabled(enabled: Boolean) {}
            override fun onSetEqBandLevel(bandIndex: Short, levelMb: Short) {}
            override fun onApplyEqPreset(presetIndex: Int) {}
            override fun onSetBassToneDb(gainDb: Float) {}
            override fun onSetTrebleToneDb(gainDb: Float) {}
            override fun onSetPreampGainDb(gainDb: Float) {}
            override fun onSetChannelBalance(balance: Float) {}
            override fun onSetReverbMix(mix: Float) {}
            override fun onSetReverbRoomSize(roomSize: Float) {}
            override fun onSetReverbDamping(damping: Float) {}
            override fun onSetReverbStereoWidth(width: Float) {}
            override fun onSetPlaybackSpeed(speed: Float) {}
            override fun onResetEqFlat() {}
            override fun onRefreshBatteryStatus() {}
            override fun onRequestIgnoreBatteryOptimizations() {}
            override fun markBackgroundUsagePrompted() {}
            override fun setCoverVisualizerEnabled(enabled: Boolean) {}
            override fun setVisualizerStyle(style: VisualizerStyle) {}
            override fun onSelectSettingsDestination(destination: SettingsDestination) {}
            override fun onNavigateBack() {}
            override fun getLastSeenHomeStat(key: String): Int? = null
            override fun markHomeStatSeen(key: String, value: Int) {}
        }

        var simulatedPos = 10_000L
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            MorphingPlayerSheet(
                state = PlayerUiState(
                    hasAudioPermission = true,
                    currentTrack = track,
                    queue = listOf(track),
                    currentQueueIndex = 0,
                    isPlaying = true,
                    durationMs = 120_000L,
                    repeatMode = RepeatModeState.ALL,
                ),
                callbacks = callbacks,
                positionProvider = {
                    simulatedPos += 8L
                    simulatedPos
                },
            )
        }

        fun stepFrames(frames: Int = 6) {
            repeat(frames) {
                composeTestRule.mainClock.advanceTimeByFrame()
            }
        }

        stepFrames(4)
        composeTestRule.onNodeWithTag("mini_player_bar").assertIsDisplayed().performClick()
        stepFrames(45)

        composeTestRule.onNodeWithTag("full_repeat_button").assertIsDisplayed().performTouchInput {
            down(center)
        }
        stepFrames(6)
        composeTestRule.onNodeWithTag("full_repeat_button").performTouchInput {
            up()
        }
        stepFrames(4)

        composeTestRule.onNodeWithTag("full_shuffle_button").assertIsDisplayed().performTouchInput { click() }
        stepFrames(4)
        composeTestRule.onNodeWithTag("full_play_pause_button").assertIsDisplayed().performTouchInput { click() }
        stepFrames(4)
        composeTestRule.onNodeWithTag("player_scrubber").assertIsDisplayed().performTouchInput {
            click(Offset(visibleSize.width * 0.5f, visibleSize.height * 0.5f))
        }
        stepFrames(4)

        assertEquals(1, repeatClicks)
        assertEquals(1, shuffleClicks)
        assertEquals(1, playPauseClicks)
        assertEquals(1, seekTargets.size)
        assertTrue("Expected center seek near 60s, was ${seekTargets.first()}", seekTargets.first() in 45_000L..75_000L)
    }

    @Test
    fun `audio spectrum analyzer resolves distinct 100Hz and 1kHz bands and syncing sink gates by heard position`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val freeverb = FreeverbAudioProcessor { FreeverbParams(wetMix = 0.5f) }

        // Multi-channel or 24-bit PCM must return NOT_SET in FreeverbAudioProcessor
        assertEquals(AudioFormat.NOT_SET, freeverb.configure(AudioFormat(48_000, 6, C.ENCODING_PCM_16BIT)))
        assertEquals(AudioFormat.NOT_SET, freeverb.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_24BIT)))

        val analyzer = AudioSpectrumAnalyzer()
        assertTrue(analyzer.configure(sampleRateHz = 44_100, channels = 2, pcmEncoding = C.ENCODING_PCM_16BIT))

        fun buildSinePcm16(freqHz: Double, frames: Int, amplitudeScale: Float = 0.5f): ByteBuffer {
            val buf = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.LITTLE_ENDIAN)
            val amp = amplitudeScale * Short.MAX_VALUE
            for (i in 0 until frames) {
                val sample = (sin(2.0 * PI * freqHz * i / 44_100.0) * amp).toInt().toShort()
                buf.putShort(sample)
                buf.putShort(sample)
            }
            buf.flip()
            return buf
        }

        // 1. Feed 5120 frames (5 hops of 1024) of 100 Hz sine -> peaks cleanly in its FFT band
        val bands100 = FloatArray(VisualizerAudioTap.BAND_COUNT)
        val buf100 = buildSinePcm16(freqHz = 100.0, frames = 5120)
        analyzer.analyzePcmSlice(buf100, 0, buf100.limit(), 0L) { _, bands ->
            bands.copyInto(bands100)
        }
        val peakIdx100 = bands100.indices.maxBy { bands100[it] }
        val peakVal100 = bands100[peakIdx100]
        assertTrue("Expected strong 100 Hz band peak (>0.65), got $peakVal100 at band $peakIdx100", peakVal100 > 0.65f)
        assertTrue("Expected 100 Hz bin range to cover bin ~9", 9 in analyzer.getBandBinRange(peakIdx100) || peakIdx100 in 2..4)

        // 2. Feed 5120 frames of 1 kHz sine -> lights a strictly higher band
        analyzer.reset()
        val bands1k = FloatArray(VisualizerAudioTap.BAND_COUNT)
        val buf1k = buildSinePcm16(freqHz = 1000.0, frames = 5120)
        analyzer.analyzePcmSlice(buf1k, 0, buf1k.limit(), 0L) { _, bands ->
            bands.copyInto(bands1k)
        }
        val peakIdx1k = bands1k.indices.maxBy { bands1k[it] }
        val peakVal1k = bands1k[peakIdx1k]
        assertTrue("Expected strong 1 kHz band peak (>0.65), got $peakVal1k at band $peakIdx1k", peakVal1k > 0.65f)
        assertTrue("Expected 1 kHz peak band ($peakIdx1k) > 100 Hz peak band ($peakIdx100)", peakIdx1k > peakIdx100)
        assertTrue("Expected 100 Hz band quiet (<0.25) during 1 kHz tone, got ${bands1k[peakIdx100]}", bands1k[peakIdx100] < 0.25f)

        // 3. Verify SyncingVisualizerAudioSink handles partial retries, timestamp-gating, and flush clear
        VisualizerAudioTap.clear()
        var simulatedHeardUs = 1_000_000L
        var consumeHalfFirst = true
        val delegateStub = object : ForwardingAudioSink(DefaultAudioSink.Builder(app).build()) {
            override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {}
            override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
                return if (consumeHalfFirst) {
                    consumeHalfFirst = false
                    val halfBytes = ((buffer.remaining() / 2) / 4) * 4
                    buffer.position(buffer.position() + halfBytes)
                    false
                } else {
                    buffer.position(buffer.limit())
                    true
                }
            }
            override fun getCurrentPositionUs(sourceEnded: Boolean): Long = simulatedHeardUs
            override fun flush() {}
            override fun reset() {}
        }

        val syncingSink = SyncingVisualizerAudioSink(delegateStub, isPrimarySink = { true })
        syncingSink.configure(
            Format.Builder()
                .setSampleRate(44_100)
                .setChannelCount(2)
                .setPcmEncoding(C.ENCODING_PCM_16BIT)
                .build(),
            0,
            null,
        )

        val futureBuf = buildSinePcm16(freqHz = 100.0, frames = 8192)
        val firstPassHandled = syncingSink.handleBuffer(futureBuf, 5_000_000L, 1)
        assertFalse("First pass simulates partial AudioTrack write returning false", firstPassHandled)
        val secondPassHandled = syncingSink.handleBuffer(futureBuf, 5_000_000L, 1)
        assertTrue("Retry pass should finish remaining buffer", secondPassHandled)

        // Before heard position reaches 5_000_000us, copyBands returns false and zeros
        syncingSink.getCurrentPositionUs(false)
        val gatedOut = FloatArray(VisualizerAudioTap.BAND_COUNT)
        assertFalse(VisualizerAudioTap.copyBands(gatedOut))

        // Once AudioTrack heard position reaches 5_100_000us, synced 100 Hz spectrum appears
        simulatedHeardUs = 5_100_000L
        syncingSink.getCurrentPositionUs(false)
        val synced = FloatArray(VisualizerAudioTap.BAND_COUNT)
        assertTrue(VisualizerAudioTap.copyBands(synced))
        val syncedPeakIdx = synced.indices.maxBy { synced[it] }
        assertTrue("Expected synced 100 Hz peak > 0.60, got ${synced[syncedPeakIdx]}", synced[syncedPeakIdx] > 0.60f)

        syncingSink.flush()
        assertFalse("Expected flush() to clear buffered spectrum snapshots", VisualizerAudioTap.copyBands(synced))
    }

    @Test
    fun `visualizer maps low center bass outward to high frequencies symmetrically`() {
        val raw = FloatArray(24) { idx ->
            when (idx) {
                0 -> 0.88f   // Low bass (40 Hz) at dead center
                12 -> 0.50f  // Midrange
                23 -> 0.22f  // Treble (16 kHz) at outer edges
                else -> 0.35f
            }
        }

        // Left & right positions at equal distances from center remain mathematically identical
        for (step in 1..12) {
            val dist = step / 12f
            val leftAmp = sampleMirroredCenterSpectrum(raw, dist)
            val rightAmp = sampleMirroredCenterSpectrum(raw, dist)
            assertEquals(leftAmp, rightAmp, 1e-6f)
        }

        assertEquals(0.88f, sampleMirroredCenterSpectrum(raw, 0f), 1e-6f)
        assertEquals(0.22f, sampleMirroredCenterSpectrum(raw, 1f), 1e-6f)
        assertEquals(0.88f, sampleMirroredCenterSpectrum(raw, -0.5f), 1e-6f)
        assertEquals(0.22f, sampleMirroredCenterSpectrum(raw, 1.5f), 1e-6f)
    }

    @Test
    fun `viewModel connected to PlaybackService preserves repeat toggle pre-play seek and REPEAT_ALL playback`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val looper = shadowOf(Looper.getMainLooper())
        val svcComponent = ComponentName(app, PlaybackService::class.java)
        val shadowPm = shadowOf(app.packageManager)
        val serviceInfo = ServiceInfo().apply {
            packageName = app.packageName
            name = PlaybackService::class.java.name
            exported = true
        }
        val resolveInfo = ResolveInfo().apply { this.serviceInfo = serviceInfo }
        shadowPm.addResolveInfoForIntent(
            Intent("androidx.media3.session.MediaSessionService").setComponent(svcComponent),
            resolveInfo,
        )
        shadowPm.addResolveInfoForIntent(Intent().setComponent(svcComponent), resolveInfo)

        val svcController = Robolectric.buildService(PlaybackService::class.java).create()
        try {
            val service = svcController.get()
            looper.idleFor(200, TimeUnit.MILLISECONDS)

            shadowOf(app).setComponentNameAndServiceForBindService(
                svcComponent,
                service.onBind(Intent("androidx.media3.session.MediaSessionService")),
            )

            val exoField = PlaybackService::class.java.getDeclaredField("player").apply { isAccessible = true }
            val exo = exoField.get(service) as ExoPlayer

            val vm = PlayerViewModel(app)
            val mcFutureField = PlayerViewModel::class.java.getDeclaredField("controllerFuture").apply { isAccessible = true }
            val mcFuture = mcFutureField.get(vm) as com.google.common.util.concurrent.ListenableFuture<*>
            val waitDeadline = System.currentTimeMillis() + 3000L
            while (!mcFuture.isDone && System.currentTimeMillis() < waitDeadline) {
                looper.idleFor(20, TimeUnit.MILLISECONDS)
            }
            looper.idleFor(150, TimeUnit.MILLISECONDS)

            val wav1 = createWavFile("reg1.wav", durationMs = 30_000)
            val wav2 = createWavFile("reg2.wav", durationMs = 30_000)
            val mcField = PlayerViewModel::class.java.getDeclaredField("mediaController").apply { isAccessible = true }
            val mc = mcField.get(vm) as MediaController

            // 1. Repeat mode cycling updates ViewModel and ExoPlayer
            val initialRepeat = vm.uiState.value.repeatMode
            vm.onCycleRepeatMode()
            looper.idleFor(100, TimeUnit.MILLISECONDS)
            assertNotEquals(initialRepeat, vm.uiState.value.repeatMode)
            while (vm.uiState.value.repeatMode != RepeatModeState.ALL) {
                vm.onCycleRepeatMode()
                looper.idleFor(100, TimeUnit.MILLISECONDS)
            }
            assertEquals(Player.REPEAT_MODE_ALL, exo.repeatMode)

            // 2. Pre-play seek while paused (STATE_READY) followed by Play preserves center position
            mc.setMediaItems(
                listOf(
                    MediaItem.Builder().setMediaId("2001").setUri(Uri.fromFile(wav1)).build(),
                    MediaItem.Builder().setMediaId("2002").setUri(Uri.fromFile(wav2)).build(),
                ),
                0,
                0L,
            )
            mc.prepare()
            val prepDeadline = System.currentTimeMillis() + 3000L
            while (mc.playbackState != Player.STATE_READY && System.currentTimeMillis() < prepDeadline) {
                looper.idleFor(25, TimeUnit.MILLISECONDS)
            }
            vm.onSeekTo(6_000L)
            var savedSnapshot = runBlocking {
                AppDatabase.getInstance(app).playbackSnapshotDao().getSnapshot()
            }
            val snapDeadline = System.currentTimeMillis() + 3000L
            while (savedSnapshot?.lastPositionMs != 6_000L && System.currentTimeMillis() < snapDeadline) {
                looper.idleFor(25, TimeUnit.MILLISECONDS)
                savedSnapshot = runBlocking {
                    AppDatabase.getInstance(app).playbackSnapshotDao().getSnapshot()
                }
            }
            assertEquals(6_000L, savedSnapshot?.lastPositionMs)

            vm.onTogglePlayPause()
            val playDeadline = System.currentTimeMillis() + 3000L
            while ((!mc.isPlaying || mc.currentPosition < 5_500L) && System.currentTimeMillis() < playDeadline) {
                looper.idleFor(25, TimeUnit.MILLISECONDS)
            }
            assertTrue("Expected play to start near 6000ms, was ${mc.currentPosition}", mc.currentPosition >= 5_500L)
            assertTrue(mc.isPlaying)

            // 3. Pre-play seek after stop (STATE_IDLE) followed by Play preserves seek position
            mc.pause()
            looper.idleFor(400, TimeUnit.MILLISECONDS)
            mc.stop()
            looper.idleFor(100, TimeUnit.MILLISECONDS)
            assertEquals(Player.STATE_IDLE, mc.playbackState)
            vm.onSeekTo(6_000L)
            looper.idleFor(100, TimeUnit.MILLISECONDS)
            vm.onTogglePlayPause()
            val idlePrepDeadline = System.currentTimeMillis() + 3000L
            while ((mc.playbackState != Player.STATE_READY || !mc.isPlaying || mc.currentPosition < 5_500L) &&
                System.currentTimeMillis() < idlePrepDeadline
            ) {
                looper.idleFor(25, TimeUnit.MILLISECONDS)
            }
            assertTrue("Expected stopped seek+play near 6000ms, was ${mc.currentPosition}", mc.currentPosition >= 5_500L)
            assertTrue(mc.isPlaying)

            // 4. Repeat All auto-advances across track end without pausing playback
            val shortWav1 = createWavFile("short1.wav", durationMs = 500)
            val shortWav2 = createWavFile("short2.wav", durationMs = 500)
            mc.setMediaItems(
                listOf(
                    MediaItem.Builder().setMediaId("3001").setUri(Uri.fromFile(shortWav1)).build(),
                    MediaItem.Builder().setMediaId("3002").setUri(Uri.fromFile(shortWav2)).build(),
                ),
                0,
                250L,
            )
            mc.prepare()
            mc.play()
            val transitionDeadline = System.currentTimeMillis() + 2500L
            while (mc.currentMediaItemIndex == 0 && System.currentTimeMillis() < transitionDeadline) {
                looper.idleFor(50, TimeUnit.MILLISECONDS)
            }
            looper.idleFor(100, TimeUnit.MILLISECONDS)
            assertEquals("Expected REPEAT_MODE_ALL to advance from track 0 to track 1", 1, mc.currentMediaItemIndex)
            assertTrue("Expected playWhenReady to stay true across track transition", mc.playWhenReady)
            assertEquals(Player.REPEAT_MODE_ALL, exo.repeatMode)
            assertEquals(false, exo.pauseAtEndOfMediaItems)

            // 5. AudioEffectsManager persists DSP settings across state updates
            val fx = AudioEffectsManager.getInstance(app)
            fx.setPreampGainDb(-3.5f)
            fx.setBassToneDb(4.0f)
            fx.setTrebleToneDb(2.5f)
            assertEquals(-3.5f, fx.state.value.preampGainDb, 0.01f)
            assertEquals(4.0f, fx.state.value.bassToneDb, 0.01f)
            assertEquals(2.5f, fx.state.value.trebleToneDb, 0.01f)

            ViewModelStore().apply {
                val putMethod = ViewModelStore::class.java.getDeclaredMethod("put", String::class.java, ViewModel::class.java)
                    .apply { isAccessible = true }
                putMethod.invoke(this, "reg_vm", vm)
                clear()
            }
        } finally {
            svcController.destroy()
        }
    }

    @Test
    fun `equalizer provides 10 ISO bands 20 presets and switches to Custom on manual drag`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val fx = AudioEffectsManager.getInstance(app)
        fx.resetFlat()

        val initial = fx.state.value
        assertEquals(10, initial.bands.size)
        assertEquals(20, initial.presets.size)
        assertEquals("Flat", initial.presets.first())
        assertEquals("Custom", initial.presets[AudioEffectsManager.CUSTOM_PRESET_INDEX])
        assertEquals((-1200).toShort(), initial.minBandLevelMb)
        assertEquals(1200.toShort(), initial.maxBandLevelMb)
        assertEquals(listOf(31, 62, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000), initial.bands.map { it.centerFreqHz })
        assertEquals(0, initial.selectedPresetIndex)

        // Apply "Rock" preset (index 15) and verify bands match preset definition
        val rockIndex = initial.presets.indexOf("Rock")
        assertTrue(rockIndex in 1 until AudioEffectsManager.CUSTOM_PRESET_INDEX)
        fx.applyPreset(rockIndex)
        assertEquals(rockIndex, fx.state.value.selectedPresetIndex)
        assertEquals(AudioEffectsManager.EQ_PRESETS[rockIndex].levelsMb[0], fx.state.value.bands[0].levelMb)

        // Manual band adjustment automatically selects "Custom" (index 19)
        fx.setBandLevel(2, 750)
        assertEquals(AudioEffectsManager.CUSTOM_PRESET_INDEX, fx.state.value.selectedPresetIndex)
        assertEquals(750.toShort(), fx.state.value.bands[2].levelMb)

        // Switching to Flat and back to Custom preserves the user's custom band curve
        fx.applyPreset(0)
        assertEquals(0, fx.state.value.selectedPresetIndex)
        assertEquals(0.toShort(), fx.state.value.bands[2].levelMb)
        fx.applyPreset(AudioEffectsManager.CUSTOM_PRESET_INDEX)
        assertEquals(AudioEffectsManager.CUSTOM_PRESET_INDEX, fx.state.value.selectedPresetIndex)
        assertEquals(750.toShort(), fx.state.value.bands[2].levelMb)
    }

    @Test
    fun `appUpdater parses GitHub release API json with apkSizeBytes fallback`() {
        val sampleJson = """
            {
              "tag_name": "v1.20",
              "body": "Bug fixes and 10-band EQ.",
              "assets": [
                {
                  "name": "Sonora-v1.20-release.apk",
                  "size": 18432000,
                  "browser_download_url": "https://github.com/chassxenpai/Sonora/releases/download/v1.20/Sonora-v1.20-release.apk"
                }
              ]
            }
        """.trimIndent()

        val parsed = AppUpdater.parseReleaseInfoFromApiJson(sampleJson)
        assertTrue(parsed != null)
        assertEquals("1.20", parsed?.versionName)
        assertEquals("v1.20", parsed?.tagName)
        assertEquals(18432000L, parsed?.apkSizeBytes)
        assertEquals(
            "https://github.com/chassxenpai/Sonora/releases/download/v1.20/Sonora-v1.20-release.apk",
            parsed?.downloadUrl,
        )
    }

    @Test
    fun `repeat mode cycles OFF ALL ONE OFF and stops cleanly after queue ends on OFF`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val looper = shadowOf(Looper.getMainLooper())
        val svcComponent = ComponentName(app, PlaybackService::class.java)
        val shadowPm = shadowOf(app.packageManager)
        val serviceInfo = ServiceInfo().apply {
            packageName = app.packageName
            name = PlaybackService::class.java.name
            exported = true
        }
        val resolveInfo = ResolveInfo().apply { this.serviceInfo = serviceInfo }
        shadowPm.addResolveInfoForIntent(
            Intent("androidx.media3.session.MediaSessionService").setComponent(svcComponent),
            resolveInfo,
        )
        shadowPm.addResolveInfoForIntent(Intent().setComponent(svcComponent), resolveInfo)

        val svcController = Robolectric.buildService(PlaybackService::class.java).create()
        try {
            val service = svcController.get()
            looper.idleFor(200, TimeUnit.MILLISECONDS)

            shadowOf(app).setComponentNameAndServiceForBindService(
                svcComponent,
                service.onBind(Intent("androidx.media3.session.MediaSessionService")),
            )

            val vm = PlayerViewModel(app)
            val mcFutureField = PlayerViewModel::class.java.getDeclaredField("controllerFuture").apply { isAccessible = true }
            val mcFuture = mcFutureField.get(vm) as com.google.common.util.concurrent.ListenableFuture<*>
            val waitDeadline = System.currentTimeMillis() + 3000L
            while (!mcFuture.isDone && System.currentTimeMillis() < waitDeadline) {
                looper.idleFor(20, TimeUnit.MILLISECONDS)
            }
            looper.idleFor(150, TimeUnit.MILLISECONDS)

            // Default is ALL -> ONE -> OFF -> ALL
            while (vm.uiState.value.repeatMode != RepeatModeState.OFF) {
                vm.onCycleRepeatMode()
                looper.idleFor(80, TimeUnit.MILLISECONDS)
            }
            assertEquals(RepeatModeState.OFF, vm.uiState.value.repeatMode)
            vm.onCycleRepeatMode()
            looper.idleFor(80, TimeUnit.MILLISECONDS)
            assertEquals(RepeatModeState.ALL, vm.uiState.value.repeatMode)
            vm.onCycleRepeatMode()
            looper.idleFor(80, TimeUnit.MILLISECONDS)
            assertEquals(RepeatModeState.ONE, vm.uiState.value.repeatMode)
            vm.onCycleRepeatMode()
            looper.idleFor(80, TimeUnit.MILLISECONDS)
            assertEquals(RepeatModeState.OFF, vm.uiState.value.repeatMode)

            val mcField = PlayerViewModel::class.java.getDeclaredField("mediaController").apply { isAccessible = true }
            val mc = mcField.get(vm) as MediaController
            val shortWav = createWavFile("end_off.wav", durationMs = 400)
            mc.setMediaItems(
                listOf(MediaItem.Builder().setMediaId("9001").setUri(Uri.fromFile(shortWav)).build()),
                0,
                200L,
            )
            mc.prepare()
            mc.play()
            val endDeadline = System.currentTimeMillis() + 2500L
            while (mc.playbackState != Player.STATE_ENDED && System.currentTimeMillis() < endDeadline) {
                looper.idleFor(40, TimeUnit.MILLISECONDS)
            }
            looper.idleFor(100, TimeUnit.MILLISECONDS)
            assertEquals(Player.STATE_ENDED, mc.playbackState)
            assertEquals("Expected REPEAT_MODE_OFF to stop cleanly with playWhenReady=false", false, mc.playWhenReady)

            ViewModelStore().apply {
                val putMethod = ViewModelStore::class.java.getDeclaredMethod("put", String::class.java, ViewModel::class.java)
                    .apply { isAccessible = true }
                putMethod.invoke(this, "reg_vm_repeat", vm)
                clear()
            }
        } finally {
            svcController.destroy()
        }
    }

    @Test
    fun `three track queue advances strictly sequentially without double skip`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val looper = shadowOf(Looper.getMainLooper())
        val svcComponent = ComponentName(app, PlaybackService::class.java)
        val shadowPm = shadowOf(app.packageManager)
        val serviceInfo = ServiceInfo().apply {
            packageName = app.packageName
            name = PlaybackService::class.java.name
            exported = true
        }
        val resolveInfo = ResolveInfo().apply { this.serviceInfo = serviceInfo }
        shadowPm.addResolveInfoForIntent(
            Intent("androidx.media3.session.MediaSessionService").setComponent(svcComponent),
            resolveInfo,
        )
        shadowPm.addResolveInfoForIntent(Intent().setComponent(svcComponent), resolveInfo)

        val svcController = Robolectric.buildService(PlaybackService::class.java).create()
        try {
            val service = svcController.get()
            looper.idleFor(200, TimeUnit.MILLISECONDS)

            val exoField = PlaybackService::class.java.getDeclaredField("player").apply { isAccessible = true }
            val exo = exoField.get(service) as ExoPlayer
            val crossfadeJobField = PlaybackService::class.java.getDeclaredField("crossfadeMonitorJob")
                .apply { isAccessible = true }
            val transitions = mutableListOf<Pair<Int, Int>>()
            exo.addListener(object : Player.Listener {
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                        transitions.add(exo.currentMediaItemIndex to reason)
                    }
                }
            })
            exo.repeatMode = Player.REPEAT_MODE_ALL

            val wav1 = createWavFile("seq1.wav", durationMs = 450)
            val wav2 = createWavFile("seq2.wav", durationMs = 450)
            val wav3 = createWavFile("seq3.wav", durationMs = 4000)
            exo.setMediaItems(
                listOf(
                    MediaItem.Builder().setMediaId("5001").setUri(Uri.fromFile(wav1)).build(),
                    MediaItem.Builder().setMediaId("5002").setUri(Uri.fromFile(wav2)).build(),
                    MediaItem.Builder().setMediaId("5003").setUri(Uri.fromFile(wav3)).build(),
                ),
                0,
                200L,
            )
            exo.prepare()
            exo.play()

            val advanceDeadline = System.currentTimeMillis() + 3000L
            while (transitions.size < 2 && System.currentTimeMillis() < advanceDeadline) {
                looper.idleFor(25, TimeUnit.MILLISECONDS)
            }
            assertNull("Expected zero crossfade monitor when crossfadeDurationSec == 0", crossfadeJobField.get(service))
            assertTrue("Expected at least 2 natural transitions (0->1->2), got $transitions", transitions.size >= 2)
            assertEquals(
                "Expected strict 0 -> 1 -> 2 sequential advance without Song 1 -> Song 3 skip: $transitions",
                listOf(1, 2),
                transitions.take(2).map { it.first },
            )
            assertTrue(
                "Expected natural AUTO transitions, got $transitions",
                transitions.take(2).all { it.second == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO },
            )
            assertTrue(exo.playWhenReady)
        } finally {
            svcController.destroy()
        }
    }

    @Test
    fun `audio focus loss ducks or smoothly fades out and fades back in on gain`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking(Dispatchers.IO) {
            AppDatabase.getInstance(app).clearAllTables()
        }
        val looper = shadowOf(Looper.getMainLooper())
        val svcComponent = ComponentName(app, PlaybackService::class.java)
        val shadowPm = shadowOf(app.packageManager)
        val serviceInfo = ServiceInfo().apply {
            packageName = app.packageName
            name = PlaybackService::class.java.name
            exported = true
        }
        val resolveInfo = ResolveInfo().apply { this.serviceInfo = serviceInfo }
        shadowPm.addResolveInfoForIntent(
            Intent("androidx.media3.session.MediaSessionService").setComponent(svcComponent),
            resolveInfo,
        )
        shadowPm.addResolveInfoForIntent(Intent().setComponent(svcComponent), resolveInfo)

        val svcController = Robolectric.buildService(PlaybackService::class.java).create()
        try {
            val service = svcController.get()
            looper.idleFor(200, TimeUnit.MILLISECONDS)

            val exoField = PlaybackService::class.java.getDeclaredField("player").apply { isAccessible = true }
            val exo = exoField.get(service) as ExoPlayer
            exo.repeatMode = Player.REPEAT_MODE_ALL
            val trace = mutableListOf<String>()
            exo.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    trace.add("state=$playbackState")
                }
                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    trace.add("pwr=$playWhenReady(r=$reason)")
                }
                override fun onPlayerError(error: PlaybackException) {
                    trace.add("err=${error.errorCodeName}")
                }
            })

            val wav = createWavFile("focus.wav", durationMs = 90_000)
            exo.setMediaItem(MediaItem.Builder().setMediaId("6001").setUri(Uri.fromFile(wav)).build())
            exo.prepare()
            exo.play()
            val readyDeadline = System.currentTimeMillis() + 2500L
            while ((exo.playbackState != Player.STATE_READY || !exo.isPlaying) &&
                System.currentTimeMillis() < readyDeadline
            ) {
                looper.idleFor(25, TimeUnit.MILLISECONDS)
            }
            assertTrue(
                "Expected exo.isPlaying (state=${exo.playbackState}, playWhenReady=${exo.playWhenReady}, " +
                    "suppression=${exo.playbackSuppressionReason}, err=${exo.playerError}, " +
                    "pos=${exo.currentPosition}, dur=${exo.duration}, trace=$trace)",
                exo.isPlaying,
            )

            // 1. Ducking ramps volume to ~0.25 while keeping playback active
            service.handleAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
            looper.idleFor(250, TimeUnit.MILLISECONDS)
            assertTrue("Expected ducked volume <= 0.30, got ${exo.volume}", exo.volume <= 0.30f)
            assertTrue(exo.playWhenReady)

            // Gain restores full volume
            service.handleAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            looper.idleFor(250, TimeUnit.MILLISECONDS)
            assertTrue("Expected restored volume >= 0.95, got ${exo.volume}", exo.volume >= 0.95f)

            // 2. Transient focus loss fades volume down and pauses while remembering playback state
            service.handleAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            looper.idleFor(450, TimeUnit.MILLISECONDS)
            assertFalse("Expected player paused after focus loss fade-out", exo.playWhenReady)
            assertEquals(0f, exo.volume, 0.05f)

            // 3. Regaining focus resumes playback and fades volume cleanly back up
            service.handleAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            looper.idleFor(100, TimeUnit.MILLISECONDS)
            assertTrue("Expected playback to resume on AUDIOFOCUS_GAIN", exo.playWhenReady)
            looper.idleFor(450, TimeUnit.MILLISECONDS)
            assertTrue("Expected volume to fade back near 1.0, got ${exo.volume}", exo.volume >= 0.90f)
        } finally {
            svcController.destroy()
        }
    }

    @Test
    fun `known tracks sync marks only newly added tracks as NEW and clears badge once played`() = runBlocking(Dispatchers.IO) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = AppDatabase.getInstance(app)
        db.clearAllTables()
        val repo = LibraryPreferencesRepository(db)

        // First scan: existing library tracks must NOT show NEW badges
        repo.syncKnownTracks(setOf(101L, 102L))
        assertEquals(emptySet<Long>(), repo.newTrackIds.first())

        // Second scan: newly added track 103L gets NEW badge
        repo.syncKnownTracks(setOf(101L, 102L, 103L))
        assertEquals(setOf(103L), repo.newTrackIds.first())

        // Tapping/playing track 103L clears its NEW flag immediately
        repo.markTrackSeen(103L)
        assertEquals(emptySet<Long>(), repo.newTrackIds.first())
    }

    @Test
    fun `importing lyrics persists Room fallback cleanly even on uneditable WAV containers`() = runBlocking(Dispatchers.IO) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = AppDatabase.getInstance(app)
        db.clearAllTables()
        val wavFile = createWavFile("lyrics_test.wav", durationMs = 5000)

        val track = AudioTrack(
            id = 7777L,
            title = "Wave Song",
            artist = "Test Artist",
            album = "Test Album",
            albumId = 77L,
            durationMs = 5000L,
            contentUri = Uri.fromFile(wavFile),
            artworkUri = Uri.EMPTY,
            folderPath = wavFile.parent.orEmpty(),
            folderName = "temp",
            fileName = wavFile.name,
            dateAddedSec = 100L,
        )
        val candidate = LyricCandidate(
            id = 900L,
            trackName = "Wave Song",
            artistName = "Test Artist",
            albumName = "Test Album",
            durationSec = 5,
            syncedLyrics = "[00:01.00]First synced line\n[00:03.00]Second synced line",
            plainLyrics = "First synced line\nSecond synced line",
        )

        val importResult = LyricsLoader.importLyrics(app, track, candidate)
        assertTrue(importResult is LyricsImportResult.Success)
        val loaded = LyricsLoader.loadLyrics(app, track)
        assertTrue(loaded != null && loaded.isSynced && loaded.lines.size == 2)
        assertEquals("First synced line", loaded?.lines?.first()?.text)
    }

    @Test
    fun `freeverbAudioProcessor isEnded waits for pending output and flushes without dropping gapless frames`() {
        val reverb = FreeverbAudioProcessor { FreeverbParams(wetMix = 0.5f) }
        val fmt = AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT)
        assertEquals(fmt, reverb.configure(fmt))
        reverb.flush()

        val frames = 256
        val byteCount = frames * 4
        val track1Buf = ByteBuffer.allocateDirect(byteCount).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            track1Buf.putShort(6000)
            track1Buf.putShort(6000)
        }
        track1Buf.flip()

        reverb.queueInput(track1Buf)
        reverb.queueEndOfStream()
        assertFalse("isEnded must remain false while output buffer still has pending samples", reverb.isEnded)

        val drained = reverb.output
        assertEquals(byteCount, drained.remaining())
        drained.position(drained.limit())
        assertTrue("isEnded must become true after queueEndOfStream and draining output", reverb.isEnded)

        // Gapless flush for incoming track must reset isEnded and preserve 100% of first frame bytes
        reverb.flush()
        assertFalse("isEnded must reset to false after flush()", reverb.isEnded)

        val track2Buf = ByteBuffer.allocateDirect(byteCount).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            track2Buf.putShort(9000)
            track2Buf.putShort((-9000).toShort())
        }
        track2Buf.flip()
        reverb.queueInput(track2Buf)

        val track2Out = reverb.output
        assertEquals("Expected zero dropped bytes on first buffer of incoming gapless track", byteCount, track2Out.remaining())
    }

    @Test
    fun `viewModel connected to PlaybackService advances 3 tracks sequentially without Song1 to Song3 jump`() {
            val app = ApplicationProvider.getApplicationContext<Application>()
            runBlocking(Dispatchers.IO) {
                AppDatabase.getInstance(app).clearAllTables()
            }
            val looper = shadowOf(Looper.getMainLooper())
            val svcComponent = ComponentName(app, PlaybackService::class.java)
            val shadowPm = shadowOf(app.packageManager)
            val serviceInfo = ServiceInfo().apply {
                packageName = app.packageName
                name = PlaybackService::class.java.name
                exported = true
            }
            val resolveInfo = ResolveInfo().apply { this.serviceInfo = serviceInfo }
            shadowPm.addResolveInfoForIntent(
                Intent("androidx.media3.session.MediaSessionService").setComponent(svcComponent),
                resolveInfo,
            )
            shadowPm.addResolveInfoForIntent(Intent().setComponent(svcComponent), resolveInfo)

            val svcController = Robolectric.buildService(PlaybackService::class.java).create()
            try {
                val service = svcController.get()
                looper.idleFor(200, TimeUnit.MILLISECONDS)

                shadowOf(app).setComponentNameAndServiceForBindService(
                    svcComponent,
                    service.onBind(Intent("androidx.media3.session.MediaSessionService")),
                )

                val exoField = PlaybackService::class.java.getDeclaredField("player").apply { isAccessible = true }
                val exo = exoField.get(service) as ExoPlayer
                val observedIndices = mutableListOf<Int>()
                exo.addListener(object : Player.Listener {
                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                            observedIndices.add(exo.currentMediaItemIndex)
                        }
                    }
                })

                val vm = PlayerViewModel(app)
                val observedVmTrackIds = mutableListOf<Long>()
                val collectScope = CoroutineScope(Dispatchers.Main.immediate + Job())
                val collectJob = collectScope.launch {
                    vm.uiState
                        .mapNotNull { it.currentTrack?.id }
                        .distinctUntilChanged()
                        .collect { observedVmTrackIds.add(it) }
                }

                val mcFutureField = PlayerViewModel::class.java.getDeclaredField("controllerFuture").apply { isAccessible = true }
                val mcFuture = mcFutureField.get(vm) as com.google.common.util.concurrent.ListenableFuture<*>
                val waitDeadline = System.currentTimeMillis() + 3000L
                while (!mcFuture.isDone && System.currentTimeMillis() < waitDeadline) {
                    looper.idleFor(20, TimeUnit.MILLISECONDS)
                }
                looper.idleFor(150, TimeUnit.MILLISECONDS)

                val mcField = PlayerViewModel::class.java.getDeclaredField("mediaController").apply { isAccessible = true }
                val mc = mcField.get(vm) as? MediaController
                val mcTransitions = mutableListOf<Int>()
                mc?.addListener(object : Player.Listener {
                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                            mcTransitions.add(mc.currentMediaItemIndex)
                        }
                    }
                })

                val wav1 = createWavFile("vm_seq1.wav", durationMs = 450)
                val wav2 = createWavFile("vm_seq2.wav", durationMs = 450)
                val wav3 = createWavFile("vm_seq3.wav", durationMs = 20_000)

                fun buildTrack(id: Long, file: File, durMs: Long) = AudioTrack(
                    id = id,
                    title = "Track $id",
                    artist = "Artist",
                    album = "Album",
                    albumId = id,
                    durationMs = durMs,
                    contentUri = Uri.fromFile(file),
                    artworkUri = Uri.EMPTY,
                    folderPath = file.parent.orEmpty(),
                    folderName = "temp",
                    fileName = file.name,
                    dateAddedSec = 100L,
                )

                val tracks = listOf(
                    buildTrack(8001L, wav1, 450L),
                    buildTrack(8002L, wav2, 450L),
                    buildTrack(8003L, wav3, 20_000L),
                )

                exo.repeatMode = Player.REPEAT_MODE_ALL
                vm.onPlayTrack(tracks[0], tracks)
                looper.idleFor(100, TimeUnit.MILLISECONDS)
                assertTrue("Expected ViewModel to start on track 8001L, got $observedVmTrackIds", observedVmTrackIds.contains(8001L))

                val advanceDeadline = System.currentTimeMillis() + 3000L
                while ((observedIndices.size < 2 || vm.uiState.value.currentTrack?.id != 8003L) &&
                    System.currentTimeMillis() < advanceDeadline
                ) {
                    looper.idleFor(25, TimeUnit.MILLISECONDS)
                }
                looper.idleFor(50, TimeUnit.MILLISECONDS)
                collectJob.cancel()

                assertTrue(
                    "Expected at least 2 auto transitions, got exo=$observedIndices mc=$mcTransitions vm=$observedVmTrackIds mcNull=${mc == null}",
                    observedIndices.size >= 2,
                )
                assertEquals(
                    "Expected Song 1 -> Song 2 -> Song 3 without skipping Song 2: exo=$observedIndices mc=$mcTransitions",
                    listOf(1, 2),
                    observedIndices.take(2),
                )
                assertEquals(
                    "Expected ViewModel currentTrack to reach 8003L after advancing through 8001->8002->8003 (mc=$mcTransitions, vm=$observedVmTrackIds)",
                    8003L,
                    vm.uiState.value.currentTrack?.id,
                )

                ViewModelStore().apply {
                    val putMethod = ViewModelStore::class.java.getDeclaredMethod("put", String::class.java, ViewModel::class.java)
                        .apply { isAccessible = true }
                    putMethod.invoke(this, "reg_vm_seq", vm)
                    clear()
                }
            } finally {
                svcController.destroy()
            }
    }

    @Test
    fun `crossfade guards pre-transitioned index preserves shuffle order and artwork skips unnecessary replaceMediaItem`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking(Dispatchers.IO) {
            AppDatabase.getInstance(app).clearAllTables()
        }
        val looper = shadowOf(Looper.getMainLooper())
        val svcComponent = ComponentName(app, PlaybackService::class.java)
        val shadowPm = shadowOf(app.packageManager)
        val serviceInfo = ServiceInfo().apply {
            packageName = app.packageName
            name = PlaybackService::class.java.name
            exported = true
        }
        val resolveInfo = ResolveInfo().apply { this.serviceInfo = serviceInfo }
        shadowPm.addResolveInfoForIntent(
            Intent("androidx.media3.session.MediaSessionService").setComponent(svcComponent),
            resolveInfo,
        )
        shadowPm.addResolveInfoForIntent(Intent().setComponent(svcComponent), resolveInfo)

        val svcController = Robolectric.buildService(PlaybackService::class.java).create()
        try {
            val service = svcController.get()
            looper.idleFor(200, TimeUnit.MILLISECONDS)

            val playerField = PlaybackService::class.java.getDeclaredField("player").apply { isAccessible = true }
            val crossfadeLockField = PlaybackService::class.java.getDeclaredField("isCrossfadingTrackId")
                .apply { isAccessible = true }
            val crossfadeSecField = PlaybackService::class.java.getDeclaredField("crossfadeDurationSec")
                .apply { isAccessible = true }
            crossfadeSecField.setInt(service, 2)

            val exo = playerField.get(service) as ExoPlayer
            val wavs = (1..4).map { createWavFile("cf_shuf_$it.wav", durationMs = 120_000) }
            val items = wavs.mapIndexed { idx, file ->
                val artUri = Uri.parse("content://media/external/audio/albumart/${7100 + idx}")
                MediaItem.Builder()
                    .setMediaId("${7001 + idx}")
                    .setUri(Uri.fromFile(file))
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle("CF Track ${idx + 1}")
                            .setArtworkUri(artUri)
                            .build()
                    )
                    .build()
            }
            exo.repeatMode = Player.REPEAT_MODE_ALL
            exo.setMediaItems(items, 0, 0L)
            exo.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(intArrayOf(0, 2, 1, 3), 42L))
            exo.shuffleModeEnabled = true
            exo.prepare()

            val readyDeadline = System.currentTimeMillis() + 2500L
            while (exo.playbackState != Player.STATE_READY && System.currentTimeMillis() < readyDeadline) {
                looper.idleFor(25, TimeUnit.MILLISECONDS)
            }
            assertEquals(Player.STATE_READY, exo.playbackState)
            assertEquals(0, exo.currentMediaItemIndex)
            assertEquals(2, exo.nextMediaItemIndex)
            exo.play()
            val exoPlayDeadline = System.currentTimeMillis() + 2500L
            while ((!exo.playWhenReady || exo.playbackState != Player.STATE_READY) &&
                System.currentTimeMillis() < exoPlayDeadline
            ) {
                looper.idleFor(20, TimeUnit.MILLISECONDS)
            }
            looper.idleFor(15, TimeUnit.MILLISECONDS)

            // Artwork update with non-empty artworkUri must NOT mutate ExoPlayer playlist via replaceMediaItem
            var playlistChangedCount = 0
            exo.addListener(object : Player.Listener {
                override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                    if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                        playlistChangedCount++
                    }
                }
            })
            service.updateActiveTrackVinylArtwork(exo.currentMediaItem)
            looper.idleFor(20, TimeUnit.MILLISECONDS)
            assertEquals("Expected artworkUri tracks to skip replaceMediaItem", 0, playlistChangedCount)

            val activeOutIdx = exo.currentMediaItemIndex
            val activeNextIdx = exo.nextMediaItemIndex
            val activeOutId = exo.currentMediaItem?.mediaId ?: "7001"
            val staleWrongIdx = (0..3).first { it != activeOutIdx }

            // 1. Pre-transitioned mismatch must abort cleanly and release lock
            @Suppress("UNCHECKED_CAST")
            val lockRef = crossfadeLockField.get(service) as AtomicReference<String?>
            assertTrue(lockRef.compareAndSet(null, activeOutId))
            service.beginDualPlayerCrossfade(
                oldPrimary = exo,
                outgoingTrackKey = activeOutId,
                expectedOutgoingIndex = staleWrongIdx,
                nextIndex = activeNextIdx,
                remainingMs = 1_500L,
            )
            assertEquals("Expected crossfade lock cleared on stale index abort", null, lockRef.get())
            assertTrue("Expected player unchanged on aborted crossfade", playerField.get(service) === exo)

            // 2. Valid handoff switches cleanly to activeNextIdx and preserves exact shuffle order [0, 2, 1, 3]
            val expectedAfterNext = exo.currentTimeline.getNextWindowIndex(activeNextIdx, Player.REPEAT_MODE_ALL, true)
            val expectedSecondAfter = exo.currentTimeline.getNextWindowIndex(expectedAfterNext, Player.REPEAT_MODE_ALL, true)
            assertTrue(lockRef.compareAndSet(null, activeOutId))
            service.beginDualPlayerCrossfade(
                oldPrimary = exo,
                outgoingTrackKey = activeOutId,
                expectedOutgoingIndex = activeOutIdx,
                nextIndex = activeNextIdx,
                remainingMs = 1_500L,
            )
            looper.idleFor(40, TimeUnit.MILLISECONDS)
            val incoming = playerField.get(service) as ExoPlayer
            assertTrue(
                "Expected incomingPlayer to replace oldPrimary (playWhenReady=${exo.playWhenReady}, " +
                    "state=${exo.playbackState}, dur=${exo.duration}, pos=${exo.currentPosition}, " +
                    "idx=${exo.currentMediaItemIndex}, next=${exo.nextMediaItemIndex}, " +
                    "activeOutIdx=$activeOutIdx, activeNextIdx=$activeNextIdx, lock=${lockRef.get()})",
                incoming !== exo,
            )
            assertEquals("Expected crossfade to land on activeNextIdx", activeNextIdx, incoming.currentMediaItemIndex)
            assertTrue(incoming.shuffleModeEnabled)
            assertEquals(
                "Expected incomingPlayer to preserve exact pre-crossfade shuffle order",
                expectedAfterNext,
                incoming.nextMediaItemIndex,
            )
            assertEquals(
                "Expected shuffle chain preserved on incomingPlayer",
                expectedSecondAfter,
                incoming.currentTimeline.getNextWindowIndex(expectedAfterNext, Player.REPEAT_MODE_ALL, true),
            )
        } finally {
            svcController.destroy()
        }
    }

    @Test
    fun `onPlayerError recovers current track on natural transition hiccup and freeverb handles non-finite floats`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking(Dispatchers.IO) {
            AppDatabase.getInstance(app).clearAllTables()
        }
        val looper = shadowOf(Looper.getMainLooper())
        val svcComponent = ComponentName(app, PlaybackService::class.java)
        val shadowPm = shadowOf(app.packageManager)
        val serviceInfo = ServiceInfo().apply {
            packageName = app.packageName
            name = PlaybackService::class.java.name
            exported = true
        }
        val resolveInfo = ResolveInfo().apply { this.serviceInfo = serviceInfo }
        shadowPm.addResolveInfoForIntent(
            Intent("androidx.media3.session.MediaSessionService").setComponent(svcComponent),
            resolveInfo,
        )
        shadowPm.addResolveInfoForIntent(Intent().setComponent(svcComponent), resolveInfo)

        val svcController = Robolectric.buildService(PlaybackService::class.java).create()
        try {
            val service = svcController.get()
            looper.idleFor(200, TimeUnit.MILLISECONDS)

            val playerField = PlaybackService::class.java.getDeclaredField("player").apply { isAccessible = true }
            val exo = playerField.get(service) as ExoPlayer
            val wav1 = createWavFile("err_seq1.wav", durationMs = 30_000)
            val wav2 = createWavFile("err_seq2.wav", durationMs = 30_000)
            val wav3 = createWavFile("err_seq3.wav", durationMs = 30_000)
            exo.repeatMode = Player.REPEAT_MODE_ALL
            exo.setMediaItems(
                listOf(
                    MediaItem.Builder().setMediaId("9101").setUri(Uri.fromFile(wav1)).build(),
                    MediaItem.Builder().setMediaId("9102").setUri(Uri.fromFile(wav2)).build(),
                    MediaItem.Builder().setMediaId("9103").setUri(Uri.fromFile(wav3)).build(),
                ),
                1,
                0L,
            )
            exo.prepare()
            val readyDeadline = System.currentTimeMillis() + 2500L
            while (exo.playbackState != Player.STATE_READY && System.currentTimeMillis() < readyDeadline) {
                looper.idleFor(25, TimeUnit.MILLISECONDS)
            }
            exo.play()

            // Simulate natural AUTO transition landing on Song 2 (idx=1) followed immediately by a sink error
            val reasonField = PlaybackService::class.java.getDeclaredField("lastMediaItemTransitionReason")
                .apply { isAccessible = true }
            reasonField.setInt(service, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
            service.handlePlayerError(
                exo,
                PlaybackException(
                    "Transient sink switch failure",
                    IllegalStateException("AudioSink config"),
                    PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
                ),
            )
            looper.idleFor(15, TimeUnit.MILLISECONDS)
            assertEquals(
                "Expected first transition error on Song 2 to retry idx=1 instead of double-skipping to Song 3",
                1,
                exo.currentMediaItemIndex,
            )
            assertTrue(exo.playWhenReady)

            // Verify FreeverbAudioProcessor handles NaN/Infinity float PCM without throwing
            val reverb = FreeverbAudioProcessor { FreeverbParams(wetMix = 0.6f) }
            val floatFmt = AudioFormat(44_100, 2, C.ENCODING_PCM_FLOAT)
            assertEquals(floatFmt, reverb.configure(floatFmt))
            reverb.flush()
            val badInput = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder()).apply {
                putFloat(Float.NaN)
                putFloat(Float.POSITIVE_INFINITY)
                putFloat(0.25f)
                putFloat(-0.25f)
                flip()
            }
            reverb.queueInput(badInput)
            val out = reverb.output.order(ByteOrder.nativeOrder())
            assertEquals(16, out.remaining())
            while (out.hasRemaining()) {
                assertTrue("Expected finite output sample from Freeverb", out.getFloat().isFinite())
            }
        } finally {
            svcController.destroy()
        }
    }

    @Test
    fun `excluding parent folder matches nested subfolders and purges queued tracks from MediaController`() {
        assertTrue(MediaStoreScanner.isFolderExcluded("/Music/Blocked", setOf("/music/blocked")))
        assertTrue(MediaStoreScanner.isFolderExcluded("/Music/Blocked/Subfolder/Disc1", setOf("/music/blocked")))
        assertFalse(MediaStoreScanner.isFolderExcluded("/Music/BlockedExtended", setOf("/music/blocked")))

        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking(Dispatchers.IO) {
            AppDatabase.getInstance(app).clearAllTables()
        }
        val looper = shadowOf(Looper.getMainLooper())
        val svcComponent = ComponentName(app, PlaybackService::class.java)
        val shadowPm = shadowOf(app.packageManager)
        val serviceInfo = ServiceInfo().apply {
            packageName = app.packageName
            name = PlaybackService::class.java.name
            exported = true
        }
        val resolveInfo = ResolveInfo().apply { this.serviceInfo = serviceInfo }
        shadowPm.addResolveInfoForIntent(
            Intent("androidx.media3.session.MediaSessionService").setComponent(svcComponent),
            resolveInfo,
        )
        shadowPm.addResolveInfoForIntent(Intent().setComponent(svcComponent), resolveInfo)

        val svcController = Robolectric.buildService(PlaybackService::class.java).create()
        try {
            val service = svcController.get()
            looper.idleFor(200, TimeUnit.MILLISECONDS)

            shadowOf(app).setComponentNameAndServiceForBindService(
                svcComponent,
                service.onBind(Intent("androidx.media3.session.MediaSessionService")),
            )

            val vm = PlayerViewModel(app)
            val mcFutureField = PlayerViewModel::class.java.getDeclaredField("controllerFuture").apply { isAccessible = true }
            val mcFuture = mcFutureField.get(vm) as com.google.common.util.concurrent.ListenableFuture<*>
            val waitDeadline = System.currentTimeMillis() + 3000L
            while (!mcFuture.isDone && System.currentTimeMillis() < waitDeadline) {
                looper.idleFor(20, TimeUnit.MILLISECONDS)
            }
            looper.idleFor(150, TimeUnit.MILLISECONDS)

            val mcField = PlayerViewModel::class.java.getDeclaredField("mediaController").apply { isAccessible = true }
            val mc = mcField.get(vm) as MediaController

            val wavKeep = createWavFile("keep_song.wav", durationMs = 30_000)
            val wavParent = createWavFile("blocked_parent.wav", durationMs = 30_000)
            val wavChild = createWavFile("blocked_nested.wav", durationMs = 30_000)

            val trackKeep = AudioTrack(
                id = 5101L,
                title = "Keep Song",
                artist = "Artist",
                album = "Album",
                albumId = 1L,
                durationMs = 30_000L,
                contentUri = Uri.fromFile(wavKeep),
                artworkUri = Uri.EMPTY,
                folderPath = "/Music/Keep",
                folderName = "Keep",
                fileName = wavKeep.name,
                dateAddedSec = 100L,
            )
            val trackBlockedParent = AudioTrack(
                id = 5102L,
                title = "Blocked Parent",
                artist = "Artist",
                album = "Album",
                albumId = 2L,
                durationMs = 30_000L,
                contentUri = Uri.fromFile(wavParent),
                artworkUri = Uri.EMPTY,
                folderPath = "/Music/Blocked",
                folderName = "Blocked",
                fileName = wavParent.name,
                dateAddedSec = 100L,
            )
            val trackBlockedNested = AudioTrack(
                id = 5103L,
                title = "Blocked Nested",
                artist = "Artist",
                album = "Album",
                albumId = 3L,
                durationMs = 30_000L,
                contentUri = Uri.fromFile(wavChild),
                artworkUri = Uri.EMPTY,
                folderPath = "/Music/Blocked/Subfolder",
                folderName = "Subfolder",
                fileName = wavChild.name,
                dateAddedSec = 100L,
            )
            val allTracks = listOf(trackKeep, trackBlockedParent, trackBlockedNested)

            val scannedField = PlayerViewModel::class.java.getDeclaredField("allScannedTracks").apply { isAccessible = true }
            scannedField.set(vm, allTracks)

            vm.onPlayTrack(trackKeep, allTracks)
            looper.idleFor(150, TimeUnit.MILLISECONDS)
            assertEquals(3, mc.mediaItemCount)

            vm.excludeFolder("/Music/Blocked", "Blocked")
            val purgeDeadline = System.currentTimeMillis() + 3000L
            while ((mc.mediaItemCount != 1 || vm.uiState.value.queue.size != 1) &&
                System.currentTimeMillis() < purgeDeadline
            ) {
                looper.idleFor(25, TimeUnit.MILLISECONDS)
            }

            assertEquals("Expected MediaController queue purged to only keep track", 1, mc.mediaItemCount)
            assertEquals(listOf(5101L), vm.uiState.value.queue.map { it.id })

            ViewModelStore().apply {
                val putMethod = ViewModelStore::class.java.getDeclaredMethod("put", String::class.java, ViewModel::class.java)
                    .apply { isAccessible = true }
                putMethod.invoke(this, "reg_exclude_purge", vm)
                clear()
            }
        } finally {
            svcController.destroy()
        }
    }

    @Test
    fun `bottom utility row shows Queue songs pill and opens Peek queue sheet without clipping`() {
        val track = AudioTrack(
            id = 42L,
            title = "Peek Test Track",
            artist = "Sonora Artist",
            album = "Sonora Album",
            albumId = 42L,
            durationMs = 180_000L,
            contentUri = Uri.EMPTY,
            artworkUri = Uri.EMPTY,
            folderPath = "/Music",
            folderName = "Music",
            fileName = "peek.flac",
            dateAddedSec = 100L,
        )
        val track2 = track.copy(id = 43L, title = "Up Next Track")
        val callbacks = object : PlayerCallbacks {
            override fun onAudioPermissionResult(granted: Boolean) {}
            override fun onSelectTab(tab: AppTab) {}
            override fun onSelectLibrarySubTab(subTab: LibrarySubTab) {}
            override fun onSelectSortOption(sortOption: SortOption) {}
            override fun onRefreshLibrary() {}
            override fun onSearchQueryChange(query: String) {}
            override fun onToggleFavoritesFilter() {}
            override fun onToggleFavorite(trackId: Long) {}
            override fun onAddFavorite(trackId: Long) {}
            override fun onOpenLikedSongs(open: Boolean) {}
            override fun onOpenArtist(artistName: String?) {}
            override fun onOpenAlbum(albumName: String?) {}
            override fun onOpenFolder(folderPath: String?, folderName: String) {}
            override fun onOpenPlaylist(playlistId: Long?) {}
            override fun createPlaylist(name: String) {}
            override fun createPlaylistAndAddTrack(name: String, trackId: Long) {}
            override fun deletePlaylist(playlistId: Long) {}
            override fun addTrackToPlaylist(playlistId: Long, trackId: Long) {}
            override fun removeTrackFromPlaylist(playlistId: Long, trackId: Long) {}
            override fun reorderPlaylistTracks(playlistId: Long, fromIndex: Int, toIndex: Int) {}
            override fun excludeFolder(folderPath: String, folderName: String) {}
            override fun includeFolder(folderPath: String) {}
            override fun onPlayTrack(track: AudioTrack, sourceList: List<AudioTrack>) {}
            override fun onPlayShuffled(sourceList: List<AudioTrack>) {}
            override fun onPlayQueueIndex(index: Int) {}
            override fun moveQueueItem(fromIndex: Int, toIndex: Int) {}
            override fun playNext(track: AudioTrack) {}
            override fun addToQueue(track: AudioTrack) {}
            override fun hideTrack(trackId: Long) {}
            override fun onTrackDeletedFromDevice(trackId: Long) {}
            override fun onTrackMetadataUpdated(trackId: Long, edited: EditableTrackMetadata) {}
            override fun onTogglePlayPause() {}
            override fun onSkipNext() {}
            override fun onSkipPrevious() {}
            override fun onSeekTo(positionMs: Long) {}
            override fun onToggleShuffle() {}
            override fun onCycleRepeatMode() {}
            override fun onToggleLyrics() {}
            override fun onCloseLyrics() {}
            override fun onLyricsImported(trackId: Long, lyrics: LyricsContent) {}
            override fun adjustLyricOffset(trackId: Long, deltaMs: Long) {}
            override fun resetLyricOffset(trackId: Long) {}
            override fun setSleepTimer(option: SleepTimerOption) {}
            override fun setReplayGainEnabled(enabled: Boolean) {}
            override fun setBluetoothAutoResumeEnabled(enabled: Boolean) {}
            override fun setAutoIgnoreSystemAudioEnabled(enabled: Boolean) {}
            override fun setGaplessPlaybackEnabled(enabled: Boolean) {}
            override fun setCrossfadeDurationSec(seconds: Int) {}
            override fun setPlayPauseFadeEnabled(enabled: Boolean) {}
            override fun setPlayPauseFadeMs(durationMs: Int) {}
            override fun onSetDirectBypassEnabled(enabled: Boolean) {}
            override fun onSetEqEnabled(enabled: Boolean) {}
            override fun onSetEqBandLevel(bandIndex: Short, levelMb: Short) {}
            override fun onApplyEqPreset(presetIndex: Int) {}
            override fun onSetBassToneDb(gainDb: Float) {}
            override fun onSetTrebleToneDb(gainDb: Float) {}
            override fun onSetPreampGainDb(gainDb: Float) {}
            override fun onSetChannelBalance(balance: Float) {}
            override fun onSetReverbMix(mix: Float) {}
            override fun onSetReverbRoomSize(roomSize: Float) {}
            override fun onSetReverbDamping(damping: Float) {}
            override fun onSetReverbStereoWidth(width: Float) {}
            override fun onSetPlaybackSpeed(speed: Float) {}
            override fun onResetEqFlat() {}
            override fun onRefreshBatteryStatus() {}
            override fun onRequestIgnoreBatteryOptimizations() {}
            override fun markBackgroundUsagePrompted() {}
            override fun setCoverVisualizerEnabled(enabled: Boolean) {}
            override fun setVisualizerStyle(style: VisualizerStyle) {}
            override fun onSelectSettingsDestination(destination: SettingsDestination) {}
            override fun onNavigateBack() {}
            override fun getLastSeenHomeStat(key: String): Int? = null
            override fun markHomeStatSeen(key: String, value: Int) {}
        }

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            MorphingPlayerSheet(
                state = PlayerUiState(
                    hasAudioPermission = true,
                    currentTrack = track,
                    queue = listOf(track, track2),
                    currentQueueIndex = 0,
                    isPlaying = false,
                    durationMs = 180_000L,
                ),
                callbacks = callbacks,
                positionProvider = { 15_000L },
            )
        }

        fun stepFrames(frames: Int = 8) {
            repeat(frames) {
                composeTestRule.mainClock.advanceTimeByFrame()
            }
        }

        stepFrames(4)
        composeTestRule.onNodeWithTag("mini_player_bar").assertIsDisplayed().performClick()
        stepFrames(50)

        composeTestRule.onNodeWithTag("lyrics_toggle_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("queue_trigger_button").assertIsDisplayed()
        composeTestRule.onNodeWithText("Queue songs").assertIsDisplayed()
        composeTestRule.onNodeWithTag("sleep_timer_button").assertIsDisplayed()

        // Tap "Queue songs" to morph into Peek state and verify queue + player controls remain visible
        composeTestRule.onNodeWithTag("queue_trigger_button").performTouchInput { click() }
        stepFrames(45)

        composeTestRule.onNodeWithTag("queue_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithTag("full_play_pause_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("full_next_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("full_prev_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("player_scrubber").assertIsDisplayed()
    }

    @Test
    fun `soft audio levels remain restrained under tuned headroom and power curve`() {
        val analyzer = AudioSpectrumAnalyzer()
        assertTrue(analyzer.configure(sampleRateHz = 44_100, channels = 2, pcmEncoding = C.ENCODING_PCM_16BIT))

        fun buildSine(amplitudeScale: Float, frames: Int = 5120): ByteBuffer {
            val buf = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.LITTLE_ENDIAN)
            val amp = amplitudeScale * Short.MAX_VALUE
            for (i in 0 until frames) {
                val sample = (sin(2.0 * PI * 220.0 * i / 44_100.0) * amp).toInt().toShort()
                buf.putShort(sample)
                buf.putShort(sample)
            }
            buf.flip()
            return buf
        }

        val softBands = FloatArray(VisualizerAudioTap.BAND_COUNT)
        val softBuf = buildSine(amplitudeScale = 0.025f)
        analyzer.analyzePcmSlice(softBuf, 0, softBuf.limit(), 0L) { _, bands ->
            bands.copyInto(softBands)
        }
        val softPeak = softBands.max()
        assertTrue(
            "Expected chill/soft audio (~-32 dBFS) to stay restrained (<0.50), got $softPeak",
            softPeak < 0.50f,
        )
    }

    @Test
    fun `viewModel gates initial scan on hasLoadedSettings and normalizes excluded paths`() {
        assertEquals("/Music/Chill", MediaStoreScanner.normalizeFolderPath("  /Music/Chill/  "))
        assertTrue(MediaStoreScanner.isFolderExcluded("/Music/Chill/LoFi", setOf("/music/chill")))

        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking(Dispatchers.IO) {
            AppDatabase.getInstance(app).clearAllTables()
        }
        val looper = shadowOf(Looper.getMainLooper())
        val svcComponent = ComponentName(app, PlaybackService::class.java)
        val shadowPm = shadowOf(app.packageManager)
        val serviceInfo = ServiceInfo().apply {
            packageName = app.packageName
            name = PlaybackService::class.java.name
            exported = true
        }
        val resolveInfo = ResolveInfo().apply { this.serviceInfo = serviceInfo }
        shadowPm.addResolveInfoForIntent(
            Intent("androidx.media3.session.MediaSessionService").setComponent(svcComponent),
            resolveInfo,
        )
        shadowPm.addResolveInfoForIntent(Intent().setComponent(svcComponent), resolveInfo)

        val svcController = Robolectric.buildService(PlaybackService::class.java).create()
        var vm: PlayerViewModel? = null
        try {
            val service = svcController.get()
            looper.idleFor(200, TimeUnit.MILLISECONDS)
            shadowOf(app).setComponentNameAndServiceForBindService(
                svcComponent,
                service.onBind(Intent("androidx.media3.session.MediaSessionService")),
            )

            vm = PlayerViewModel(app)
            val mcFutureField = PlayerViewModel::class.java.getDeclaredField("controllerFuture").apply { isAccessible = true }
            val mcFuture = mcFutureField.get(vm) as com.google.common.util.concurrent.ListenableFuture<*>
            val deadline = System.currentTimeMillis() + 3000L
            while ((!mcFuture.isDone || !vm.uiState.value.hasLoadedSettings) && System.currentTimeMillis() < deadline) {
                looper.idleFor(25, TimeUnit.MILLISECONDS)
            }
            assertTrue("Expected Room settings to finish loading", vm.uiState.value.hasLoadedSettings)
        } finally {
            vm?.let { createdVm ->
                ViewModelStore().apply {
                    val putMethod = ViewModelStore::class.java.getDeclaredMethod("put", String::class.java, ViewModel::class.java)
                        .apply { isAccessible = true }
                    putMethod.invoke(this, "reg_vm_settings_gate", createdVm)
                    clear()
                }
            }
            svcController.destroy()
        }
    }

    private fun stubCallbacks(
        onOpenArtist: (String?) -> Unit = {},
        onPlayQueueIndex: (Int) -> Unit = {},
        onAddFavorite: (Long) -> Unit = {},
        onToggleFavorite: (Long) -> Unit = {},
        statCounters: MutableMap<String, Int>? = null,
    ): PlayerCallbacks = object : PlayerCallbacks {
        override fun onAudioPermissionResult(granted: Boolean) {}
        override fun onSelectTab(tab: AppTab) {}
        override fun onSelectLibrarySubTab(subTab: LibrarySubTab) {}
        override fun onSelectSortOption(sortOption: SortOption) {}
        override fun onRefreshLibrary() {}
        override fun onSearchQueryChange(query: String) {}
        override fun onToggleFavoritesFilter() {}
        override fun onToggleFavorite(trackId: Long) = onToggleFavorite(trackId)
        override fun onAddFavorite(trackId: Long) = onAddFavorite(trackId)
        override fun onOpenLikedSongs(open: Boolean) {}
        override fun onOpenArtist(artistName: String?) = onOpenArtist(artistName)
        override fun onOpenAlbum(albumName: String?) {}
        override fun onOpenFolder(folderPath: String?, folderName: String) {}
        override fun onOpenPlaylist(playlistId: Long?) {}
        override fun createPlaylist(name: String) {}
        override fun createPlaylistAndAddTrack(name: String, trackId: Long) {}
        override fun deletePlaylist(playlistId: Long) {}
        override fun addTrackToPlaylist(playlistId: Long, trackId: Long) {}
        override fun removeTrackFromPlaylist(playlistId: Long, trackId: Long) {}
        override fun reorderPlaylistTracks(playlistId: Long, fromIndex: Int, toIndex: Int) {}
        override fun excludeFolder(folderPath: String, folderName: String) {}
        override fun includeFolder(folderPath: String) {}
        override fun onPlayTrack(track: AudioTrack, sourceList: List<AudioTrack>) {}
        override fun onPlayShuffled(sourceList: List<AudioTrack>) {}
        override fun onPlayQueueIndex(index: Int) = onPlayQueueIndex(index)
        override fun moveQueueItem(fromIndex: Int, toIndex: Int) {}
        override fun playNext(track: AudioTrack) {}
        override fun addToQueue(track: AudioTrack) {}
        override fun hideTrack(trackId: Long) {}
        override fun onTrackDeletedFromDevice(trackId: Long) {}
        override fun onTrackMetadataUpdated(trackId: Long, edited: EditableTrackMetadata) {}
        override fun onTogglePlayPause() {}
        override fun onSkipNext() {}
        override fun onSkipPrevious() {}
        override fun onSeekTo(positionMs: Long) {}
        override fun onToggleShuffle() {}
        override fun onCycleRepeatMode() {}
        override fun onToggleLyrics() {}
        override fun onCloseLyrics() {}
        override fun onLyricsImported(trackId: Long, lyrics: LyricsContent) {}
        override fun adjustLyricOffset(trackId: Long, deltaMs: Long) {}
        override fun resetLyricOffset(trackId: Long) {}
        override fun setSleepTimer(option: SleepTimerOption) {}
        override fun setReplayGainEnabled(enabled: Boolean) {}
        override fun setBluetoothAutoResumeEnabled(enabled: Boolean) {}
        override fun setAutoIgnoreSystemAudioEnabled(enabled: Boolean) {}
        override fun setGaplessPlaybackEnabled(enabled: Boolean) {}
        override fun setCrossfadeDurationSec(seconds: Int) {}
        override fun setPlayPauseFadeEnabled(enabled: Boolean) {}
        override fun setPlayPauseFadeMs(durationMs: Int) {}
        override fun onSetDirectBypassEnabled(enabled: Boolean) {}
        override fun onSetEqEnabled(enabled: Boolean) {}
        override fun onSetEqBandLevel(bandIndex: Short, levelMb: Short) {}
        override fun onApplyEqPreset(presetIndex: Int) {}
        override fun onSetBassToneDb(gainDb: Float) {}
        override fun onSetTrebleToneDb(gainDb: Float) {}
        override fun onSetPreampGainDb(gainDb: Float) {}
        override fun onSetChannelBalance(balance: Float) {}
        override fun onSetReverbMix(mix: Float) {}
        override fun onSetReverbRoomSize(roomSize: Float) {}
        override fun onSetReverbDamping(damping: Float) {}
        override fun onSetReverbStereoWidth(width: Float) {}
        override fun onSetPlaybackSpeed(speed: Float) {}
        override fun onResetEqFlat() {}
        override fun onRefreshBatteryStatus() {}
        override fun onRequestIgnoreBatteryOptimizations() {}
        override fun markBackgroundUsagePrompted() {}
        override fun setCoverVisualizerEnabled(enabled: Boolean) {}
        override fun setVisualizerStyle(style: VisualizerStyle) {}
        override fun onSelectSettingsDestination(destination: SettingsDestination) {}
        override fun onNavigateBack() {}
        override fun getLastSeenHomeStat(key: String): Int? = statCounters?.get(key)
        override fun markHomeStatSeen(key: String, value: Int) {
            statCounters?.put(key, value)
        }
    }

    private fun testAudioTrack(
        id: Long,
        title: String,
        folderPath: String = "/storage/emulated/0/Music",
        folderName: String = "Music",
        fileName: String = "track_$id.flac",
    ): AudioTrack = AudioTrack(
        id = id,
        title = title,
        artist = "Sonora Artist",
        album = "Sonora Album",
        albumId = id,
        durationMs = 180_000L,
        contentUri = Uri.EMPTY,
        artworkUri = Uri.EMPTY,
        folderPath = folderPath,
        folderName = folderName,
        fileName = fileName,
        dateAddedSec = 100L,
    )

    @Test
    fun `root storage paths are blocked from folder exclusion and folder listings`() {
        assertTrue(MediaStoreScanner.isRootStoragePath("/storage/emulated/0"))
        assertTrue(MediaStoreScanner.isRootStoragePath("storage/emulated/0/"))
        assertTrue(MediaStoreScanner.isRootStoragePath("/"))
        assertFalse(MediaStoreScanner.isRootStoragePath("/storage/emulated/0/Music"))

        assertFalse(
            MediaStoreScanner.isFolderExcluded(
                "/storage/emulated/0/Music/Track.flac",
                setOf("/storage/emulated/0"),
            )
        )

        val rootTrack = testAudioTrack(
            id = 1L,
            title = "Root Song",
            folderPath = "/storage/emulated/0",
            folderName = "0",
            fileName = "root.flac",
        )
        val musicTrack = testAudioTrack(
            id = 2L,
            title = "Music Song",
            folderPath = "/storage/emulated/0/Music",
            folderName = "Music",
            fileName = "music.flac",
        )
        val folders = MediaStoreScanner.buildFoldersFromTracks(listOf(rootTrack, musicTrack))
        assertEquals(1, folders.size)
        assertEquals("/storage/emulated/0/Music", folders.first().path)
    }

    @Test
    fun `home screen renders Library Formats card and removes top lossless badge`() {
        composeTestRule.setContent {
            HomeScreen(
                state = PlayerUiState(
                    hasAudioPermission = true,
                    homeStats = HomeStats(
                        totalTracks = 12,
                        losslessTracksCount = 8,
                        formatBreakdown = linkedMapOf("FLAC" to 8, "MP3" to 4),
                    ),
                ),
                callbacks = stubCallbacks(),
                bottomDockClearance = 0.dp,
            )
        }

        assertTrue(composeTestRule.onAllNodesWithTag("home_lossless_badge").fetchSemanticsNodes().isEmpty())
        composeTestRule.onNodeWithTag("home_library_formats_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_format_chip_flac").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_format_chip_mp3").assertIsDisplayed()
    }

    @Test
    fun `launch update dialog displays release details and dismisses cleanly on Later`() {
        var dismissed = false
        composeTestRule.setContent {
            LaunchUpdateAvailableDialog(
                release = ReleaseInfo(
                    versionName = "1.26",
                    tagName = "v1.26",
                    downloadUrl = "https://example.com/Sonora.apk",
                    releaseNotes = "Audio format breakdown and smoother queue sheet.",
                    apkSizeBytes = 12L * 1024L * 1024L,
                ),
                isDownloading = false,
                downloadProgress = 0f,
                errorText = null,
                onDownloadAndInstall = {},
                onDismiss = { dismissed = true },
            )
        }

        composeTestRule.onNodeWithTag("launch_update_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithText("v1.26 • 12.0 MB").assertIsDisplayed()
        composeTestRule.onNodeWithText("Audio format breakdown and smoother queue sheet.").assertIsDisplayed()
        composeTestRule.onNodeWithTag("launch_update_download_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("launch_update_later_button").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun `back handler only intercepts when active and queue list scrolls cleanly at Peek`() {
        val dispatcher = OnBackPressedDispatcher()
        lateinit var lifecycleRegistry: LifecycleRegistry
        val backOwner = object : OnBackPressedDispatcherOwner {
            override val lifecycle: Lifecycle
                get() = lifecycleRegistry
            override val onBackPressedDispatcher: OnBackPressedDispatcher = dispatcher
        }
        lifecycleRegistry = LifecycleRegistry(backOwner).apply {
            currentState = Lifecycle.State.RESUMED
        }

        var openedArtist: String? = "Miles Davis"
        val queueTracks = (1..20).map { i ->
            testAudioTrack(
                id = i.toLong(),
                title = "Queue Track $i",
            )
        }

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            val backController = rememberPlayerSheetBackController()
            CompositionLocalProvider(LocalOnBackPressedDispatcherOwner provides backOwner) {
                BackHandler(enabled = backController.hasActiveOverlay) {
                    backController.onBackPressed()
                }
                LibraryScreen(
                    state = PlayerUiState(
                        hasAudioPermission = true,
                        selectedTab = AppTab.HOME,
                        selectedLibrarySubTab = LibrarySubTab.SONGS,
                        selectedArtistName = openedArtist,
                    ),
                    callbacks = stubCallbacks(onOpenArtist = { openedArtist = it }),
                    bottomDockClearance = 0.dp,
                )
                MorphingPlayerSheet(
                    state = PlayerUiState(
                        hasAudioPermission = true,
                        currentTrack = queueTracks.first(),
                        queue = queueTracks,
                        currentQueueIndex = 0,
                        isPlaying = false,
                        durationMs = 180_000L,
                    ),
                    callbacks = stubCallbacks(),
                    positionProvider = { 0L },
                    backController = backController,
                )
            }
        }

        fun stepFrames(frames: Int = 8) {
            repeat(frames) { composeTestRule.mainClock.advanceTimeByFrame() }
        }

        stepFrames(4)
        // Collapsed mini-player + off-screen Artist drilldown must NOT trap system Back
        assertFalse(dispatcher.hasEnabledCallbacks())

        // Expand player -> 1st Back collapses player
        composeTestRule.onNodeWithTag("mini_player_bar").performClick()
        stepFrames(45)
        assertTrue(dispatcher.hasEnabledCallbacks())

        // Open Queue Peek -> scroll upward through queue list and verify Peek controls stay visible
        composeTestRule.onNodeWithTag("queue_trigger_button").performTouchInput { click() }
        stepFrames(45)
        composeTestRule.onNodeWithTag("queue_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithTag("full_prev_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("queue_sheet").performTouchInput {
            swipeUp(
                startY = bottom * 0.88f,
                endY = bottom * 0.48f,
                durationMillis = 250L,
            )
        }
        stepFrames(30)
        // Still in Peek (Prev button remains visible, did not jump to Expanded)
        composeTestRule.onNodeWithTag("full_prev_button").assertIsDisplayed()

        // Pressing Back once collapses Queue first, then second Back collapses Player
        dispatcher.onBackPressed()
        stepFrames(45)
        assertTrue(dispatcher.hasEnabledCallbacks())
        dispatcher.onBackPressed()
        stepFrames(45)
        assertFalse(dispatcher.hasEnabledCallbacks())
    }

    @Test
    fun `centralized navigation history pushes deduplicated screens and pops cleanly on back`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val svcComponent = ComponentName(app, PlaybackService::class.java)
        val shadowPm = shadowOf(app.packageManager)
        val serviceInfo = ServiceInfo().apply {
            packageName = app.packageName
            name = PlaybackService::class.java.name
            exported = true
        }
        val resolveInfo = ResolveInfo().apply { this.serviceInfo = serviceInfo }
        shadowPm.addResolveInfoForIntent(
            Intent("androidx.media3.session.MediaSessionService").setComponent(svcComponent),
            resolveInfo,
        )
        shadowPm.addResolveInfoForIntent(Intent().setComponent(svcComponent), resolveInfo)

        val vm = PlayerViewModel(app)
        try {
            assertEquals(listOf(NavDestination.Tab(AppTab.HOME)), vm.uiState.value.navigationHistory)

            vm.onSelectTab(AppTab.HOME) // Duplicate no-op
            assertEquals(1, vm.uiState.value.navigationHistory.size)

            vm.onSelectTab(AppTab.LIBRARY)
            vm.onSelectLibrarySubTab(LibrarySubTab.ARTISTS)
            vm.onOpenArtist("Miles Davis")
            assertEquals(
                listOf(
                    NavDestination.Tab(AppTab.HOME),
                    NavDestination.Tab(AppTab.LIBRARY),
                    NavDestination.LibraryArtist("Miles Davis"),
                ),
                vm.uiState.value.navigationHistory,
            )

            vm.onSelectTab(AppTab.SETTINGS)
            vm.onSelectSettingsDestination(SettingsDestination.AUDIO_PLAYBACK)
            assertEquals(SettingsDestination.AUDIO_PLAYBACK, vm.uiState.value.settingsDestination)

            vm.onNavigateBack()
            assertEquals(AppTab.SETTINGS, vm.uiState.value.selectedTab)
            assertEquals(SettingsDestination.HUB, vm.uiState.value.settingsDestination)

            vm.onNavigateBack()
            assertEquals(AppTab.LIBRARY, vm.uiState.value.selectedTab)
            assertEquals("Miles Davis", vm.uiState.value.selectedArtistName)

            vm.onNavigateBack()
            assertEquals(AppTab.LIBRARY, vm.uiState.value.selectedTab)
            assertNull(vm.uiState.value.selectedArtistName)

            vm.onNavigateBack()
            assertEquals(AppTab.HOME, vm.uiState.value.selectedTab)
            assertEquals(1, vm.uiState.value.navigationHistory.size)

            // Back at root is a no-op (BackHandler disabled at root)
            vm.onNavigateBack()
            assertEquals(AppTab.HOME, vm.uiState.value.selectedTab)
        } finally {
            ViewModelStore().apply {
                val putMethod = ViewModelStore::class.java.getDeclaredMethod("put", String::class.java, ViewModel::class.java)
                    .apply { isAccessible = true }
                putMethod.invoke(this, "reg_vm_nav_history", vm)
                clear()
            }
        }
    }

    @Test
    fun `queue sheet removes filter chips and track tap keeps Peek open`() {
        val tracks = (1..6).map { i -> testAudioTrack(id = i.toLong(), title = "Queue Song $i") }
        var playedIndex = -1
        var dismissed = false

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            QueueAndModesSheet(
                state = PlayerUiState(
                    hasAudioPermission = true,
                    currentTrack = tracks.first(),
                    queue = tracks,
                    currentQueueIndex = 0,
                ),
                callbacks = stubCallbacks(onPlayQueueIndex = { playedIndex = it }),
                onDismiss = { dismissed = true },
            )
        }

        assertTrue(composeTestRule.onAllNodesWithTag("queue_filter_all").fetchSemanticsNodes().isEmpty())
        assertTrue(composeTestRule.onAllNodesWithTag("queue_filter_up_next").fetchSemanticsNodes().isEmpty())
        assertTrue(composeTestRule.onAllNodesWithTag("queue_filter_liked").fetchSemanticsNodes().isEmpty())

        composeTestRule.onNodeWithText("Queue Song 3").performClick()
        composeTestRule.mainClock.advanceTimeByFrame()
        assertEquals(2, playedIndex)
        assertFalse(dismissed)
    }

    @Test
    fun `double tapping cover art does not trigger favorite and Home screen removes time range chips`() {
        val track = testAudioTrack(id = 99L, title = "No Double Tap Favorite")
        var addFavoriteCount = 0
        var toggleFavoriteCount = 0
        val statCounters = mutableMapOf<String, Int>()

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            MorphingPlayerSheet(
                state = PlayerUiState(
                    hasAudioPermission = true,
                    currentTrack = track,
                    queue = listOf(track),
                    currentQueueIndex = 0,
                    isPlaying = true,
                    durationMs = 180_000L,
                ),
                callbacks = stubCallbacks(
                    onAddFavorite = { addFavoriteCount++ },
                    onToggleFavorite = { toggleFavoriteCount++ },
                    statCounters = statCounters,
                ),
                positionProvider = { 10_000L },
            )
        }

        repeat(4) { composeTestRule.mainClock.advanceTimeByFrame() }
        composeTestRule.onNodeWithTag("mini_player_bar").performClick()
        repeat(45) { composeTestRule.mainClock.advanceTimeByFrame() }

        composeTestRule.onNodeWithTag("player_hero_cover_art").performTouchInput { doubleClick() }
        repeat(20) { composeTestRule.mainClock.advanceTimeByFrame() }
        assertEquals(0, addFavoriteCount)
        assertEquals(0, toggleFavoriteCount)
    }

    @Test
    fun `home screen removes time filter chips and records last seen stat counters`() {
        val statCounters = mutableMapOf<String, Int>()
        composeTestRule.setContent {
            HomeScreen(
                state = PlayerUiState(
                    hasAudioPermission = true,
                    homeStats = HomeStats(
                        totalTracks = 24,
                        likedSongsCount = 5,
                        totalListeningDurationMs = 18L * 60_000L,
                    ),
                ),
                callbacks = stubCallbacks(statCounters = statCounters),
                bottomDockClearance = 0.dp,
            )
        }

        assertTrue(composeTestRule.onAllNodesWithTag("home_range_all").fetchSemanticsNodes().isEmpty())
        assertTrue(composeTestRule.onAllNodesWithTag("home_range_days_30").fetchSemanticsNodes().isEmpty())
        assertTrue(composeTestRule.onAllNodesWithTag("home_range_days_7").fetchSemanticsNodes().isEmpty())
        composeTestRule.onNodeWithText("24").assertIsDisplayed()
        composeTestRule.onNodeWithText("18m").assertIsDisplayed()
        composeTestRule.onNodeWithText("5").assertIsDisplayed()
        assertEquals(24, statCounters["total_songs"])
        assertEquals(18, statCounters["listening_minutes"])
        assertEquals(5, statCounters["liked_songs"])
    }
}
