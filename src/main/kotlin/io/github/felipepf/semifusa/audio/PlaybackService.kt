package io.github.felipepf.semifusa.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.session.MediaSession
import android.os.Build
import android.os.IBinder
import androidx.compose.ui.graphics.asAndroidBitmap
import io.github.felipepf.semifusa.AppState
import io.github.felipepf.semifusa.MainActivity
import io.github.felipepf.semifusa.R
import io.github.felipepf.semifusa.data.Song
import io.github.felipepf.semifusa.widget.CompactPlayerWidgetProvider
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
        private const val ACTION_UPDATE = "io.github.felipepf.semifusa.action.UPDATE"
        private const val ACTION_STOP = "io.github.felipepf.semifusa.action.STOP"

        @Volatile
        private var currentSong: Song? = null

        @Volatile
        private var currentIsPlaying: Boolean = false

        @Volatile
        private var currentSessionToken: MediaSession.Token? = null

        @Volatile
        private var isServiceStarted: Boolean = false

        fun getCurrentSong(): Song? = currentSong
        fun getIsPlaying(): Boolean = currentIsPlaying

        private fun ensureChannel(context: Context) {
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
            currentSong = song
            currentIsPlaying = isPlaying
            currentSessionToken = sessionToken

            // Always keep widgets in sync
            CompactPlayerWidgetProvider.updateAllWidgets(context, song, isPlaying)

            if (song == null) {
                if (isServiceStarted) {
                    isServiceStarted = false
                    try {
                        context.stopService(Intent(context, PlaybackService::class.java))
                    } catch (_: Exception) {
                    }
                }
                return
            }

            if (isPlaying && !isServiceStarted) {
                isServiceStarted = true
                val intent = Intent(context, PlaybackService::class.java).apply {
                    action = ACTION_UPDATE
                }
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(intent)
                    } else {
                        context.startService(intent)
                    }
                } catch (_: Exception) {
                }
            } else if (isServiceStarted) {
                try {
                    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    nm?.notify(
                        NOTIFICATION_ID,
                        buildPlaybackNotification(context, song, isPlaying, sessionToken)
                    )
                } catch (_: Exception) {
                }
            }
        }
    }
}
