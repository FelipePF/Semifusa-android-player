package io.github.felipepf.semifusa.audio

import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes as AndroidAudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.KeyEvent
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import io.github.felipepf.semifusa.AppContextHolder
import io.github.felipepf.semifusa.data.Library
import io.github.felipepf.semifusa.data.ListeningStatsManager
import io.github.felipepf.semifusa.data.Song
import io.github.felipepf.semifusa.data.SongKey
import io.github.felipepf.semifusa.data.SongQueue
import io.github.felipepf.semifusa.utils.HeadsetButtonAction
import io.github.felipepf.semifusa.utils.HeadsetConnectAction
import io.github.felipepf.semifusa.utils.HeadsetDisconnectAction
import io.github.felipepf.semifusa.utils.Preferences
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlin.io.path.exists
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.ZERO
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private val logger = KotlinLogging.logger {}

sealed interface Position {
    data object Current : Position
    data object Beginning : Position
    data class Specific(val time: Duration) : Position
}

private sealed interface PlayerCommand {
    class TransformQueue(
        val transformation: (SongQueue?) -> Pair<SongQueue?, Position>,
    ) : PlayerCommand

    data object Play : PlayerCommand
    data object Pause : PlayerCommand
    data object SeekingStart : PlayerCommand
    data object SeekDone : PlayerCommand
    data object EnterLowLatencyMode : PlayerCommand
    data object ExitLowLatencyMode : PlayerCommand
    data class WarmUp(val randomSong: Song) : PlayerCommand
    class SetLevel(val level: Float) : PlayerCommand
    data object TrackFinished : PlayerCommand
    data class GapFinished(val nextQueue: SongQueue) : PlayerCommand
    data object FlushStats : PlayerCommand
    data class HeadsetDisconnected(val wasBluetooth: Boolean) : PlayerCommand
    data class HeadsetConnected(val isBluetooth: Boolean) : PlayerCommand
    data class HeadsetAutoResume(val fadeIn: Boolean) : PlayerCommand
    data class CastModeChanged(val connected: Boolean, val positionMs: Long, val volume: Float? = null) : PlayerCommand
    data class SyncFromCast(val isPlaying: Boolean, val positionMs: Long, val volume: Float? = null) : PlayerCommand
}

