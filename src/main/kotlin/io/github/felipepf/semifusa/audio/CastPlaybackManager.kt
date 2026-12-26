package io.github.felipepf.semifusa.audio

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.MediaTrack
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastReasonCodes
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import com.google.android.gms.common.images.WebImage
import io.github.felipepf.semifusa.AppContextHolder
import io.github.felipepf.semifusa.AppState
import io.github.felipepf.semifusa.BuildConfig
import io.github.felipepf.semifusa.data.Lyrics
import io.github.felipepf.semifusa.data.OnlineLyricsRepository
import io.github.felipepf.semifusa.data.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.io.path.extension
import kotlin.time.Clock

@Immutable
data class CastDeviceItem(
    val id: String,
    val name: String,
    val description: String,
    val isSelected: Boolean,
)

@Immutable
data class CastUiState(
    val isAvailable: Boolean = true,
    val isScanning: Boolean = false,
    val isConnecting: Boolean = false,
    val isConnected: Boolean = false,
    val connectedDeviceName: String = "",
    val discoveredDevices: List<CastDeviceItem> = emptyList(),
    val currentSong: Song? = null,
    val remoteTitle: String = "",
    val remoteArtist: String = "",
    val remoteIsPlaying: Boolean = false,
    val remotePositionMs: Long = 0L,
    val remoteDurationMs: Long = 0L,
    val remoteVolume: Float = 0.5f,
    val errorMessage: String? = null,
)

object CastPlaybackManager {
    private const val TAG = "CastPlaybackManager"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val castInitExecutor = Executors.newSingleThreadExecutor()

    private val _state = MutableStateFlow(CastUiState())
    val state: StateFlow<CastUiState> = _state.asStateFlow()

    private var castContext: CastContext? = null
    private var mediaRouter: MediaRouter? = null
    private var routeSelector: MediaRouteSelector? = null
    @Volatile
    private var activeSession: CastSession? = null
    private var isInitialized = false
    private var isDiscoveryActive = false
    private var isReconnectingRoute = false
    private var pendingRouteId: String? = null
    private var lastCastSongKey: Any? = null
    private var handledFinishedContentId: String? = null
    private var syncJob: Job? = null
    private var connectTimeoutJob: Job? = null

    val isConnected: Boolean
        get() = activeSession?.isConnected == true

    private val routeCallback = object : MediaRouter.Callback() {
        override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) {
            refreshDiscoveredRoutes()
        }

