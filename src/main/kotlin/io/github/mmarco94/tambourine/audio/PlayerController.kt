package io.github.mmarco94.tambourine.audio

import android.content.ContentUris
import android.media.AudioAttributes
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.PowerManager
import android.provider.MediaStore
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import io.github.mmarco94.tambourine.AppContextHolder
import io.github.mmarco94.tambourine.data.Library
import io.github.mmarco94.tambourine.data.Song
import io.github.mmarco94.tambourine.data.SongQueue
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import java.io.FileInputStream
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
}

class PlayerController(
    private val coroutineScope: CoroutineScope,
    @Suppress("UNUSED_PARAMETER") quit: () -> Unit,
    @Suppress("UNUSED_PARAMETER") raise: () -> Unit,
    musicLibrary: Flow<Library?>,
) {
    private val commandChannel: Channel<PlayerCommand> = Channel(Channel.UNLIMITED)

    data class CurrentlyPlaying(
        val jobsScope: CoroutineScope,
        val queue: SongQueue,
        val mediaPlayer: MediaPlayer,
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
         * Pure, lock-free position calculation safe to call on the UI thread without blocking on JNI/Binder IPC.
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

        /**
         * Reads the hardware MediaPlayer position on a background thread when transitioning state.
         */
        fun queryMediaPlayerPosition(now: Instant): Duration {
            val mp = currentlyPlaying?.mediaPlayer
            if (mp != null) {
                try {
                    val posMs = mp.currentPosition
                    if (posMs >= 0) {
                        return posMs.milliseconds
                    }
                } catch (_: Exception) {
                }
            }
            return calculateCurrentPosition(now)
        }
    }

    private var observableState by mutableStateOf(State.initial)
    val level by derivedStateOf { observableState.level }
    val queue by derivedStateOf { observableState.currentlyPlaying?.queue }
    val pause by derivedStateOf { observableState.pause }
    val position by derivedStateOf { observableState.position }

    private val mediaSession: MediaSession? = try {
        AppContextHolder.appContext?.let { ctx ->
            MediaSession(ctx, "TambourineMediaSession").apply {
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

    private fun createAndPrepareMediaPlayer(song: Song, level: Float, initialPosition: Duration): CurrentlyPlaying? {
        val mp = MediaPlayer()
        try {
            val ctx = AppContextHolder.appContext
            if (ctx != null) {
                try {
                    mp.setWakeMode(ctx, PowerManager.PARTIAL_WAKE_LOCK)
                } catch (_: Exception) {
                }
            }
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build()
            )
            val pathStr = song.file.toString()
            if (pathStr.startsWith("/mediastore/") && ctx != null) {
                val id = pathStr.removePrefix("/mediastore/").substringBefore('/').toLongOrNull() ?: return null
                val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                mp.setDataSource(ctx, uri)
            } else if (song.file.exists()) {
                FileInputStream(song.file.toFile()).use { fis ->
                    mp.setDataSource(fis.fd)
                }
            } else {
                mp.release()
                return null
            }

            mp.prepare()
            mp.setVolume(level, level)
            val seekMs = initialPosition.inWholeMilliseconds.toInt().coerceAtLeast(0)
            if (seekMs > 0) {
                mp.seekTo(seekMs)
            }
            mp.setOnCompletionListener {
                commandChannel.trySend(PlayerCommand.TrackFinished)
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
                mediaPlayer = mp,
                decodedSongData = decoder.decodedSongData
            )
        } catch (e: Exception) {
            logger.error(e) { "Cannot prepare MediaPlayer for ${song.title}" }
            try {
                mp.release()
            } catch (_: Exception) {
            }
            return null
        }
    }

    private fun releaseCurrent(cp: CurrentlyPlaying?) {
        cp ?: return
        cp.jobsScope.cancel()
        try {
            cp.mediaPlayer.setOnCompletionListener(null)
            if (cp.mediaPlayer.isPlaying) {
                cp.mediaPlayer.stop()
            }
        } catch (_: Exception) {
        }
        try {
            cp.mediaPlayer.release()
        } catch (_: Exception) {
        }
    }

    private fun applyQueueChange(
        currentState: State,
        newQueue: SongQueue?,
        position: Position,
    ): State {
        if (newQueue == null) {
            releaseCurrent(currentState.currentlyPlaying)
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
            val prepared = createAndPrepareMediaPlayer(newSong, currentState.level, targetPos)
                ?: return currentState.copy(
                    currentlyPlaying = null,
                    position = PositionState(ZERO),
                    pause = true,
                )
            val withQueue = prepared.copy(queue = newQueue)
            if (!currentState.pause) {
                try {
                    withQueue.mediaPlayer.start()
                } catch (_: Exception) {
                }
            }
            return currentState.copy(
                currentlyPlaying = withQueue,
                position = PositionState(targetPos),
            )
        } else {
            val updatedCp = currentCp.copy(queue = newQueue)
            var recreateNeeded = false
            val newPosDuration = when (position) {
                Position.Beginning -> {
                    try {
                        updatedCp.mediaPlayer.seekTo(0)
                        if (!currentState.pause) {
                            updatedCp.mediaPlayer.start()
                        }
                    } catch (e: Exception) {
                        logger.warn(e) { "MediaPlayer failed to seek/start at beginning, will recreate" }
                        recreateNeeded = true
                    }
                    ZERO
                }
                is Position.Specific -> {
                    val ms = position.time.inWholeMilliseconds.toInt().coerceAtLeast(0)
                    try {
                        updatedCp.mediaPlayer.seekTo(ms)
                        if (!currentState.pause && !updatedCp.mediaPlayer.isPlaying) {
                            updatedCp.mediaPlayer.start()
                        }
                    } catch (e: Exception) {
                        logger.warn(e) { "MediaPlayer failed to seek/start at $ms ms, will recreate" }
                        recreateNeeded = true
                    }
                    position.time
                }
                Position.Current -> {
                    if (!currentState.pause) {
                        try {
                            if (!updatedCp.mediaPlayer.isPlaying) {
                                updatedCp.mediaPlayer.start()
                            }
                        } catch (e: Exception) {
                            logger.warn(e) { "MediaPlayer failed to resume, will recreate" }
                            recreateNeeded = true
                        }
                    }
                    currentState.queryMediaPlayerPosition(Clock.System.now())
                }
            }

            if (recreateNeeded) {
                releaseCurrent(currentCp)
                val prepared = createAndPrepareMediaPlayer(newSong, currentState.level, newPosDuration)
                if (prepared != null) {
                    if (!currentState.pause) {
                        try {
                            prepared.mediaPlayer.start()
                        } catch (_: Exception) {
                        }
                    }
                    return currentState.copy(
                        currentlyPlaying = prepared.copy(queue = newQueue),
                        position = PositionState(newPosDuration),
                    )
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
        // Run MediaPlayer commands on Dispatchers.IO so MediaPlayer JNI/Binder operations never block the Main UI thread
        coroutineScope.launch(Dispatchers.IO) {
            var state = State.initial
            for (cmd in commandChannel) {
                val prevSongKey = state.currentlyPlaying?.queue?.currentSongKey
                val prevPause = state.pause
                state = when (cmd) {
                    is PlayerCommand.TransformQueue -> {
                        val (newQueue, newPos) = cmd.transformation(state.currentlyPlaying?.queue)
                        applyQueueChange(state, newQueue, newPos)
                    }
                    is PlayerCommand.Play -> {
                        state.currentlyPlaying?.mediaPlayer?.let { mp ->
                            try {
                                if (!mp.isPlaying) mp.start()
                            } catch (_: Exception) {
                            }
                        }
                        val pos = state.queryMediaPlayerPosition(Clock.System.now())
                        state.copy(pause = false, position = PositionState(pos))
                    }
                    is PlayerCommand.Pause -> {
                        val pos = state.queryMediaPlayerPosition(Clock.System.now())
                        state.currentlyPlaying?.mediaPlayer?.let { mp ->
                            try {
                                if (mp.isPlaying) mp.pause()
                            } catch (_: Exception) {
                            }
                        }
                        state.copy(pause = true, position = PositionState(pos))
                    }
                    is PlayerCommand.SeekingStart -> state.copy(seeking = true)
                    is PlayerCommand.SeekDone -> {
                        val pos = state.queryMediaPlayerPosition(Clock.System.now())
                        state.copy(seeking = false, position = PositionState(pos))
                    }
                    is PlayerCommand.EnterLowLatencyMode -> state.copy(lowLatencyMode = true)
                    is PlayerCommand.ExitLowLatencyMode -> state.copy(lowLatencyMode = false)
                    is PlayerCommand.SetLevel -> {
                        val lvl = cmd.level.coerceIn(0f, 1f)
                        state.currentlyPlaying?.mediaPlayer?.let { mp ->
                            try {
                                mp.setVolume(lvl, lvl)
                            } catch (_: Exception) {
                            }
                        }
                        state.copy(level = lvl)
                    }
                    is PlayerCommand.WarmUp -> state
                    is PlayerCommand.TrackFinished -> {
                        val cp = state.currentlyPlaying
                        if (cp != null && !state.seeking) {
                            val (nextQueue, keepPlaying) = cp.queue.nextInQueue()
                            applyQueueChange(
                                state.copy(pause = state.pause || !keepPlaying),
                                nextQueue,
                                Position.Beginning
                            )
                        } else {
                            state
                        }
                    }
                }
                observableState = state
                val newSongKey = state.currentlyPlaying?.queue?.currentSongKey
                if (prevSongKey != newSongKey || prevPause != state.pause || cmd is PlayerCommand.SeekDone) {
                    updateMediaSessionAndService(state)
                }
            }
        }
    }
}
