package io.github.felipepf.semifusa.audio

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.media.session.MediaSession
import android.os.Build
import android.os.IBinder
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.core.content.ContextCompat
import io.github.felipepf.semifusa.AppContextHolder
import io.github.felipepf.semifusa.AppState
import io.github.felipepf.semifusa.MainActivity
import io.github.felipepf.semifusa.R
import io.github.felipepf.semifusa.data.Song
import io.github.felipepf.semifusa.data.SongKey
import io.github.felipepf.semifusa.utils.Preferences
import io.github.felipepf.semifusa.widget.CompactPlayerWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class PlaybackService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        when (action) {
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            CompactPlayerWidgetProvider.ACTION_PLAY_PAUSE -> {
                handleWidgetPlayPause()
                return START_NOT_STICKY
            }
            CompactPlayerWidgetProvider.ACTION_NEXT -> {
                handleWidgetNext()
                return START_NOT_STICKY
            }
            CompactPlayerWidgetProvider.ACTION_PREVIOUS -> {
                handleWidgetPrevious()
                return START_NOT_STICKY
            }
        }

        val notification = buildPlaybackNotification(
            context = this,
            song = currentSong,
            isPlaying = currentIsPlaying,
            sessionToken = currentSessionToken,
        )

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
        }

        return START_STICKY
    }

    private fun handleWidgetPlayPause() {
        AppState.appScope.launch {
            try {
                val player = AppState.player
                if (currentIsPlaying) {
                    player.pause()
                } else {
                    player.play()
                }
            } catch (_: Exception) {}
        }
    }

    private fun handleWidgetNext() {
        AppState.appScope.launch {
            try {
                val player = AppState.player
                player.transformQueue { q -> q?.next() to Position.Beginning }
                player.play()
            } catch (_: Exception) {}
        }
    }

    private fun handleWidgetPrevious() {
        AppState.appScope.launch {
            try {
                val player = AppState.player
                player.transformQueue { q -> q?.previous() to Position.Beginning }
                player.play()
            } catch (_: Exception) {}
        }
    }

    companion object {
        private const val CHANNEL_ID = "semifusa_playback"
        private const val NOTIFICATION_ID = 1001
        private const val TRACK_CHANGE_CHANNEL_ID = "semifusa_track_change_popup"
        private const val TRACK_CHANGE_NOTIFICATION_ID = 1002
        private const val TRACK_CHANGE_TIMEOUT_MS = 4500L
        private const val ACTION_UPDATE = "io.github.felipepf.semifusa.action.UPDATE"
        private const val ACTION_STOP = "io.github.felipepf.semifusa.action.STOP"

        @Volatile
        private var currentSong: Song? = null

        @Volatile
        private var lastSeenSongKey: SongKey? = null

        @Volatile
        private var currentIsPlaying: Boolean = false

        @Volatile
        private var currentSessionToken: MediaSession.Token? = null

        @Volatile
        private var isServiceStarted: Boolean = false

        fun getCurrentSong(): Song? = currentSong
        fun getIsPlaying(): Boolean = currentIsPlaying

        @OptIn(ExperimentalCoroutinesApi::class)
        private val serviceIoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

        @Volatile
        private var playbackChannelCreated = false

        @Volatile
        private var trackChangeChannelCreated = false

        private fun ensureChannel(context: Context) {
            if (playbackChannelCreated) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        "Playback",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Media playback controls"
                        setShowBadge(false)
                    }
                    nm.createNotificationChannel(channel)
                }
            }
            playbackChannelCreated = true
        }

        private fun ensureTrackChangeChannel(context: Context) {
            if (trackChangeChannelCreated) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                if (nm.getNotificationChannel(TRACK_CHANGE_CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        TRACK_CHANGE_CHANNEL_ID,
                        context.getString(R.string.popup_track_change_title),
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = context.getString(R.string.popup_track_change_desc)
                        setSound(null, null)
                        enableVibration(false)
                        enableLights(false)
                        setShowBadge(false)
                    }
                    nm.createNotificationChannel(channel)
                }
            }
            trackChangeChannelCreated = true
        }

        fun dismissTrackChangePopup(context: Context) {
            TrackChangeOverlay.dismiss()
            try {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(TRACK_CHANGE_NOTIFICATION_ID)
            } catch (_: Exception) {
            }
        }

        private fun maybePostTrackChangePopup(context: Context, song: Song) {
            if (AppContextHolder.isAppInForeground) return
            if (!Preferences.backgroundTrackChangePopup.get()) return

            // Prefer custom floating overlay (zero app logo, album art on right) when permission is granted
            if (TrackChangeOverlay.canDrawOverlays(context)) {
                TrackChangeOverlay.show(context, song)
                return
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) return
            }

            ensureTrackChangeChannel(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val contentPendingIntent = PendingIntent.getActivity(
                context,
                1002,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(context, TRACK_CHANGE_CHANNEL_ID)
                    .setTimeoutAfter(TRACK_CHANGE_TIMEOUT_MS)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(context)
                    .setPriority(Notification.PRIORITY_HIGH)
            }

            val artistName = song.artist.name.trim()
            val albumTitle = song.album.title.trim()
            val subtitle = when {
                artistName.isNotEmpty() && albumTitle.isNotEmpty() -> "$artistName • $albumTitle"
                artistName.isNotEmpty() -> artistName
                else -> albumTitle
            }

            val views = RemoteViews(context.packageName, R.layout.notification_track_change).apply {
                setTextViewText(R.id.notif_now_playing, context.getString(R.string.popup_track_change_now_playing))
                setTextViewText(R.id.notif_track_title, song.title)
                if (subtitle.isNotEmpty()) {
                    setViewVisibility(R.id.notif_track_subtitle, View.VISIBLE)
                    setTextViewText(R.id.notif_track_subtitle, subtitle)
                } else {
                    setViewVisibility(R.id.notif_track_subtitle, View.GONE)
                }

                val coverBitmap = song.cover?.previewImage?.let { img ->
                    try {
                        createRoundedCoverBitmap(img.asAndroidBitmap(), sizePx = 144, radiusPx = 22f)
                    } catch (_: Exception) {
                        null
                    }
                }
                if (coverBitmap != null) {
                    setViewVisibility(R.id.notif_album_cover, View.VISIBLE)
                    setImageViewBitmap(R.id.notif_album_cover, coverBitmap)
                } else {
                    setViewVisibility(R.id.notif_album_cover, View.GONE)
                }
            }

            builder
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(song.title)
                .setContentText(subtitle)
                .setCustomContentView(views)
                .setCustomHeadsUpContentView(views)
                .setContentIntent(contentPendingIntent)
                .setAutoCancel(true)
                .setOnlyAlertOnce(false)
                .setCategory(Notification.CATEGORY_STATUS)
                .setVisibility(Notification.VISIBILITY_PUBLIC)

            try {
                nm.notify(TRACK_CHANGE_NOTIFICATION_ID, builder.build())
            } catch (_: Exception) {
            }
        }

        private fun createRoundedCoverBitmap(source: Bitmap, sizePx: Int, radiusPx: Float): Bitmap {
            val scaled = Bitmap.createScaledBitmap(source, sizePx, sizePx, true)
            val output = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(output)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            }
            canvas.drawRoundRect(RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()), radiusPx, radiusPx, paint)
            if (scaled !== source) {
                scaled.recycle()
            }
            return output
        }

        private fun buildPlaybackNotification(
            context: Context,
            song: Song?,
            isPlaying: Boolean,
            sessionToken: MediaSession.Token?,
        ): Notification {
            ensureChannel(context)

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val contentPendingIntent = PendingIntent.getActivity(
                context,
                0,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(context, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(context)
            }

            builder
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(song?.title ?: context.getString(R.string.app_name))
                .setContentText(song?.artist?.name ?: "")
                .setSubText(song?.album?.title ?: "")
                .setContentIntent(contentPendingIntent)
                .setOngoing(isPlaying)
                .setVisibility(Notification.VISIBILITY_PUBLIC)

            song?.cover?.previewImage?.let { img ->
                try {
                    builder.setLargeIcon(img.asAndroidBitmap())
                } catch (_: Exception) {
                }
            }

            val style = Notification.MediaStyle()
            if (sessionToken != null) {
                style.setMediaSession(sessionToken)
            }
            builder.setStyle(style)

            return builder.build()
        }

        fun updatePlaybackState(
            context: Context,
            song: Song?,
            isPlaying: Boolean,
            sessionToken: MediaSession.Token?,
        ) {
            val previousKey = lastSeenSongKey
            val nextKey = song?.uniqueKey
            currentSong = song
            currentIsPlaying = isPlaying
            currentSessionToken = sessionToken
            lastSeenSongKey = nextKey

            val appCtx = context.applicationContext
            val shouldStartForeground = song != null && isPlaying && !isServiceStarted
            val shouldStopService = song == null && isServiceStarted
            val shouldUpdateNotification = song != null && !shouldStartForeground && isServiceStarted
            val shouldShowPopup = song != null && isPlaying && nextKey != previousKey

            if (shouldStopService) {
                isServiceStarted = false
            } else if (shouldStartForeground) {
                isServiceStarted = true
            }

            // Offload widget IPC, notification builds, and overlay bitmap prep off the Main Thread
            serviceIoScope.launch {
                try {
                    CompactPlayerWidgetProvider.updateAllWidgets(appCtx, song, isPlaying)
                } catch (_: Exception) {
                }

                if (shouldShowPopup && song != null) {
                    maybePostTrackChangePopup(appCtx, song)
                }

                when {
                    shouldStopService -> {
                        try {
                            appCtx.stopService(Intent(appCtx, PlaybackService::class.java))
                        } catch (_: Exception) {
                        }
                    }
                    shouldStartForeground -> {
                        val intent = Intent(appCtx, PlaybackService::class.java).apply {
                            action = ACTION_UPDATE
                        }
                        try {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                appCtx.startForegroundService(intent)
                            } else {
                                appCtx.startService(intent)
                            }
                        } catch (_: Exception) {
                        }
                    }
                    shouldUpdateNotification && song != null -> {
                        try {
                            val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                            nm?.notify(
                                NOTIFICATION_ID,
                                buildPlaybackNotification(appCtx, song, isPlaying, sessionToken)
                            )
                        } catch (_: Exception) {
                        }
                    }
                }
            }
        }
    }
}