        override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) {
            refreshDiscoveredRoutes()
        }

        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) {
            refreshDiscoveredRoutes()
        }

        override fun onRouteSelected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) {
            refreshDiscoveredRoutes()
        }

        override fun onRouteUnselected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) {
            if (!isConnected && !isReconnectingRoute && _state.value.isConnecting) {
                connectTimeoutJob?.cancel()
                connectTimeoutJob = null
                _state.update { it.copy(isConnecting = false) }
            }
            refreshDiscoveredRoutes()
        }
    }

    private val remoteMediaCallback = object : RemoteMediaClient.Callback() {
        override fun onStatusUpdated() {
            syncFromRemoteClient()
        }

        override fun onMetadataUpdated() {
            syncFromRemoteClient()
        }
    }

    private val sessionListener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarting(session: CastSession) {
            _state.update {
                it.copy(
                    isConnecting = true,
                    errorMessage = null,
                )
            }
        }

        override fun onSessionStarted(session: CastSession, sessionId: String) {
            onCastSessionReady(session)
        }

        override fun onSessionStartFailed(session: CastSession, error: Int) {
            connectTimeoutJob?.cancel()
            connectTimeoutJob = null
            unselectStaleCastRoute()
            val detail = describeCastError(error)
            _state.update {
                it.copy(
                    isConnecting = false,
                    isConnected = false,
                    errorMessage = detail,
                )
            }
            refreshDiscoveredRoutes()
        }

        override fun onSessionEnding(session: CastSession) {
            detachRemoteCallbacks(session)
        }

        override fun onSessionEnded(session: CastSession, error: Int) {
            onCastSessionEnded()
        }

        override fun onSessionResuming(session: CastSession, sessionId: String) {
            _state.update { it.copy(isConnecting = true) }
        }

        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) {
            onCastSessionReady(session)
        }

        override fun onSessionResumeFailed(session: CastSession, error: Int) {
            onCastSessionEnded()
        }

        override fun onSessionSuspended(session: CastSession, reason: Int) {
            _state.update { it.copy(isConnecting = true) }
        }
    }

    fun ensureInitialized(context: Context? = AppContextHolder.appContext) {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            scope.launch(Dispatchers.Main) { ensureInitialized(context) }
            return
        }
        if (isInitialized) return
        val appCtx = context?.applicationContext ?: return
        isInitialized = true

        val receiverAppId = BuildConfig.CAST_RECEIVER_APP_ID.ifBlank {
            CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID
        }
        routeSelector = MediaRouteSelector.Builder()
            .addControlCategory(CastMediaControlIntent.categoryForCast(receiverAppId))
            .build()

        mediaRouter = try {
            MediaRouter.getInstance(appCtx)
        } catch (e: Throwable) {
            Log.w(TAG, "MediaRouter unavailable", e)
            null
        }

        try {
            CastContext.getSharedInstance(appCtx, castInitExecutor)
                .addOnSuccessListener { ctx ->
                    castContext = ctx
                    ctx.mergedSelector?.let { merged ->
                        routeSelector = merged
                        if (isDiscoveryActive) {
                            try {
                                mediaRouter?.removeCallback(routeCallback)
                                mediaRouter?.addCallback(
                                    merged,
                                    routeCallback,
                                    MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN,
                                )
                            } catch (_: Throwable) {
                            }
                        }
                    }
                    ctx.sessionManager.addSessionManagerListener(sessionListener, CastSession::class.java)
                    val existing = ctx.sessionManager.currentCastSession
                    if (existing != null && existing.isConnected) {
                        onCastSessionReady(existing)
                    } else {
                        _state.update { it.copy(isAvailable = true) }
                        refreshDiscoveredRoutes()
                        val pending = pendingRouteId
                        if (pending != null) {
                            pendingRouteId = null
                            connectToDevice(pending)
                        }
                    }
                }
                .addOnFailureListener { err ->
                    Log.w(TAG, "Google Cast SDK unavailable on this device", err)
                    pendingRouteId = null
                    _state.update { it.copy(isAvailable = false, isScanning = false, isConnecting = false) }
                }
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to init CastContext", e)
            pendingRouteId = null
            _state.update { it.copy(isAvailable = false, isScanning = false, isConnecting = false) }
        }
    }

    fun startDiscovery(context: Context? = AppContextHolder.appContext) {
        ensureInitialized(context)
        val router = mediaRouter ?: return
        val selector = routeSelector ?: return
        if (!isDiscoveryActive) {
            isDiscoveryActive = true
            try {
                router.addCallback(
                    selector,
                    routeCallback,
                    MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN,
                )
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to start MediaRouter scan", e)
            }
        }
        _state.update { it.copy(isScanning = true, errorMessage = null) }
        refreshDiscoveredRoutes()
    }

    fun stopDiscovery() {
        if (!isDiscoveryActive) return
        isDiscoveryActive = false
        try {
            mediaRouter?.removeCallback(routeCallback)
        } catch (_: Throwable) {
        }
        _state.update { it.copy(isScanning = false) }
    }

    fun connectToDevice(routeId: String) {
        val router = mediaRouter ?: return
        // Wait for CastContext to finish attaching its internal MediaRouter listener first
        if (castContext == null) {
            pendingRouteId = routeId
            _state.update { it.copy(isConnecting = true, errorMessage = null) }
            ensureInitialized()
            startConnectTimeout()
            return
        }

        val route = router.routes.firstOrNull { it.id == routeId } ?: return
        _state.update { it.copy(isConnecting = true, errorMessage = null) }
        startConnectTimeout()

        if (route.isSelected) {
            // Stale selected route from a previous failed handshake: unselect first so MediaRouter
            // actually triggers a fresh CastSession launch instead of silently doing a no-op.
            scope.launch {
                isReconnectingRoute = true
                try {
                    router.unselect(MediaRouter.UNSELECT_REASON_UNKNOWN)
                    delay(260L)
                    val freshRoute = router.routes.firstOrNull { it.id == routeId } ?: route
                    router.selectRoute(freshRoute)
                } catch (e: Throwable) {
                    Log.w(TAG, "Failed to re-select Cast route", e)
                    connectTimeoutJob?.cancel()
                    _state.update { it.copy(isConnecting = false, errorMessage = e.localizedMessage) }
                } finally {
                    isReconnectingRoute = false
                }
            }
            return
        }

        try {
            router.selectRoute(route)
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to select Cast route", e)
            connectTimeoutJob?.cancel()
            _state.update { it.copy(isConnecting = false, errorMessage = e.localizedMessage) }
        }
    }

    fun cancelConnecting() {
        connectTimeoutJob?.cancel()
        connectTimeoutJob = null
        pendingRouteId = null
        isReconnectingRoute = false
        try {
            castContext?.sessionManager?.endCurrentSession(true)
        } catch (_: Throwable) {
        }
        unselectStaleCastRoute()
        _state.update { it.copy(isConnecting = false, errorMessage = null) }
        refreshDiscoveredRoutes()
    }

    private fun startConnectTimeout() {
        connectTimeoutJob?.cancel()
        connectTimeoutJob = scope.launch {
            delay(20_000L)
            if (!isConnected && _state.value.isConnecting) {
                pendingRouteId = null
                isReconnectingRoute = false
                try {
                    castContext?.sessionManager?.endCurrentSession(true)
                } catch (_: Throwable) {
                }
                unselectStaleCastRoute()
                _state.update {
                    it.copy(
                        isConnecting = false,
                        errorMessage = "Cast timeout (receiver did not respond in 20s)",
                    )
                }
                refreshDiscoveredRoutes()
            }
        }
    }

    private fun unselectStaleCastRoute() {
        try {
            val router = mediaRouter ?: return
            if (!router.selectedRoute.isDefault) {
                router.unselect(MediaRouter.UNSELECT_REASON_UNKNOWN)
            }
        } catch (_: Throwable) {
        }
    }

    private fun describeCastError(error: Int): String {
        val reason = try {
            castContext?.getCastReasonCodeForCastStatusCode(error)
        } catch (_: Throwable) {
            null
        }
        val label = when (reason) {
            CastReasonCodes.CAST_TIMEOUT -> "Timeout"
            CastReasonCodes.APPLICATION_LAUNCH_ERROR -> "Receiver launch error"
            CastReasonCodes.RECEIVER_APP_NOT_RUNNING -> "Receiver not running"
            CastReasonCodes.NETWORK_ERROR -> "Network error"
            CastReasonCodes.CAST_SOCKET_ERROR -> "Socket error"
            CastReasonCodes.CAST_CANCELLED -> "Cancelled"
            CastReasonCodes.SESSION_START_FAILED -> "Session start failed"
            else -> "Cast error"
        }
        return "$label ($error)"
    }

    fun disconnect() {
        try {
            castContext?.sessionManager?.endCurrentSession(true)
        } catch (_: Throwable) {
        }
        try {
            mediaRouter?.let { r ->
                r.unselect(MediaRouter.UNSELECT_REASON_STOPPED)
            }
        } catch (_: Throwable) {
        }
        onCastSessionEnded()
    }

    fun castCurrentPlayerSongIfConnected() {
        val session = activeSession ?: return
        if (!session.isConnected) return
        val song = AppState.player.queue?.currentSong ?: return
        if (song.uniqueKey == lastCastSongKey) return
        castSong(song, startPositionMs = 0L, autoPlay = true)
    }

    fun castSong(song: Song, startPositionMs: Long = 0L, autoPlay: Boolean = true) {
        val session = activeSession ?: return
        if (!session.isConnected) return
        val remoteClient = session.remoteMediaClient ?: return

        lastCastSongKey = song.uniqueKey
        handledFinishedContentId = null

        scope.launch {
            val resolvedLyrics = withContext(Dispatchers.IO) {
                OnlineLyricsRepository.peekCached(song).lyrics ?: song.lyrics
            }
            val vttContent = buildWebVttFromLyrics(resolvedLyrics, song.length.inWholeMilliseconds)
            val urls = withContext(Dispatchers.IO) {
                LocalCastMediaServer.registerSong(song, lyricsVttContent = vttContent)
            }
            if (urls == null) {
                _state.update { it.copy(errorMessage = "Wi-Fi LAN IP unavailable") }
                return@launch
            }

            val customData = buildCustomCastPayload(song, resolvedLyrics)

            val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_MUSIC_TRACK).apply {
                putString(MediaMetadata.KEY_TITLE, song.title)
                putString(MediaMetadata.KEY_ARTIST, song.artist.name)
                putString(MediaMetadata.KEY_ALBUM_TITLE, song.album.title)
                if (urls.coverUrl != null) {
                    addImage(WebImage(Uri.parse(urls.coverUrl)))
                }
            }

            val durationMs = song.length.inWholeMilliseconds.coerceAtLeast(0L)
            val mediaInfoBuilder = MediaInfo.Builder(urls.audioUrl)
                .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
                .setContentType(urls.mimeType)
                .setMetadata(metadata)
                .setCustomData(customData)
            if (durationMs > 0L) {
                mediaInfoBuilder.setStreamDuration(durationMs)
            }
            if (urls.lyricsVttUrl != null) {
                val lyricsTrack = MediaTrack.Builder(1L, MediaTrack.TYPE_TEXT)
                    .setName("Lyrics")
                    .setSubtype(MediaTrack.SUBTYPE_SUBTITLES)
                    .setContentId(urls.lyricsVttUrl)
                    .setContentType("text/vtt")
                    .setLanguage("und")
                    .build()
                mediaInfoBuilder.setMediaTracks(listOf(lyricsTrack))
            }
            val mediaInfo = mediaInfoBuilder.build()

            val loadRequestBuilder = MediaLoadRequestData.Builder()
                .setMediaInfo(mediaInfo)
                .setAutoplay(autoPlay)
                .setCurrentTime(startPositionMs.coerceAtLeast(0L))
            if (urls.lyricsVttUrl != null) {
                loadRequestBuilder.setActiveTrackIds(longArrayOf(1L))
            }

            remoteClient.load(loadRequestBuilder.build())

            _state.update {
                it.copy(
                    currentSong = song,
                    remoteTitle = song.title,
                    remoteArtist = song.artist.name,
                    remoteIsPlaying = autoPlay,
                    remotePositionMs = startPositionMs.coerceAtLeast(0L),
                    remoteDurationMs = durationMs,
                    errorMessage = null,
                )
            }
            AppState.player.syncFromCast(isPlaying = autoPlay, positionMs = startPositionMs.coerceAtLeast(0L))
        }
    }

    fun play() {
        val client = activeSession?.remoteMediaClient ?: return
        client.play()
        _state.update { it.copy(remoteIsPlaying = true) }
    }

    fun pause() {
        val client = activeSession?.remoteMediaClient ?: return
        client.pause()
        _state.update { it.copy(remoteIsPlaying = false) }
    }

    fun togglePlayPause() {
        val client = activeSession?.remoteMediaClient ?: return
        if (client.isPlaying) {
            client.pause()
            AppState.player.syncFromCast(isPlaying = false, positionMs = _state.value.remotePositionMs)
        } else {
            client.play()
            AppState.player.syncFromCast(isPlaying = true, positionMs = _state.value.remotePositionMs)
        }
        syncFromRemoteClient()
    }

    fun seekTo(positionMs: Long) {
        val client = activeSession?.remoteMediaClient ?: return
        val clamped = positionMs.coerceAtLeast(0L)
        client.seek(
            com.google.android.gms.cast.MediaSeekOptions.Builder()
                .setPosition(clamped)
                .build()
        )
        _state.update { it.copy(remotePositionMs = clamped) }
        AppState.player.syncFromCast(isPlaying = _state.value.remoteIsPlaying, positionMs = clamped)
    }

    fun skipNext() {
        scope.launch {
            AppState.player.transformQueue { it?.next() to Position.Beginning }
        }
    }

    fun skipPrevious() {
        scope.launch {
            AppState.player.transformQueue { it?.previous() to Position.Beginning }
        }
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        try {
            activeSession?.volume = clamped.toDouble()
            _state.update { it.copy(remoteVolume = clamped) }
        } catch (_: Throwable) {
        }
    }

    fun refreshRemotePosition() {
        val session = activeSession ?: return
        if (!session.isConnected) return
        val client = session.remoteMediaClient ?: return
        val pos = client.approximateStreamPosition.coerceAtLeast(0L)
        val dur = client.streamDuration.takeIf { it > 0L } ?: _state.value.remoteDurationMs
        val vol = try { session.volume.toFloat().coerceIn(0f, 1f) } catch (_: Throwable) { _state.value.remoteVolume }
        _state.update {
            it.copy(
                remoteIsPlaying = client.isPlaying,
                remotePositionMs = pos,
                remoteDurationMs = dur,
                remoteVolume = vol,
            )
        }
        AppState.player.syncFromCast(isPlaying = client.isPlaying, positionMs = pos)
    }

    private fun buildWebVttFromLyrics(lyrics: Lyrics?, durationMs: Long): String? {
        val synced = lyrics as? Lyrics.Synchronized ?: return null
        val entries = synced.lines
        if (entries.isEmpty()) return null
        val sb = StringBuilder(entries.size * 48)
        sb.append("WEBVTT\n\n")
        for (i in entries.indices) {
            val startMs = entries[i].start.inWholeMilliseconds.coerceAtLeast(0L)
            val endMs = if (i + 1 < entries.size) {
                entries[i + 1].start.inWholeMilliseconds.coerceAtLeast(startMs + 500L)
            } else {
                durationMs.coerceAtLeast(startMs + 4000L)
            }
            val text = entries[i].content.trim()
            if (text.isEmpty()) continue
            sb.append(formatVttTime(startMs)).append(" --> ").append(formatVttTime(endMs)).append('\n')
            sb.append(text).append("\n\n")
        }
        return sb.toString()
    }

    private fun formatVttTime(ms: Long): String {
        val totalSec = ms / 1000L
        val millis = ms % 1000L
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return String.format(Locale.US, "%02d:%02d:%02d.%03d", hours, mins, secs, millis)
    }

    private fun buildCustomCastPayload(song: Song, lyrics: Lyrics?): JSONObject {
        val ext = song.file.extension.trim().uppercase(Locale.US).ifBlank { "AUDIO" }
        val isLossless = ext in setOf("FLAC", "ALAC", "WAV", "AIFF", "APE", "WV", "DSF", "DFF")
        val accentInt = song.cover?.colorPalette?.firstOrNull()?.let { c ->
            val r = (c.red * 255f).toInt().coerceIn(0, 255)
            val g = (c.green * 255f).toInt().coerceIn(0, 255)
            val b = (c.blue * 255f).toInt().coerceIn(0, 255)
            String.format(Locale.US, "#%02X%02X%02X", r, g, b)
        } ?: "#E14B6A"

        return JSONObject().apply {
            put("codec", ext)
            put("qualityTier", if (isLossless) "LOSSLESS" else "STANDARD")
            put("audioSpecs", if (isLossless) "$ext • Lossless Wi-Fi" else "$ext • Wi-Fi Cast")
            put("accentColor", accentInt)
            when (lyrics) {
                is Lyrics.Synchronized -> {
                    put("lyricsType", "synced")
                    val arr = JSONArray()
                    for (line in lyrics.lines) {
                        val txt = line.content.trim()
                        if (txt.isNotEmpty()) {
                            arr.put(
                                JSONObject().apply {
                                    put("t", line.start.inWholeMilliseconds)
                                    put("l", txt)
                                }
                            )
                        }
                    }
                    put("lyrics", arr)
                }
                is Lyrics.Plain -> {
                    put("lyricsType", "plain")
                    val arr = JSONArray()
                    lyrics.lyrics.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.forEach {
                        arr.put(it)
                    }
                    put("lyrics", arr)
                }
                else -> put("lyricsType", "none")
            }
        }
    }

    private fun onCastSessionReady(session: CastSession) {
        connectTimeoutJob?.cancel()
        connectTimeoutJob = null
        pendingRouteId = null
        activeSession = session
        session.remoteMediaClient?.registerCallback(remoteMediaCallback)

        val deviceName = session.castDevice?.friendlyName.orEmpty().ifBlank { "Chromecast" }
        val vol = try { session.volume.toFloat().coerceIn(0f, 1f) } catch (_: Throwable) { 0.5f }

        _state.update {
            it.copy(
                isConnecting = false,
                isConnected = true,
                connectedDeviceName = deviceName,
                remoteVolume = vol,
                errorMessage = null,
            )
        }

        // Immediately pause phone audio and hand off the currently loaded track to Cast
        val player = AppState.player
        val currentSong = player.queue?.currentSong
        val currentPosMs = if (currentSong != null) {
            player.position(Clock.System.now()).inWholeMilliseconds.coerceAtLeast(0L)
        } else 0L
        player.notifyCastModeChanged(connected = true, positionMs = currentPosMs)
        if (currentSong != null) {
            castSong(currentSong, startPositionMs = currentPosMs, autoPlay = true)
        }

        // Keep PlayerUI position & play/pause state synchronized with the Cast device
        syncJob?.cancel()
        syncJob = scope.launch {
            while (isActive && isConnected) {
                delay(1000L)
                val client = activeSession?.remoteMediaClient ?: continue
                val pos = client.approximateStreamPosition.coerceAtLeast(0L)
                val playing = client.isPlaying
                _state.update {
                    it.copy(
                        remoteIsPlaying = playing,
                        remotePositionMs = pos,
                        remoteDurationMs = client.streamDuration.takeIf { d -> d > 0L } ?: it.remoteDurationMs,
                    )
                }
                AppState.player.syncFromCast(isPlaying = playing, positionMs = pos)
            }
        }
    }

    private fun detachRemoteCallbacks(session: CastSession) {
        try {
            session.remoteMediaClient?.unregisterCallback(remoteMediaCallback)
        } catch (_: Throwable) {
        }
    }

    private fun onCastSessionEnded() {
        val lastPosMs = _state.value.remotePositionMs
        connectTimeoutJob?.cancel()
        connectTimeoutJob = null
        pendingRouteId = null
        syncJob?.cancel()
        syncJob = null
        activeSession?.let { detachRemoteCallbacks(it) }
        activeSession = null
        lastCastSongKey = null
        handledFinishedContentId = null
        LocalCastMediaServer.stop()
        AppState.player.notifyCastModeChanged(connected = false, positionMs = lastPosMs)
        _state.update {
            it.copy(
                isConnecting = false,
                isConnected = false,
                connectedDeviceName = "",
                currentSong = null,
                remoteTitle = "",
                remoteArtist = "",
                remoteIsPlaying = false,
                remotePositionMs = 0L,
                remoteDurationMs = 0L,
            )
        }
        refreshDiscoveredRoutes()
    }

    private fun syncFromRemoteClient() {
        val session = activeSession ?: return
        val client = session.remoteMediaClient ?: return
        val status = client.mediaStatus

        // Auto-advance queue when current track finishes on Chromecast
        if (status != null &&
            status.playerState == MediaStatus.PLAYER_STATE_IDLE &&
            status.idleReason == MediaStatus.IDLE_REASON_FINISHED
        ) {
            val contentId = status.mediaInfo?.contentId
            if (contentId != null && contentId != handledFinishedContentId) {
                handledFinishedContentId = contentId
                val queue = AppState.player.queue
                if (queue != null && queue.next().currentSong.uniqueKey != queue.currentSong.uniqueKey) {
                    skipNext()
                    return
                }
            }
        }

        val pos = client.approximateStreamPosition.coerceAtLeast(0L)
        val dur = client.streamDuration.takeIf { it > 0L } ?: _state.value.remoteDurationMs
        val vol = try { session.volume.toFloat().coerceIn(0f, 1f) } catch (_: Throwable) { _state.value.remoteVolume }

        _state.update {
            it.copy(
                remoteIsPlaying = client.isPlaying,
                remotePositionMs = pos,
                remoteDurationMs = dur,
                remoteVolume = vol,
            )
        }
        AppState.player.syncFromCast(isPlaying = client.isPlaying, positionMs = pos)
    }

    private fun refreshDiscoveredRoutes() {
        val router = mediaRouter ?: return
        val selector = routeSelector ?: return
        val items = router.routes
            .filter { route ->
                !route.isDefaultOrBluetooth &&
                    route.isEnabled &&
                    route.matchesSelector(selector)
            }
            .map { route ->
                CastDeviceItem(
                    id = route.id,
                    name = route.name.orEmpty(),
                    description = route.description.orEmpty(),
                    isSelected = route.isSelected,
                )
            }
            .sortedBy { it.name.lowercase() }

        _state.update { it.copy(discoveredDevices = items) }
    }
}