class PlayerController(
    private val coroutineScope: CoroutineScope,
    @Suppress("UNUSED_PARAMETER") quit: () -> Unit,
    @Suppress("UNUSED_PARAMETER") raise: () -> Unit,
    musicLibrary: Flow<Library?>,
) {
    companion object {
        @Volatile
        var activeAudioSessionId: Int = 0
            private set
    }
    private val commandChannel: Channel<PlayerCommand> = Channel(Channel.UNLIMITED)
    private var gapJob: Job? = null
    private var fadeInJob: Job? = null
    private var transitionMonitorJob: Job? = null
    private var duckRampJob: Job? = null
    private var duckRestoreDebounceJob: Job? = null
    private var fadeFactor: Float = 1f
    private var duckFactor: Float = 1f
    private var focusDucked: Boolean = false
    private var isPermanentFocusLoss: Boolean = false
    private var otherPlaybackActive: Boolean = false
    private var hasLocalAudioFocus: Boolean = false
    private var audioFocusRequest: AudioFocusRequest? = null
    private var headsetTapCount: Int = 0
    private var lastMetadataSongKey: SongKey? = null
    private var headsetTapJob: Job? = null
    private var headsetReconnectJob: Job? = null
    private var pausedByHeadsetDisconnect: Boolean = false
    private var savedLevelBeforeDisconnectDrop: Float? = null
    private var savedLocalLevelBeforeCast: Float? = null
    private var lastDisconnectHandledWallMs: Long = 0L
    @Volatile
    private var lastMediaSessionPauseWallMs: Long = 0L
    private var lastNonZeroLevel: Float = 1f

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        coroutineScope.launch(Dispatchers.Main.immediate) {
            if (CastPlaybackManager.isConnected) {
                resetDuckingImmediate()
                return@launch
            }
            when (focusChange) {
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    focusDucked = true
                    isPermanentFocusLoss = false
                    updateSmartDuckingState()
                }
                AudioManager.AUDIOFOCUS_LOSS -> {
                    focusDucked = true
                    isPermanentFocusLoss = true
                    hasLocalAudioFocus = false
                    updateSmartDuckingState()
                }
                AudioManager.AUDIOFOCUS_GAIN,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK -> {
                    focusDucked = false
                    isPermanentFocusLoss = false
                    hasLocalAudioFocus = true
                    updateSmartDuckingState()
                }
            }
        }
    }

    private val audioPlaybackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
            coroutineScope.launch(Dispatchers.Main.immediate) {
                if (CastPlaybackManager.isConnected || observableState.pause || observableState.currentlyPlaying == null) {
                    otherPlaybackActive = false
                    if (CastPlaybackManager.isConnected) resetDuckingImmediate()
                    return@launch
                }
                val list = configs.orEmpty()
                var relevantMediaCount = 0
                var hasNonMusicInterrupt = false
                for (cfg in list) {
                    val attrs = try { cfg.audioAttributes } catch (_: Throwable) { null } ?: continue
                    when (attrs.usage) {
                        AndroidAudioAttributes.USAGE_UNKNOWN,
                        AndroidAudioAttributes.USAGE_ASSISTANCE_SONIFICATION -> Unit // ignore UI clicks
                        AndroidAudioAttributes.USAGE_VOICE_COMMUNICATION,
                        AndroidAudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING,
                        AndroidAudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE,
                        AndroidAudioAttributes.USAGE_ASSISTANT,
                        AndroidAudioAttributes.USAGE_ALARM,
                        AndroidAudioAttributes.USAGE_NOTIFICATION_RINGTONE -> {
                            hasNonMusicInterrupt = true
                            relevantMediaCount++
                        }
                        else -> {
                            relevantMediaCount++
                        }
                    }
                }
                // While Semifusa plays locally, our own ExoPlayer accounts for 1 USAGE_MEDIA entry.
                val anotherAppPlaying = hasNonMusicInterrupt || relevantMediaCount >= 2
                otherPlaybackActive = anotherAppPlaying
                if (!anotherAppPlaying && isPermanentFocusLoss) {
                    // Other app (e.g., YouTube / WhatsApp video) stopped playing: recover even if
                    // Android did not re-deliver AUDIOFOCUS_GAIN after a permanent focus loss.
                    focusDucked = false
                    isPermanentFocusLoss = false
                }
                updateSmartDuckingState()
            }
        }
    }

    private fun applyEffectiveLocalVolume(level: Float = observableState.level) {
        try {
            exoPlayer.volume = (level * fadeFactor * duckFactor).coerceIn(0f, 1f)
        } catch (_: Exception) {
        }
    }

    private fun requestLocalAudioFocus() {
        if (CastPlaybackManager.isConnected || hasLocalAudioFocus) return
        val am = AppContextHolder.appContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AndroidAudioAttributes.Builder()
                    .setUsage(AndroidAudioAttributes.USAGE_MEDIA)
                    .setContentType(AndroidAudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAcceptsDelayedFocusGain(true)
            .setWillPauseWhenDucked(false)
            .setOnAudioFocusChangeListener(audioFocusChangeListener, Handler(Looper.getMainLooper()))
            .build()
            .also { audioFocusRequest = it }
        try {
            val res = am.requestAudioFocus(req)
            hasLocalAudioFocus = (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        } catch (_: Throwable) {
        }
    }

    private fun abandonLocalAudioFocus() {
        val am = AppContextHolder.appContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val req = audioFocusRequest ?: return
        try {
            am.abandonAudioFocusRequest(req)
        } catch (_: Throwable) {
        }
        hasLocalAudioFocus = false
    }

    private fun resetDuckingImmediate() {
        duckRestoreDebounceJob?.cancel()
        duckRestoreDebounceJob = null
        duckRampJob?.cancel()
        duckRampJob = null
        focusDucked = false
        isPermanentFocusLoss = false
        otherPlaybackActive = false
        if (duckFactor != 1f) {
            duckFactor = 1f
            applyEffectiveLocalVolume()
        }
    }

    private fun updateSmartDuckingState() {
        if (CastPlaybackManager.isConnected) {
            resetDuckingImmediate()
            return
        }
        val shouldDuck = (focusDucked || otherPlaybackActive) && !observableState.pause && observableState.currentlyPlaying != null
        if (shouldDuck) {
            duckRestoreDebounceJob?.cancel()
            duckRestoreDebounceJob = null
            animateDuckFactor(target = 0.14f, durationMs = 200L)
        } else {
            if (duckFactor >= 0.999f && duckRampJob == null) return
            duckRestoreDebounceJob?.cancel()
            duckRestoreDebounceJob = coroutineScope.launch(Dispatchers.Main.immediate) {
                delay(450L)
                if (!CastPlaybackManager.isConnected && !focusDucked && !otherPlaybackActive) {
                    if (!observableState.pause && observableState.currentlyPlaying != null) {
                        requestLocalAudioFocus()
                    }
                    animateDuckFactor(target = 1f, durationMs = 550L)
                }
                duckRestoreDebounceJob = null
            }
        }
    }

    private fun animateDuckFactor(target: Float, durationMs: Long) {
        val clampedTarget = target.coerceIn(0.05f, 1f)
        if (kotlin.math.abs(duckFactor - clampedTarget) < 0.005f) {
            duckFactor = clampedTarget
            applyEffectiveLocalVolume()
            return
        }
        duckRampJob?.cancel()
        val startVal = duckFactor
        duckRampJob = coroutineScope.launch(Dispatchers.Main.immediate) {
            val startNs = System.nanoTime()
            val durNs = durationMs.coerceAtLeast(40L) * 1_000_000.0
            while (isActive) {
                val p = ((System.nanoTime() - startNs).coerceAtLeast(0L) / durNs).toFloat().coerceIn(0f, 1f)
                // Smooth ease-out curve
                val eased = 1f - (1f - p) * (1f - p)
                duckFactor = startVal + (clampedTarget - startVal) * eased
                applyEffectiveLocalVolume()
                if (p >= 1f) break
                delay(16L)
            }
            duckFactor = clampedTarget
            applyEffectiveLocalVolume()
            duckRampJob = null
        }
    }

    private fun syncLocalAudioFocusState(state: State) {
        val playingLocally = !CastPlaybackManager.isConnected && !state.pause && state.currentlyPlaying != null
        if (playingLocally) {
            requestLocalAudioFocus()
        } else {
            abandonLocalAudioFocus()
            if (CastPlaybackManager.isConnected) {
                resetDuckingImmediate()
            }
        }
    }

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                val wasBt = AudioOutputMonitor.lastKnownWasBluetooth()
                commandChannel.trySend(PlayerCommand.HeadsetDisconnected(wasBluetooth = wasBt))
            }
        }
    }

    private fun applySafeHeadsetSystemVolume(maxPercent: Int) {
        try {
            val am = AppContextHolder.appContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            if (maxVol <= 0) return
            val curVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val capVol = ((maxVol * maxPercent.coerceIn(20, 100)) / 100f).roundToInt().coerceIn(1, maxVol)
            if (curVol > capVol) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, capVol, 0)
            }
        } catch (_: Throwable) {
        }
    }
    private var statsSong: Song? = null
    private var statsPlayStartWallMs: Long = 0L
    private var statsSongAccumulatedMs: Long = 0L
    private var statsPlayCountedForSong: Boolean = false

    fun flushListeningStatsNow() {
        commandChannel.trySend(PlayerCommand.FlushStats)
    }

    private fun flushListeningStats(forceCountPlay: Boolean = false, keepSessionOpen: Boolean = false) {
        val song = statsSong
        val now = System.currentTimeMillis()
        val deltaMs = if (statsPlayStartWallMs > 0L) {
            (now - statsPlayStartWallMs).coerceIn(0L, 4L * 60L * 60L * 1000L)
        } else 0L
        if (song != null) {
            statsSongAccumulatedMs += deltaMs
            val thresholdMs = minOf(30_000L, (song.length.inWholeMilliseconds / 2L).coerceAtLeast(5_000L))
            val shouldCountPlay = !statsPlayCountedForSong && (forceCountPlay || statsSongAccumulatedMs >= thresholdMs)
            if (deltaMs >= 2000L || shouldCountPlay) {
                ListeningStatsManager.recordListening(song, deltaMs, shouldCountPlay, now)
                if (shouldCountPlay) {
                    statsPlayCountedForSong = true
                }
                if (keepSessionOpen) {
                    statsPlayStartWallMs = now
                }
            }
        }
        if (!keepSessionOpen) {
            statsPlayStartWallMs = 0L
        }
    }

    private fun syncListeningStatsState(
        prevSong: Song?,
        newSong: Song?,
        prevPause: Boolean,
        newPause: Boolean,
        trackFinished: Boolean,
        inGap: Boolean,
    ) {
        if (trackFinished && prevSong != null) {
            flushListeningStats(forceCountPlay = true, keepSessionOpen = false)
            statsSong = if (inGap || newSong == null) null else newSong
            statsSongAccumulatedMs = 0L
            statsPlayCountedForSong = false
            statsPlayStartWallMs = if (!inGap && newSong != null && !newPause) System.currentTimeMillis() else 0L
            return
        }
        if (prevSong?.uniqueKey != newSong?.uniqueKey) {
            flushListeningStats(forceCountPlay = false, keepSessionOpen = false)
            statsSong = newSong
            statsSongAccumulatedMs = 0L
            statsPlayCountedForSong = false
            statsPlayStartWallMs = if (newSong != null && !newPause) System.currentTimeMillis() else 0L
        } else if (prevPause != newPause) {
            if (newPause) {
                flushListeningStats(forceCountPlay = false, keepSessionOpen = false)
            } else if (newSong != null) {
                statsSong = newSong
                statsPlayStartWallMs = System.currentTimeMillis()
            }
        } else if (statsSong == null && newSong != null && !newPause && !inGap) {
            statsSong = newSong
            statsSongAccumulatedMs = 0L
            statsPlayCountedForSong = false
            statsPlayStartWallMs = System.currentTimeMillis()
        }
    }

    data class CurrentlyPlaying(
        val jobsScope: CoroutineScope,
        val queue: SongQueue,
        val decodedSongData: StateFlow<SongDecoder.DecodedSongData?>,
    )

    data class PositionState(
        val position: Duration,
        val informationAge: Instant = Clock.System.now(),
    )

    data class State(
        val currentlyPlaying: CurrentlyPlaying?,
        val position: PositionState,
        val pause: Boolean,
        val seeking: Boolean,
        val lowLatencyMode: Boolean,
        val level: Float,
    ) {
        companion object {
            val initial = State(
                currentlyPlaying = null,
                position = PositionState(ZERO),
                pause = true,
                seeking = false,
                lowLatencyMode = false,
                level = 1f,
            )
        }

        /**
         * Pure, lock-free position calculation safe to call on the UI thread without blocking.
         */
        fun calculateCurrentPosition(now: Instant): Duration {
            val actualPosition = position.position
            if (pause || currentlyPlaying == null) {
                return actualPosition
            }
            val songLength = currentlyPlaying.queue.currentSong.length
            val maxRemaining = (songLength - actualPosition).coerceAtLeast(ZERO)
            val elapsed = (now - position.informationAge)
                .coerceAtMost(maxRemaining)
                .coerceAtLeast(ZERO)
            return actualPosition + elapsed
        }

        fun queryPosition(player: ExoPlayer, now: Instant): Duration {
            try {
                val posMs = player.currentPosition
                if (posMs >= 0) {
                    return posMs.milliseconds
                }
            } catch (_: Exception) {
            }
            return calculateCurrentPosition(now)
        }
    }

    private var observableState by mutableStateOf(State.initial)
    val level by derivedStateOf { observableState.level }
    val queue by derivedStateOf { observableState.currentlyPlaying?.queue }
    val pause by derivedStateOf { observableState.pause }
    val position by derivedStateOf { observableState.position }

    private val parametricEqAudioProcessor = ParametricEqAudioProcessor().apply {
        isSpatialEnabled = Preferences.spatialAudioEnabled.get()
        spatialMode = SpatialAudioMode.fromId(Preferences.spatialAudioMode.get())
        spatialStrength = Preferences.spatialAudioStrength.get()
        isMonoEnabled = Preferences.monoAudio.get()
        ParametricEqManager.attachProcessor(this)
        AudioLabManager.attachProcessor(this)
    }

    private val exoPlayer: ExoPlayer by lazy {
        val ctx = AppContextHolder.appContext ?: throw IllegalStateException("AppContext is null")
        val renderersFactory = object : DefaultRenderersFactory(ctx) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(parametricEqAudioProcessor))
                    .build()
            }
        }
        ExoPlayer.Builder(ctx, renderersFactory)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                false
            )
            .setLooper(Looper.getMainLooper())
            .build().apply {
                activeAudioSessionId = audioSessionId
                addListener(object : Player.Listener {
                    override fun onAudioSessionIdChanged(audioSessionId: Int) {
                        activeAudioSessionId = audioSessionId
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED) {
                            commandChannel.trySend(PlayerCommand.TrackFinished)
                        }
                    }
                })
            }
    }

    private fun handleHeadsetPlayPauseTap() {
        headsetTapCount++
        headsetTapJob?.cancel()
        val doubleAction = Preferences.headsetDoubleTapAction.get()
        val tripleAction = Preferences.headsetTripleTapAction.get()
        val maxTaps = when {
            tripleAction != HeadsetButtonAction.NONE -> 3
            doubleAction != HeadsetButtonAction.NONE -> 2
            else -> 1
        }
        if (headsetTapCount >= maxTaps) {
            val count = headsetTapCount
            headsetTapCount = 0
            headsetTapJob = null
            dispatchHeadsetTapCount(count)
        } else {
            headsetTapJob = coroutineScope.launch(Dispatchers.Main.immediate) {
                delay(380L)
                val count = headsetTapCount
                headsetTapCount = 0
                headsetTapJob = null
                dispatchHeadsetTapCount(count)
            }
        }
    }

    private fun dispatchHeadsetTapCount(count: Int) {
        val action = when (count) {
            1 -> Preferences.headsetSingleTapAction.get()
            2 -> Preferences.headsetDoubleTapAction.get()
            else -> Preferences.headsetTripleTapAction.get()
        }
        executeHeadsetAction(action)
    }

    private fun executeHeadsetAction(action: HeadsetButtonAction) {
        when (action) {
            HeadsetButtonAction.PLAY_PAUSE -> {
                if (observableState.pause) {
                    commandChannel.trySend(PlayerCommand.Play)
                } else {
                    commandChannel.trySend(PlayerCommand.Pause)
                }
            }
            HeadsetButtonAction.NEXT_TRACK -> {
                commandChannel.trySend(PlayerCommand.TransformQueue { q -> q?.next() to Position.Beginning })
                commandChannel.trySend(PlayerCommand.Play)
            }
            HeadsetButtonAction.PREVIOUS_TRACK -> {
                commandChannel.trySend(PlayerCommand.TransformQueue { q -> q?.previous() to Position.Beginning })
                commandChannel.trySend(PlayerCommand.Play)
            }
            HeadsetButtonAction.RESTART_OR_PREVIOUS -> {
                val posMs = observableState.calculateCurrentPosition(Clock.System.now()).inWholeMilliseconds
                if (posMs <= 3000L) {
                    commandChannel.trySend(PlayerCommand.TransformQueue { q -> q?.previous() to Position.Beginning })
                } else {
                    commandChannel.trySend(PlayerCommand.TransformQueue { q -> q to Position.Beginning })
                }
                commandChannel.trySend(PlayerCommand.Play)
            }
            HeadsetButtonAction.SEEK_FORWARD_10S -> {
                val cur = observableState.calculateCurrentPosition(Clock.System.now())
                val maxLen = observableState.currentlyPlaying?.queue?.currentSong?.length ?: cur
                val target = (cur + 10.seconds).coerceAtMost(maxLen)
                commandChannel.trySend(PlayerCommand.TransformQueue { q -> q to Position.Specific(target) })
            }
            HeadsetButtonAction.SEEK_BACKWARD_10S -> {
                val cur = observableState.calculateCurrentPosition(Clock.System.now())
                val target = (cur - 10.seconds).coerceAtLeast(ZERO)
                commandChannel.trySend(PlayerCommand.TransformQueue { q -> q to Position.Specific(target) })
            }
            HeadsetButtonAction.TOGGLE_SHUFFLE -> {
                commandChannel.trySend(PlayerCommand.TransformQueue { q -> q?.toggleShuffle() to Position.Current })
            }
            HeadsetButtonAction.TOGGLE_REPEAT -> {
                commandChannel.trySend(PlayerCommand.TransformQueue { q -> q?.setRepeatMode(q.repeatMode.next) to Position.Current })
            }
            HeadsetButtonAction.MUTE_TOGGLE -> {
                val currentLevel = observableState.level
                if (currentLevel > 0f) {
                    lastNonZeroLevel = currentLevel
                    commandChannel.trySend(PlayerCommand.SetLevel(0f))
                } else {
                    commandChannel.trySend(PlayerCommand.SetLevel(lastNonZeroLevel.coerceIn(0.1f, 1f)))
                }
            }
            HeadsetButtonAction.NONE -> Unit
        }
    }

    private val mediaSession: MediaSession? = try {
        AppContextHolder.appContext?.let { ctx ->
            MediaSession(ctx, "SemifusaMediaSession").apply {
                setCallback(object : MediaSession.Callback() {
                    override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                        if (!Preferences.headsetCustomButtonsEnabled.get()) {
                            return super.onMediaButtonEvent(mediaButtonIntent)
                        }
                        if (Intent.ACTION_MEDIA_BUTTON != mediaButtonIntent.action) {
                            return super.onMediaButtonEvent(mediaButtonIntent)
                        }
                        val keyEvent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                        } ?: return super.onMediaButtonEvent(mediaButtonIntent)

                        val keyCode = keyEvent.keyCode
                        val isPlayPauseKey = keyCode == KeyEvent.KEYCODE_HEADSETHOOK ||
                            keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
                            keyCode == KeyEvent.KEYCODE_MEDIA_PLAY ||
                            keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE
                        val isNextKey = keyCode == KeyEvent.KEYCODE_MEDIA_NEXT
                        val isPrevKey = keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS

                        if (!isPlayPauseKey && !isNextKey && !isPrevKey) {
                            return super.onMediaButtonEvent(mediaButtonIntent)
                        }

                        if (keyEvent.action == KeyEvent.ACTION_DOWN && keyEvent.repeatCount == 0) {
                            when {
                                isPlayPauseKey -> handleHeadsetPlayPauseTap()
                                isNextKey -> executeHeadsetAction(Preferences.headsetNextButtonAction.get())
                                isPrevKey -> executeHeadsetAction(Preferences.headsetPrevButtonAction.get())
                            }
                        }
                        return true
                    }

                    override fun onPlay() {
                        commandChannel.trySend(PlayerCommand.Play)
                    }

                    override fun onPause() {
                        lastMediaSessionPauseWallMs = System.currentTimeMillis()
                        commandChannel.trySend(PlayerCommand.Pause)
                    }

                    override fun onSkipToNext() {
                        commandChannel.trySend(PlayerCommand.TransformQueue { q -> q?.next() to Position.Beginning })
                        commandChannel.trySend(PlayerCommand.Play)
                    }

                    override fun onSkipToPrevious() {
                        commandChannel.trySend(PlayerCommand.TransformQueue { q -> q?.previous() to Position.Beginning })
                        commandChannel.trySend(PlayerCommand.Play)
                    }

                    override fun onSeekTo(pos: Long) {
                        commandChannel.trySend(
                            PlayerCommand.TransformQueue { q -> q to Position.Specific(pos.milliseconds) }
                        )
                    }
                })
                isActive = true
            }
        }
    } catch (e: Exception) {
        logger.warn(e) { "Failed to create Android MediaSession" }
        null
    }

    fun position(now: Instant): Duration {
        return observableState.calculateCurrentPosition(now)
    }

    @Composable
    fun DecodedSongData(): androidx.compose.runtime.State<SongDecoder.DecodedSongData?> {
        val cpState = remember { derivedStateOf { observableState.currentlyPlaying } }
        val cp = cpState.value
        return if (cp != null) {
            cp.decodedSongData.collectAsState(null)
        } else {
            rememberUpdatedState(null)
        }
    }

    @Composable
    fun Position(enabled: Boolean = true, intervalMs: Long = 50L): androidx.compose.runtime.State<Duration> {
        return Position(enabled = enabled, intervalMs = intervalMs) { it }
    }

    @Composable
    fun <T> Position(
        enabled: Boolean = true,
        intervalMs: Long = 50L,
        transform: (Duration) -> T
    ): androidx.compose.runtime.State<T> {
        val ret = remember {
            mutableStateOf(
                transform(observableState.calculateCurrentPosition(Clock.System.now()))
            )
        }
        ObservePosition(enabled = enabled, intervalMs = intervalMs) {
            ret.value = transform(it)
        }
        return ret
    }

    @Composable
    fun ObservePosition(
        enabled: Boolean = true,
        intervalMs: Long = 50L,
        onPositionChange: (Duration) -> Unit,
    ) {
        val currentCallback by rememberUpdatedState(onPositionChange)
        val isPaused = pause
        val currentPositionState = position
        val currentPlaying by remember { derivedStateOf { observableState.currentlyPlaying } }

        LaunchedEffect(enabled, isPaused, currentPositionState, currentPlaying, intervalMs) {
            if (!enabled) return@LaunchedEffect
            currentCallback(observableState.calculateCurrentPosition(Clock.System.now()))
            if (!isPaused && currentPlaying != null) {
                while (isActive) {
                    delay(intervalMs.milliseconds)
                    currentCallback(observableState.calculateCurrentPosition(Clock.System.now()))
                }
            }
        }
    }

    suspend fun play() {
        commandChannel.send(PlayerCommand.Play)
    }

    suspend fun pause() {
        commandChannel.send(PlayerCommand.Pause)
    }

    suspend fun transformQueue(
        transformation: (SongQueue?) -> Pair<SongQueue?, Position>,
    ) {
        commandChannel.send(PlayerCommand.TransformQueue(transformation))
    }

    suspend fun startSeek() {
        commandChannel.send(PlayerCommand.EnterLowLatencyMode)
        commandChannel.send(PlayerCommand.SeekingStart)
    }

    suspend fun endSeek() {
        commandChannel.send(PlayerCommand.SeekDone)
        commandChannel.send(PlayerCommand.ExitLowLatencyMode)
    }

    suspend fun setLevel(level: Float) {
        commandChannel.send(PlayerCommand.SetLevel(level))
    }

    suspend fun enterLowLatencyMode() {
        commandChannel.send(PlayerCommand.EnterLowLatencyMode)
    }

    suspend fun exitLowLatencyMode() {
        commandChannel.send(PlayerCommand.ExitLowLatencyMode)
    }

    suspend fun warmUp(randomSong: Song) {
        commandChannel.send(PlayerCommand.WarmUp(randomSong))
    }

    fun notifyCastModeChanged(connected: Boolean, positionMs: Long, volume: Float? = null) {
        commandChannel.trySend(PlayerCommand.CastModeChanged(connected, positionMs, volume))
    }

    fun syncFromCast(isPlaying: Boolean, positionMs: Long, volume: Float? = null) {
        commandChannel.trySend(PlayerCommand.SyncFromCast(isPlaying, positionMs, volume))
    }

    private fun updateMediaSessionAndService(state: State) {
        val session = mediaSession
        val cp = state.currentlyPlaying
        val isPlaying = cp != null && !state.pause
        try {
            if (session != null) {
                val posMs = state.calculateCurrentPosition(Clock.System.now()).inWholeMilliseconds
                val pbState = PlaybackState.Builder()
                    .setActions(
                        PlaybackState.ACTION_PLAY or
                                PlaybackState.ACTION_PAUSE or
                                PlaybackState.ACTION_PLAY_PAUSE or
                                PlaybackState.ACTION_SKIP_TO_NEXT or
                                PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                                PlaybackState.ACTION_SEEK_TO
                    )
                    .setState(
                        if (cp == null) PlaybackState.STATE_NONE
                        else if (state.pause) PlaybackState.STATE_PAUSED
                        else PlaybackState.STATE_PLAYING,
                        posMs,
                        if (state.pause) 0f else 1f
                    )
                    .build()
                session.setPlaybackState(pbState)

                if (cp != null) {
                    val song = cp.queue.currentSong
                    if (lastMetadataSongKey != song.uniqueKey) {
                        lastMetadataSongKey = song.uniqueKey
                        val metaBuilder = MediaMetadata.Builder()
                            .putString(MediaMetadata.METADATA_KEY_TITLE, song.title)
                            .putString(MediaMetadata.METADATA_KEY_ALBUM, song.album.title)
                            .putString(MediaMetadata.METADATA_KEY_ARTIST, song.artist.name)
                            .putLong(MediaMetadata.METADATA_KEY_DURATION, song.length.inWholeMilliseconds)
                        song.cover?.previewImage?.let { img ->
                            try {
                                metaBuilder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, img.asAndroidBitmap())
                            } catch (_: Exception) {
                            }
                        }
                        session.setMetadata(metaBuilder.build())
                    }
                } else {
                    lastMetadataSongKey = null
                }
            }
            AppContextHolder.appContext?.let { ctx ->
                PlaybackService.updatePlaybackState(
                    context = ctx,
                    song = cp?.queue?.currentSong,
                    isPlaying = isPlaying,
                    sessionToken = session?.sessionToken,
                )
            }
        } catch (e: Exception) {
            logger.debug { "MediaSession update error: ${e.message}" }
        }
    }

    private fun buildMediaItem(song: Song): MediaItem? {
        val ctx = AppContextHolder.appContext ?: return null
        val pathStr = song.file.toString()
        val uri: Uri = if (pathStr.startsWith("/mediastore/")) {
            val id = pathStr.removePrefix("/mediastore/").substringBefore('/').toLongOrNull() ?: return null
            ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
        } else if (song.file.exists()) {
            Uri.fromFile(song.file.toFile())
        } else {
            return null
        }
        return MediaItem.fromUri(uri)
    }

    private fun playSong(song: Song, initialPosition: Duration, startPlaying: Boolean): CurrentlyPlaying? {
        val mediaItem = buildMediaItem(song) ?: return null
        try {
            val player = exoPlayer
            val seekMs = initialPosition.inWholeMilliseconds.coerceAtLeast(0)
            player.setMediaItem(mediaItem, seekMs)
            player.prepare()
            if (startPlaying) {
                player.play()
            } else {
                player.pause()
            }
            val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
            val decoder = SongDecoder(song)
            decoder.start(scope)
            return CurrentlyPlaying(
                jobsScope = scope,
                queue = SongQueue(
                    originalSongs = listOf(song.uniqueKey),
                    songs = listOf(song.uniqueKey),
                    songsByKey = mapOf(song.uniqueKey to song),
                    position = 0
                ),
                decodedSongData = decoder.decodedSongData
            )
        } catch (e: Exception) {
            logger.error(e) { "Cannot prepare ExoPlayer for ${song.title}" }
            return null
        }
    }

    private fun releaseCurrent(cp: CurrentlyPlaying?) {
        cp ?: return
        cp.jobsScope.cancel()
    }

    /**
     * Perceptually linear loudness curve mapped exponentially across a 60 dB dynamic range
     * (-60 dB to 0 dB), normalized cleanly so 0f -> 0f and 1f -> 1f.
     */
    private fun perceptualFadeGain(linearLoudness: Float): Float {
        val x = linearLoudness.coerceIn(0f, 1f)
        if (x <= 0f) return 0f
        if (x >= 1f) return 1f
        val minGain = 0.001 // 10^(-60/20)
        // ln(1000) = 6.907755278982137 -> single exp() call instead of Math.pow(10.0, ...)
        val expGain = kotlin.math.exp(-6.907755278982137 * (1.0 - x.toDouble()))
        return ((expGain - minGain) / (1.0 - minGain)).toFloat().coerceIn(0f, 1f)
    }

    private fun cancelFadesAndRestoreVolume(level: Float) {
        fadeInJob?.cancel()
        fadeInJob = null
        fadeFactor = 1f
        applyEffectiveLocalVolume(level)
    }

    private fun startFadeIn(durationMs: Long) {
        fadeInJob?.cancel()
        fadeFactor = 0f
        applyEffectiveLocalVolume()
        fadeInJob = coroutineScope.launch(Dispatchers.Main.immediate) {
            // Wait until ExoPlayer actually starts rendering audio before ramping from 0 dB
            val waitStartNs = System.nanoTime()
            while (isActive) {
                val ready = try {
                    exoPlayer.playbackState == Player.STATE_READY && exoPlayer.isPlaying
                } catch (_: Exception) {
                    true
                }
                if (ready || (System.nanoTime() - waitStartNs) > 2_000_000_000L) break
                delay(10L)
            }
            val startNs = System.nanoTime()
            val durationNs = durationMs.coerceAtLeast(100L) * 1_000_000.0
            while (isActive) {
                val elapsedNs = (System.nanoTime() - startNs).coerceAtLeast(0L)
                val progress = (elapsedNs / durationNs).toFloat().coerceIn(0f, 1f)
                fadeFactor = perceptualFadeGain(progress)
                applyEffectiveLocalVolume()
                if (progress >= 1f) break
                delay(10L)
            }
            fadeFactor = 1f
            applyEffectiveLocalVolume()
            fadeInJob = null
        }
    }

    private fun updateTransitionMonitor(state: State) {
        val enabled = Preferences.trackTransitionEnabled.get()
        val shouldMonitor = enabled && !CastPlaybackManager.isConnected && !state.pause && !state.seeking && state.currentlyPlaying != null
        if (!shouldMonitor) {
            transitionMonitorJob?.cancel()
            transitionMonitorJob = null
            return
        }
        if (transitionMonitorJob?.isActive == true) return
        transitionMonitorJob = coroutineScope.launch(Dispatchers.Main.immediate) {
            var lastReportedPosMs = -1L
            var lastReportNs = 0L
            var lastSongKey: Any? = null

            while (isActive) {
                val cp = observableState.currentlyPlaying
                if (cp == null || observableState.pause || observableState.seeking || !Preferences.trackTransitionEnabled.get()) {
                    break
                }
                if (lastSongKey != cp.queue.currentSongKey) {
                    lastSongKey = cp.queue.currentSongKey
                    lastReportedPosMs = -1L
                    lastReportNs = 0L
                }
                val durationMs = try {
                    val d = exoPlayer.duration
                    if (d > 0) d else cp.queue.currentSong.length.inWholeMilliseconds
                } catch (_: Exception) {
                    cp.queue.currentSong.length.inWholeMilliseconds
                }
                val rawPosMs = try {
                    exoPlayer.currentPosition.coerceAtLeast(0L)
                } catch (_: Exception) {
                    0L
                }
                val nowNs = System.nanoTime()
                if (rawPosMs != lastReportedPosMs) {
                    lastReportedPosMs = rawPosMs
                    lastReportNs = nowNs
                }
                val smoothPosMs = if (lastReportedPosMs >= 0L) {
                    lastReportedPosMs + ((nowNs - lastReportNs) / 1_000_000L).coerceIn(0L, 120L)
                } else {
                    rawPosMs
                }
                val transitionMs = (Preferences.trackTransitionSeconds.get().coerceIn(1, 5) * 1000L)
                    .coerceAtMost((durationMs / 2L).coerceAtLeast(200L))
                val remainingMs = durationMs - smoothPosMs

                if (durationMs > 0 && remainingMs in 0..transitionMs) {
                    fadeInJob?.cancel()
                    fadeInJob = null
                    val remainingFraction = (remainingMs.toFloat() / transitionMs.toFloat()).coerceIn(0f, 1f)
                    fadeFactor = perceptualFadeGain(remainingFraction)
                    applyEffectiveLocalVolume()
                    delay(20L)
                } else {
                    if (fadeInJob == null && fadeFactor < 1f) {
                        fadeFactor = 1f
                        applyEffectiveLocalVolume()
                    }
                    val waitMs = if (durationMs > 0 && remainingMs > transitionMs + 250L) {
                        (remainingMs - transitionMs - 150L).coerceIn(60L, 2500L)
                    } else {
                        30L
                    }
                    delay(waitMs)
                }
            }
            transitionMonitorJob = null
        }
    }

    private fun applyQueueChange(
        currentState: State,
        newQueue: SongQueue?,
        position: Position,
        fadeIn: Boolean = false,
    ): State {
        if (newQueue == null) {
            releaseCurrent(currentState.currentlyPlaying)
            try {
                exoPlayer.stop()
                exoPlayer.clearMediaItems()
            } catch (_: Exception) {
            }
            return currentState.copy(
                currentlyPlaying = null,
                position = PositionState(ZERO),
                pause = true,
            )
        }

        val newSong = newQueue.currentSong
        val currentCp = currentState.currentlyPlaying
        val isCasting = CastPlaybackManager.isConnected
        if (currentCp?.queue?.currentSongKey != newSong.uniqueKey) {
            releaseCurrent(currentCp)
            val targetPos = when (position) {
                Position.Beginning, Position.Current -> ZERO
                is Position.Specific -> position.time
            }
            val shouldFadeIn = !isCasting && fadeIn && !currentState.pause && Preferences.trackTransitionEnabled.get()
            if (shouldFadeIn) {
                fadeInJob?.cancel()
                fadeFactor = 0f
                try {
                    exoPlayer.volume = 0f
                } catch (_: Exception) {
                }
            } else {
                cancelFadesAndRestoreVolume(currentState.level)
            }
            val prepared = playSong(newSong, targetPos, !currentState.pause && !isCasting)
                ?: return currentState.copy(
                    currentlyPlaying = null,
                    position = PositionState(ZERO),
                    pause = true,
                )
            if (isCasting) {
                try {
                    exoPlayer.pause()
                } catch (_: Exception) {
                }
                CastPlaybackManager.castSong(
                    song = newSong,
                    startPositionMs = targetPos.inWholeMilliseconds.coerceAtLeast(0L),
                    autoPlay = true,
                )
                val withQueue = prepared.copy(queue = newQueue)
                return currentState.copy(
                    currentlyPlaying = withQueue,
                    position = PositionState(targetPos),
                    pause = false,
                )
            }
            if (shouldFadeIn) {
                val fadeMs = (Preferences.trackTransitionSeconds.get().coerceIn(1, 5) * 1000L)
                    .coerceAtMost((newSong.length.inWholeMilliseconds / 2L).coerceAtLeast(200L))
                startFadeIn(fadeMs)
            }
            val withQueue = prepared.copy(queue = newQueue)
            return currentState.copy(
                currentlyPlaying = withQueue,
                position = PositionState(targetPos),
            )
        } else {
            val updatedCp = currentCp.copy(queue = newQueue)
            if (isCasting) {
                try {
                    exoPlayer.pause()
                } catch (_: Exception) {
                }
                val newPosDuration = when (position) {
                    Position.Beginning -> {
                        CastPlaybackManager.seekTo(0L)
                        ZERO
                    }
                    is Position.Specific -> {
                        val ms = position.time.inWholeMilliseconds.coerceAtLeast(0L)
                        CastPlaybackManager.seekTo(ms)
                        position.time
                    }
                    Position.Current -> {
                        currentState.calculateCurrentPosition(Clock.System.now())
                    }
                }
                return currentState.copy(
                    currentlyPlaying = updatedCp,
                    position = PositionState(newPosDuration),
                )
            }
            val newPosDuration = when (position) {
                Position.Beginning -> {
                    try {
                        exoPlayer.seekTo(0)
                        if (!currentState.pause) {
                            exoPlayer.play()
                        }
                    } catch (e: Exception) {
                        logger.warn(e) { "ExoPlayer failed to seek to beginning" }
                    }
                    ZERO
                }
                is Position.Specific -> {
                    val ms = position.time.inWholeMilliseconds.coerceAtLeast(0)
                    try {
                        exoPlayer.seekTo(ms)
                        if (!currentState.pause && !exoPlayer.isPlaying) {
                            exoPlayer.play()
                        }
                    } catch (e: Exception) {
                        logger.warn(e) { "ExoPlayer failed to seek to $ms ms" }
                    }
                    position.time
                }
                Position.Current -> {
                    if (!currentState.pause) {
                        try {
                            if (!exoPlayer.isPlaying) {
                                exoPlayer.play()
                            }
                        } catch (e: Exception) {
                            logger.warn(e) { "ExoPlayer failed to resume" }
                        }
                    }
                    currentState.queryPosition(exoPlayer, Clock.System.now())
                }
            }

            return currentState.copy(
                currentlyPlaying = updatedCp,
                position = PositionState(newPosDuration),
            )
        }
    }

    init {
        coroutineScope.launch(Dispatchers.Default) {
            musicLibrary
                .filterNotNull()
                .collectLatest { library ->
                    transformQueue { queue ->
                        queue?.updateLibrary(library) to Position.Current
                    }
                }
        }

        coroutineScope.launch {
            Preferences.monoAudio.flow.collect { isMono ->
                parametricEqAudioProcessor.isMonoEnabled = isMono
            }
        }

        coroutineScope.launch {
            Preferences.spatialAudioEnabled.flow.collect { enabled ->
                parametricEqAudioProcessor.isSpatialEnabled = enabled
            }
        }

        coroutineScope.launch {
            Preferences.spatialAudioMode.flow.collect { modeId ->
                parametricEqAudioProcessor.spatialMode = SpatialAudioMode.fromId(modeId)
            }
        }

        coroutineScope.launch {
            Preferences.spatialAudioStrength.flow.collect { str ->
                parametricEqAudioProcessor.spatialStrength = str
            }
        }

        coroutineScope.launch(Dispatchers.Main.immediate) {
            Preferences.trackTransitionEnabled.flow.collect { enabled ->
                if (!enabled) {
                    transitionMonitorJob?.cancel()
                    transitionMonitorJob = null
                    cancelFadesAndRestoreVolume(observableState.level)
                } else {
                    updateTransitionMonitor(observableState)
                }
            }
        }

        try {
            AppContextHolder.appContext?.let { ctx ->
                ContextCompat.registerReceiver(
                    ctx,
                    becomingNoisyReceiver,
                    IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                    ContextCompat.RECEIVER_EXPORTED,
                )
                val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                am?.registerAudioPlaybackCallback(audioPlaybackCallback, Handler(Looper.getMainLooper()))
            }
        } catch (_: Throwable) {
        }

        coroutineScope.launch {
            AudioOutputMonitor.connectionEvents.collect { event ->
                when (event) {
                    is HeadsetConnectionEvent.Disconnected -> {
                        commandChannel.trySend(PlayerCommand.HeadsetDisconnected(wasBluetooth = event.wasBluetooth))
                    }
                    is HeadsetConnectionEvent.Connected -> {
                        commandChannel.trySend(PlayerCommand.HeadsetConnected(isBluetooth = event.isBluetooth))
                    }
                }
            }
        }

        // Run ExoPlayer commands on Dispatchers.Main.immediate so audio playback and UI states are strictly synchronized
        coroutineScope.launch(Dispatchers.Main.immediate) {
            var state = State.initial
            for (cmd in commandChannel) {
                if (cmd !is PlayerCommand.GapFinished && cmd !is PlayerCommand.TrackFinished &&
                    cmd !is PlayerCommand.SetLevel && cmd !is PlayerCommand.EnterLowLatencyMode &&
                    cmd !is PlayerCommand.ExitLowLatencyMode && cmd !is PlayerCommand.WarmUp &&
                    cmd !is PlayerCommand.FlushStats && cmd !is PlayerCommand.HeadsetConnected &&
                    cmd !is PlayerCommand.HeadsetDisconnected) {
                    gapJob?.cancel()
                    gapJob = null
                }
                val prevSong = state.currentlyPlaying?.queue?.currentSong
                val prevSongKey = prevSong?.uniqueKey
                val prevPause = state.pause
                state = when (cmd) {
                    is PlayerCommand.TransformQueue -> {
                        val (newQueue, newPos) = cmd.transformation(state.currentlyPlaying?.queue)
                        if (newQueue == null) {
                            pausedByHeadsetDisconnect = false
                        }
                        applyQueueChange(state, newQueue, newPos)
                    }
                    is PlayerCommand.Play -> {
                        pausedByHeadsetDisconnect = false
                        headsetReconnectJob?.cancel()
                        headsetReconnectJob = null
                        if (CastPlaybackManager.isConnected) {
                            try {
                                exoPlayer.pause()
                            } catch (_: Exception) {
                            }
                            CastPlaybackManager.play()
                            val castPos = CastPlaybackManager.state.value.remotePositionMs.milliseconds
                            state.copy(pause = false, position = PositionState(castPos))
                        } else {
                            try {
                                if (state.currentlyPlaying != null) {
                                    exoPlayer.play()
                                }
                            } catch (_: Exception) {
                                logger.warn { "ExoPlayer failed to play" }
                            }
                            val pos = state.queryPosition(exoPlayer, Clock.System.now())
                            state.copy(pause = false, position = PositionState(pos))
                        }
                    }
                    is PlayerCommand.Pause -> {
                        pausedByHeadsetDisconnect = false
                        headsetReconnectJob?.cancel()
                        headsetReconnectJob = null
                        cancelFadesAndRestoreVolume(state.level)
                        if (CastPlaybackManager.isConnected) {
                            try {
                                exoPlayer.pause()
                            } catch (_: Exception) {
                            }
                            CastPlaybackManager.pause()
                            val castPos = CastPlaybackManager.state.value.remotePositionMs.milliseconds
                            state.copy(pause = true, position = PositionState(castPos))
                        } else {
                            val pos = state.queryPosition(exoPlayer, Clock.System.now())
                            try {
                                exoPlayer.pause()
                            } catch (_: Exception) {
                                logger.warn { "ExoPlayer failed to pause" }
                            }
                            state.copy(pause = true, position = PositionState(pos))
                        }
                    }
                    is PlayerCommand.SeekingStart -> {
                        cancelFadesAndRestoreVolume(state.level)
                        state.copy(seeking = true)
                    }
                    is PlayerCommand.SeekDone -> {
                        if (CastPlaybackManager.isConnected) {
                            state.copy(seeking = false)
                        } else {
                            val pos = state.queryPosition(exoPlayer, Clock.System.now())
                            state.copy(seeking = false, position = PositionState(pos))
                        }
                    }
                    is PlayerCommand.EnterLowLatencyMode -> state.copy(lowLatencyMode = true)
                    is PlayerCommand.ExitLowLatencyMode -> state.copy(lowLatencyMode = false)
                    is PlayerCommand.SetLevel -> {
                        savedLevelBeforeDisconnectDrop = null
                        val lvl = cmd.level.coerceIn(0f, 1f)
                        if (CastPlaybackManager.isConnected) {
                            CastPlaybackManager.setVolume(lvl)
                        } else {
                            applyEffectiveLocalVolume(lvl)
                        }
                        state.copy(level = lvl)
                    }
                    is PlayerCommand.CastModeChanged -> {
                        cancelFadesAndRestoreVolume(state.level)
                        if (cmd.connected) {
                            abandonLocalAudioFocus()
                            resetDuckingImmediate()
                        }
                        val newLevel = if (cmd.connected) {
                            if (savedLocalLevelBeforeCast == null) {
                                savedLocalLevelBeforeCast = state.level
                            }
                            cmd.volume?.coerceIn(0f, 1f) ?: state.level
                        } else {
                            val restored = savedLocalLevelBeforeCast ?: state.level
                            savedLocalLevelBeforeCast = null
                            restored
                        }
                        try {
                            exoPlayer.pause()
                            if (!cmd.connected) {
                                applyEffectiveLocalVolume(newLevel)
                                if (cmd.positionMs > 0L) {
                                    exoPlayer.seekTo(cmd.positionMs)
                                }
                            }
                        } catch (_: Exception) {
                        }
                        state.copy(
                            pause = !cmd.connected,
                            position = PositionState(cmd.positionMs.coerceAtLeast(0L).milliseconds),
                            level = newLevel,
                        )
                    }
                    is PlayerCommand.SyncFromCast -> {
                        if (!CastPlaybackManager.isConnected || state.seeking) {
                            state
                        } else {
                            try {
                                if (exoPlayer.isPlaying) exoPlayer.pause()
                            } catch (_: Exception) {
                            }
                            state.copy(
                                pause = !cmd.isPlaying,
                                position = PositionState(cmd.positionMs.coerceAtLeast(0L).milliseconds),
                                level = cmd.volume?.coerceIn(0f, 1f) ?: state.level,
                            )
                        }
                    }
                    is PlayerCommand.WarmUp -> state
                    is PlayerCommand.HeadsetDisconnected -> {
                        val nowMs = System.currentTimeMillis()
                        val scopeApplies = if (cmd.wasBluetooth) {
                            Preferences.headsetAutoApplyBluetooth.get()
                        } else {
                            Preferences.headsetAutoApplyWired.get()
                        }
                        if (!scopeApplies || (nowMs - lastDisconnectHandledWallMs) < 1200L) {
                            state
                        } else {
                            lastDisconnectHandledWallMs = nowMs
                            headsetReconnectJob?.cancel()
                            headsetReconnectJob = null

                            val recentlyPausedByAvrcp = state.pause && (nowMs - lastMediaSessionPauseWallMs) in 0L..1500L
                            val wasActivelyPlaying = state.currentlyPlaying != null && (!state.pause || recentlyPausedByAvrcp)
                            if (!wasActivelyPlaying) {
                                state
                            } else {
                                when (Preferences.headsetDisconnectAction.get()) {
                                    HeadsetDisconnectAction.PAUSE -> {
                                        pausedByHeadsetDisconnect = true
                                        gapJob?.cancel()
                                        gapJob = null
                                        cancelFadesAndRestoreVolume(state.level)
                                        val pos = state.queryPosition(exoPlayer, Clock.System.now())
                                        try {
                                            exoPlayer.pause()
                                        } catch (_: Exception) {
                                        }
                                        state.copy(pause = true, position = PositionState(pos))
                                    }
                                    HeadsetDisconnectAction.PAUSE_AND_REWIND -> {
                                        pausedByHeadsetDisconnect = true
                                        gapJob?.cancel()
                                        gapJob = null
                                        cancelFadesAndRestoreVolume(state.level)
                                        val curPos = state.queryPosition(exoPlayer, Clock.System.now())
                                        val rewindPos = (curPos - 5.seconds).coerceAtLeast(ZERO)
                                        try {
                                            exoPlayer.pause()
                                            exoPlayer.seekTo(rewindPos.inWholeMilliseconds)
                                        } catch (_: Exception) {
                                        }
                                        state.copy(pause = true, position = PositionState(rewindPos))
                                    }
                                    HeadsetDisconnectAction.CONTINUE -> {
                                        pausedByHeadsetDisconnect = false
                                        if (recentlyPausedByAvrcp) {
                                            try {
                                                exoPlayer.play()
                                            } catch (_: Exception) {
                                            }
                                            val pos = state.queryPosition(exoPlayer, Clock.System.now())
                                            state.copy(pause = false, position = PositionState(pos))
                                        } else {
                                            state
                                        }
                                    }
                                    HeadsetDisconnectAction.CONTINUE_LOWER_VOLUME -> {
                                        pausedByHeadsetDisconnect = false
                                        val targetLevel = if (state.level > 0.30f) {
                                            savedLevelBeforeDisconnectDrop = state.level
                                            0.30f
                                        } else {
                                            state.level
                                        }
                                        try {
                                            applyEffectiveLocalVolume(targetLevel)
                                            if (recentlyPausedByAvrcp) {
                                                exoPlayer.play()
                                            }
                                        } catch (_: Exception) {
                                        }
                                        val pos = state.queryPosition(exoPlayer, Clock.System.now())
                                        state.copy(
                                            level = targetLevel,
                                            pause = if (recentlyPausedByAvrcp) false else state.pause,
                                            position = if (recentlyPausedByAvrcp) PositionState(pos) else state.position,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    is PlayerCommand.HeadsetConnected -> {
                        val scopeApplies = if (cmd.isBluetooth) {
                            Preferences.headsetAutoApplyBluetooth.get()
                        } else {
                            Preferences.headsetAutoApplyWired.get()
                        }
                        if (!scopeApplies) {
                            state
                        } else {
                            val safeVolEnabled = Preferences.headsetSafeVolumeEnabled.get()
                            val safeVolPct = Preferences.headsetSafeVolumePercent.get()
                            if (safeVolEnabled) {
                                applySafeHeadsetSystemVolume(safeVolPct)
                            }

                            val restoredLevel = savedLevelBeforeDisconnectDrop
                            val updatedState = if (restoredLevel != null) {
                                savedLevelBeforeDisconnectDrop = null
                                val lvl = restoredLevel.coerceIn(0f, 1f)
                                applyEffectiveLocalVolume(lvl)
                                state.copy(level = lvl)
                            } else {
                                state
                            }

                            val connectAction = Preferences.headsetConnectAction.get()
                            val shouldResume = when (connectAction) {
                                HeadsetConnectAction.DO_NOTHING -> false
                                HeadsetConnectAction.RESUME_IF_PAUSED_BY_DISCONNECT ->
                                    pausedByHeadsetDisconnect && updatedState.currentlyPlaying != null && updatedState.pause
                                HeadsetConnectAction.ALWAYS_RESUME ->
                                    updatedState.currentlyPlaying != null && updatedState.pause
                            }

                            if (shouldResume || (safeVolEnabled && cmd.isBluetooth)) {
                                headsetReconnectJob?.cancel()
                                val delayMs = if (cmd.isBluetooth) 650L else 250L
                                val useFadeIn = Preferences.headsetResumeFadeIn.get()
                                headsetReconnectJob = coroutineScope.launch(Dispatchers.Main.immediate) {
                                    delay(delayMs)
                                    if (AudioOutputMonitor.currentOutput.value.isHeadphonesOrTws) {
                                        if (Preferences.headsetSafeVolumeEnabled.get()) {
                                            applySafeHeadsetSystemVolume(Preferences.headsetSafeVolumePercent.get())
                                        }
                                        if (shouldResume) {
                                            commandChannel.trySend(PlayerCommand.HeadsetAutoResume(fadeIn = useFadeIn))
                                        }
                                    }
                                    headsetReconnectJob = null
                                }
                            }
                            updatedState
                        }
                    }
                    is PlayerCommand.HeadsetAutoResume -> {
                        if (state.currentlyPlaying != null && state.pause) {
                            pausedByHeadsetDisconnect = false
                            if (cmd.fadeIn) {
                                fadeInJob?.cancel()
                                fadeFactor = 0f
                                try {
                                    exoPlayer.volume = 0f
                                    exoPlayer.play()
                                } catch (_: Exception) {
                                }
                                startFadeIn(1200L)
                            } else {
                                cancelFadesAndRestoreVolume(state.level)
                                try {
                                    exoPlayer.play()
                                } catch (_: Exception) {
                                }
                            }
                            val pos = state.queryPosition(exoPlayer, Clock.System.now())
                            state.copy(pause = false, position = PositionState(pos))
                        } else {
                            state
                        }
                    }
                    is PlayerCommand.TrackFinished -> {
                        gapJob?.cancel()
                        gapJob = null
                        val cp = state.currentlyPlaying
                        if (cp != null && !state.seeking) {
                            val (nextQueue, keepPlaying) = cp.queue.nextInQueue()
                            if (!keepPlaying) {
                                cancelFadesAndRestoreVolume(state.level)
                                applyQueueChange(
                                    state.copy(pause = true),
                                    nextQueue,
                                    Position.Beginning
                                )
                            } else {
                                val gapSec = if (Preferences.trackGapEnabled.get()) {
                                    Preferences.trackGapSeconds.get().coerceIn(1, 15)
                                } else 0
                                if (gapSec > 0 && !state.pause) {
                                    gapJob = coroutineScope.launch {
                                        delay(gapSec * 1000L)
                                        commandChannel.trySend(PlayerCommand.GapFinished(nextQueue))
                                    }
                                    state.copy(position = PositionState(cp.queue.currentSong.length))
                                } else {
                                    applyQueueChange(
                                        state.copy(pause = state.pause),
                                        nextQueue,
                                        Position.Beginning,
                                        fadeIn = Preferences.trackTransitionEnabled.get(),
                                    )
                                }
                            }
                        } else {
                            state
                        }
                    }
                    is PlayerCommand.GapFinished -> {
                        gapJob = null
                        val cp = state.currentlyPlaying
                        if (cp != null && !state.seeking && !state.pause) {
                            applyQueueChange(
                                state,
                                cmd.nextQueue,
                                Position.Beginning,
                                fadeIn = Preferences.trackTransitionEnabled.get(),
                            )
                        } else {
                            state
                        }
                    }
                    is PlayerCommand.FlushStats -> {
                        flushListeningStats(
                            forceCountPlay = false,
                            keepSessionOpen = !state.pause && state.currentlyPlaying != null && gapJob == null,
                        )
                        state
                    }
                }
                observableState = state
                syncLocalAudioFocusState(state)
                updateTransitionMonitor(state)
                if (cmd !is PlayerCommand.FlushStats) {
                    syncListeningStatsState(
                        prevSong = prevSong,
                        newSong = state.currentlyPlaying?.queue?.currentSong,
                        prevPause = prevPause,
                        newPause = state.pause,
                        trackFinished = cmd is PlayerCommand.TrackFinished,
                        inGap = gapJob != null,
                    )
                }
                val newSongKey = state.currentlyPlaying?.queue?.currentSongKey
                if (prevSongKey != newSongKey || prevPause != state.pause || cmd is PlayerCommand.SeekDone) {
                    updateMediaSessionAndService(state)
                }
            }
        }
    }
}
