package io.github.felipepf.semifusa.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.asAndroidBitmap
import io.github.felipepf.semifusa.AppContextHolder
import io.github.felipepf.semifusa.MainActivity
import io.github.felipepf.semifusa.R
import io.github.felipepf.semifusa.audio.PlaybackService
import io.github.felipepf.semifusa.data.Song
import io.github.felipepf.semifusa.utils.Preferences

class CompactPlayerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        if (AppContextHolder.appContext == null) {
            AppContextHolder.appContext = context.applicationContext
        }
        val song = PlaybackService.getCurrentSong()
        val isPlaying = PlaybackService.getIsPlaying()
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId, song, isPlaying)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (AppContextHolder.appContext == null) {
            AppContextHolder.appContext = context.applicationContext
        }
        super.onReceive(context, intent)
        val action = intent.action ?: return
        when (action) {
            ACTION_PLAY_PAUSE, ACTION_NEXT, ACTION_PREVIOUS -> {
                val serviceIntent = Intent(context, PlaybackService::class.java).apply {
                    this.action = action
                }
                try {
                    context.startService(serviceIntent)
                } catch (_: Exception) {}
            }
        }
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "io.github.felipepf.semifusa.widget.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "io.github.felipepf.semifusa.widget.ACTION_NEXT"
        const val ACTION_PREVIOUS = "io.github.felipepf.semifusa.widget.ACTION_PREVIOUS"

        fun updateAllWidgets(context: Context, song: Song?, isPlaying: Boolean) {
            val appWidgetManager = AppWidgetManager.getInstance(context) ?: return
            val componentName = ComponentName(context, CompactPlayerWidgetProvider::class.java)
            val appWidgetIds = try {
                appWidgetManager.getAppWidgetIds(componentName)
            } catch (_: Exception) {
                intArrayOf()
            }
            if (appWidgetIds.isEmpty()) return

            for (widgetId in appWidgetIds) {
                updateWidget(context, appWidgetManager, widgetId, song, isPlaying)
            }
        }

        private fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            widgetId: Int,
            song: Song?,
            isPlaying: Boolean
        ) {
            if (AppContextHolder.appContext == null) {
                AppContextHolder.appContext = context.applicationContext
            }
            val views = RemoteViews(context.packageName, R.layout.widget_player_compact)

            val theme = Preferences.widgetTheme.get()
            val showCover = Preferences.widgetShowCover.get()
            val coverShape = Preferences.widgetCoverShape.get()
            val showFormat = Preferences.widgetShowFormat.get()
            val showNav = Preferences.widgetShowNavButtons.get()

            // 1. Theme-driven styling (zero duplication, 100% bit-scrubbed)
            views.setInt(R.id.widget_root, "setBackgroundResource", theme.bgDrawableRes)
            views.setTextColor(R.id.widget_title, theme.titleColorInt)
            views.setTextColor(R.id.widget_artist, theme.artistColorInt)
            views.setTextColor(R.id.widget_format, theme.badgeTextColorInt)

            // Dynamic icon tinting across all themes
            views.setImageViewResource(R.id.widget_btn_previous, R.drawable.ic_widget_previous)
            views.setInt(R.id.widget_btn_previous, "setColorFilter", theme.iconColorInt)
            views.setImageViewResource(R.id.widget_btn_next, R.drawable.ic_widget_next)
            views.setInt(R.id.widget_btn_next, "setColorFilter", theme.iconColorInt)
            views.setImageViewResource(
                R.id.widget_btn_play_pause,
                if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
            )
            views.setInt(R.id.widget_btn_play_pause, "setColorFilter", theme.iconColorInt)
            views.setInt(R.id.widget_btn_play_pause, "setBackgroundResource", theme.playBgDrawableRes)

            // Open app on click
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openAppPendingIntent = PendingIntent.getActivity(
                context,
                0,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openAppPendingIntent)
            views.setOnClickPendingIntent(R.id.widget_info_container, openAppPendingIntent)
            views.setOnClickPendingIntent(R.id.widget_album_art, openAppPendingIntent)

            // Track Title & Artist
            val titleText = song?.title?.takeIf { it.isNotBlank() } ?: context.getString(R.string.app_name)
            val artistText = song?.artist?.name?.takeIf { it.isNotBlank() } ?: context.getString(R.string.empty_queue)
            views.setTextViewText(R.id.widget_title, titleText)
            views.setTextViewText(R.id.widget_artist, artistText)

            // Audio Format Badge (shared logic via WidgetManager)
            if (showFormat && song != null) {
                views.setTextViewText(R.id.widget_format, WidgetManager.resolveFormatBadge(song))
                views.setViewVisibility(R.id.widget_format, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.widget_format, View.GONE)
            }

            // Nav buttons visibility
            val navVisibility = if (showNav) View.VISIBLE else View.GONE
            views.setViewVisibility(R.id.widget_btn_previous, navVisibility)
            views.setViewVisibility(R.id.widget_btn_next, navVisibility)

            views.setContentDescription(
                R.id.widget_btn_play_pause,
                context.getString(if (isPlaying) R.string.action_pause else R.string.action_play)
            )

            // Album Cover (cached & transformed via WidgetManager)
            if (!showCover) {
                views.setViewVisibility(R.id.widget_album_art, View.GONE)
            } else {
                views.setViewVisibility(R.id.widget_album_art, View.VISIBLE)
                val coverBitmap = song?.cover?.previewImage?.let { img ->
                    try {
                        WidgetManager.getTransformedCover(img.asAndroidBitmap(), coverShape)
                    } catch (_: Exception) {
                        null
                    }
                }

                if (coverBitmap != null) {
                    views.setImageViewBitmap(R.id.widget_album_art, coverBitmap)
                } else {
                    WidgetManager.clearCoverCache()
                    val logoBitmap = try {
                        BitmapFactory.decodeResource(context.resources, R.drawable.ic_app_logo)?.let {
                            WidgetManager.getTransformedCover(it, coverShape)
                        }
                    } catch (_: Exception) {
                        null
                    }
                    if (logoBitmap != null) {
                        views.setImageViewBitmap(R.id.widget_album_art, logoBitmap)
                    } else {
                        views.setImageViewResource(R.id.widget_album_art, R.drawable.ic_app_logo)
                    }
                }
            }

            // Button actions
            views.setOnClickPendingIntent(
                R.id.widget_btn_play_pause,
                createWidgetActionPendingIntent(context, ACTION_PLAY_PAUSE, 101)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_previous,
                createWidgetActionPendingIntent(context, ACTION_PREVIOUS, 102)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_next,
                createWidgetActionPendingIntent(context, ACTION_NEXT, 103)
            )

            try {
                appWidgetManager.updateAppWidget(widgetId, views)
            } catch (_: Exception) {}
        }

        private fun createWidgetActionPendingIntent(
            context: Context,
            action: String,
            requestCode: Int
        ): PendingIntent {
            val intent = Intent(context, CompactPlayerWidgetProvider::class.java).apply {
                this.action = action
            }
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
