package io.github.mmarco94.tambourine.audio

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import io.github.mmarco94.tambourine.AppContextHolder
import io.github.mmarco94.tambourine.data.Library
import io.github.mmarco94.tambourine.data.Song
import io.github.mmarco94.tambourine.data.SongQueue
import io.github.mmarco94.tambourine.utils.Preferences
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlin.io.path.exists
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.ZERO
import kotlin.time.Duration.Companion.milliseconds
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
}

class PlayerController(
    private val coroutineScope: CoroutineScope,
    @Suppress("UNUSED_PARAMETER") quit: () -> Unit,
    @Suppress("UNUSED_PARAMETER") raise: () -> Unit,
    musicLibrary: Flow<Library?>,
) {
    private val commandChannel: Channel<PlayerCommand> = Channel(Channel.UNLIMITED)
    private var gapJob: Job? = null
    private var fadeInJob: Job? = null
    private var transitionMonitorJob: Job? = null
    private var fadeFactor: Float = 1f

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
                addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED) {
                            commandChannel.trySend(PlayerCommand.TrackFinished)
                        }
                    }
                })
            }
    }

    private val mediaSession: MediaSession? = try {
        AppContextHolder.appContext?.let { ctx ->
            MediaSession(ctx, "TamboMediaSession").apply {
                setCallback(object : MediaSession.Callback() {
                    override fun onPlay() {
                        commandChannel.trySend(PlayerCommand.Play)
                    }

                    override fun onPause() {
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
        val cp = derivedStateOf { observableState.currentlyPlaying }.value
        return if (cp != null) {
            cp.decodedSongData.collectAsState(null)
        } else {
            rememberUpdatedState(null)
        }
    }

    @Composable
    fun Position(): androidx.compose.runtime.State<Duration> {
        return Position { it }
    }

    @Composable
    fun <T> Position(
        transform: (Duration) -> T
    ): androidx.compose.runtime.State<T> {
        val ret = remember {
            mutableStateOf(
                transform(observableState.calculateCurrentPosition(Clock.System.now()))
            )
        }
        ObservePosition {
            ret.value = transform(it)
        }
        return ret
    }

    @Composable
    fun ObservePosition(
        onPositionChange: (Duration) -> Unit,
    ) {
        val currentCallback by rememberUpdatedState(onPositionChange)
        val isPaused = pause
        val currentPositionState = observableState.position
        val currentPlaying = observableState.currentlyPlaying

        LaunchedEffect(isPaused, currentPositionState, currentPlaying) {
            currentCallback(observableState.calculateCurrentPosition(Clock.System.now()))
            if (!isPaused && currentPlaying != null) {
                while (isActive) {
                    delay(50.milliseconds)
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

    private fun cancelFadesAndRestoreVolume(level: Float) {
        fadeInJob?.cancel()
        fadeInJob = null
        fadeFactor = 1f
        try {
            exoPlayer.volume = level.coerceIn(0f, 1f)
        } catch (_: Exception) {
        }
    }

    private fun startFadeIn(durationMs: Long) {
        fadeInJob?.cancel()
        fadeFactor = 0f
        try {
            exoPlayer.volume = 0f
        } catch (_: Exception) {
        }
        fadeInJob = coroutineScope.launch(Dispatchers.Main.immediate) {
            val startTime = System.currentTimeMillis()
            while (isActive) {
                val elapsed = System.currentTimeMillis() - startTime
                val progress = (elapsed.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                fadeFactor = kotlin.math.sin(progress * (Math.PI / 2.0)).toFloat().coerceIn(0f, 1f)
                try {
                    exoPlayer.volume = (observableState.level * fadeFactor).coerceIn(0f, 1f)
                } catch (_: Exception) {
                }
                if (progress >= 1f) break
                delay(20L)
            }
            fadeFactor = 1f
            fadeInJob = null
        }
    }

    private fun updateTransitionMonitor(state: State) {
        val enabled = Preferences.trackTransitionEnabled.get()
        val shouldMonitor = enabled && !state.pause && !state.seeking && state.currentlyPlaying != null
        if (!shouldMonitor) {
            transitionMonitorJob?.cancel()
            transitionMonitorJob = null
            return
        }
        if (transitionMonitorJob?.isActive == true) return
        transitionMonitorJob = coroutineScope.launch(Dispatchers.Main.immediate) {
            while (isActive) {
                val cp = observableState.currentlyPlaying
                if (cp == null || observableState.pause || observableState.seeking || !Preferences.trackTransitionEnabled.get()) {
                    break
                }
                val durationMs = try {
                    val d = exoPlayer.duration
                    if (d > 0) d else cp.queue.currentSong.length.inWholeMilliseconds
                } catch (_: Exception) {
                    cp.queue.currentSong.length.inWholeMilliseconds
                }
                val posMs = try {
                    exoPlayer.currentPosition.coerceAtLeast(0L)
                } catch (_: Exception) {
                    0L
                }
                val transitionMs = (Preferences.trackTransitionSeconds.get().coerceIn(1, 5) * 1000L)
                    .coerceAtMost((durationMs / 2L).coerceAtLeast(200L))
                val remainingMs = durationMs - posMs

                if (durationMs > 0 && remainingMs in 1..transitionMs) {
                    fadeInJob?.cancel()
                    fadeInJob = null
                    val progress = (1f - remainingMs.toFloat() / transitionMs.toFloat()).coerceIn(0f, 1f)
                    fadeFactor = kotlin.math.cos(progress * (Math.PI / 2.0)).toFloat().coerceIn(0f, 1f)
                    try {
                        exoPlayer.volume = (observableState.level * fadeFactor).coerceIn(0f, 1f)
                    } catch (_: Exception) {
                    }
                    delay(20L)
                } else {
                    if (fadeInJob == null && fadeFactor < 1f) {
                        fadeFactor = 1f
                        try {
                            exoPlayer.volume = observableState.level.coerceIn(0f, 1f)
                        } catch (_: Exception) {
                        }
                    }
                    val waitMs = if (durationMs > 0 && remainingMs > transitionMs + 250L) {
                        (remainingMs - transitionMs - 100L).coerceIn(50L, 250L)
                    } else {
                        50L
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
        if (currentCp?.queue?.currentSongKey != newSong.uniqueKey) {
            releaseCurrent(currentCp)
            val targetPos = when (position) {
                Position.Beginning, Position.Current -> ZERO
                is Position.Specific -> position.time
            }
            val shouldFadeIn = fadeIn && !currentState.pause && Preferences.trackTransitionEnabled.get()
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
            val prepared = playSong(newSong, targetPos, !currentState.pause)
                ?: return currentState.copy(
                    currentlyPlaying = null,
                    position = PositionState(ZERO),
                    pause = true,
                )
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

        // Run ExoPlayer commands on Dispatchers.Main.immediate so audio playback and UI states are strictly synchronized
        coroutineScope.launch(Dispatchers.Main.immediate) {
            var state = State.initial
            for (cmd in commandChannel) {
                if (cmd !is PlayerCommand.GapFinished && cmd !is PlayerCommand.TrackFinished &&
                    cmd !is PlayerCommand.SetLevel && cmd !is PlayerCommand.EnterLowLatencyMode &&
                    cmd !is PlayerCommand.ExitLowLatencyMode && cmd !is PlayerCommand.WarmUp) {
                    gapJob?.cancel()
                    gapJob = null
                }
                val prevSongKey = state.currentlyPlaying?.queue?.currentSongKey
                val prevPause = state.pause
                state = when (cmd) {
                    is PlayerCommand.TransformQueue -> {
                        val (newQueue, newPos) = cmd.transformation(state.currentlyPlaying?.queue)
                        applyQueueChange(state, newQueue, newPos)
                    }
                    is PlayerCommand.Play -> {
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
                    is PlayerCommand.Pause -> {
                        cancelFadesAndRestoreVolume(state.level)
                        val pos = state.queryPosition(exoPlayer, Clock.System.now())
                        try {
                            exoPlayer.pause()
                        } catch (_: Exception) {
                            logger.warn { "ExoPlayer failed to pause" }
                        }
                        state.copy(pause = true, position = PositionState(pos))
                    }
                    is PlayerCommand.SeekingStart -> {
                        cancelFadesAndRestoreVolume(state.level)
                        state.copy(seeking = true)
                    }
                    is PlayerCommand.SeekDone -> {
                        val pos = state.queryPosition(exoPlayer, Clock.System.now())
                        state.copy(seeking = false, position = PositionState(pos))
                    }
                    is PlayerCommand.EnterLowLatencyMode -> state.copy(lowLatencyMode = true)
                    is PlayerCommand.ExitLowLatencyMode -> state.copy(lowLatencyMode = false)
                    is PlayerCommand.SetLevel -> {
                        val lvl = cmd.level.coerceIn(0f, 1f)
                        try {
                            exoPlayer.volume = (lvl * fadeFactor).coerceIn(0f, 1f)
                        } catch (_: Exception) {
                            logger.warn { "ExoPlayer failed to set volume" }
                        }
                        state.copy(level = lvl)
                    }
                    is PlayerCommand.WarmUp -> state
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
                }
                observableState = state
                updateTransitionMonitor(state)
                val newSongKey = state.currentlyPlaying?.queue?.currentSongKey
                if (prevSongKey != newSongKey || prevPause != state.pause || cmd is PlayerCommand.SeekDone) {
                    updateMediaSessionAndService(state)
                }
            }
        }
    }
}
