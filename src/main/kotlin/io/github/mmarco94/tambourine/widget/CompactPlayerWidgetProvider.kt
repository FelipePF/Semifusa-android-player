package io.github.mmarco94.tambourine.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.asAndroidBitmap
import io.github.mmarco94.tambourine.MainActivity
import io.github.mmarco94.tambourine.R
import io.github.mmarco94.tambourine.audio.PlaybackService
import io.github.mmarco94.tambourine.data.Song
import io.github.mmarco94.tambourine.utils.Preferences
import io.github.mmarco94.tambourine.utils.WidgetCoverShape
import io.github.mmarco94.tambourine.utils.WidgetTheme
import kotlin.io.path.extension
import kotlin.math.min

class CompactPlayerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val song = PlaybackService.getCurrentSong()
        val isPlaying = PlaybackService.getIsPlaying()
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId, song, isPlaying)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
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
        const val ACTION_PLAY_PAUSE = "io.github.mmarco94.tambourine.widget.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "io.github.mmarco94.tambourine.widget.ACTION_NEXT"
        const val ACTION_PREVIOUS = "io.github.mmarco94.tambourine.widget.ACTION_PREVIOUS"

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

        private var lastCoverSource: Bitmap? = null
        private var lastRoundedCover: Bitmap? = null
        private var lastCoverShape: WidgetCoverShape? = null

        private fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            widgetId: Int,
            song: Song?,
            isPlaying: Boolean
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_player_compact)

            val theme = Preferences.widgetTheme.get()
            val showCover = Preferences.widgetShowCover.get()
            val coverShape = Preferences.widgetCoverShape.get()
            val showFormat = Preferences.widgetShowFormat.get()
            val showNav = Preferences.widgetShowNavButtons.get()

            // 1. Background and colors based on theme
            val (bgRes, isLight) = when (theme) {
                WidgetTheme.TRANSLUCENT -> Pair(R.drawable.widget_bg_translucent, false)
                WidgetTheme.AMOLED -> Pair(R.drawable.widget_bg_amoled, false)
                WidgetTheme.DARK -> Pair(R.drawable.widget_bg_dark, false)
                WidgetTheme.LIGHT -> Pair(R.drawable.widget_bg_light, true)
                WidgetTheme.BLACK -> Pair(R.drawable.widget_bg_black, false)
            }
            views.setInt(R.id.widget_root, "setBackgroundResource", bgRes)

            if (isLight) {
                views.setTextColor(R.id.widget_title, 0xFF1C1B1F.toInt())
                views.setTextColor(R.id.widget_artist, 0x991C1B1F.toInt())
                views.setTextColor(R.id.widget_format, 0xFF8F5800.toInt())
                views.setImageViewResource(R.id.widget_btn_previous, R.drawable.ic_widget_previous_dark)
                views.setImageViewResource(R.id.widget_btn_next, R.drawable.ic_widget_next_dark)
                views.setImageViewResource(
                    R.id.widget_btn_play_pause,
                    if (isPlaying) R.drawable.ic_widget_pause_dark else R.drawable.ic_widget_play_dark
                )
                views.setInt(R.id.widget_btn_play_pause, "setBackgroundResource", R.drawable.widget_play_bg_dark)
            } else {
                views.setTextColor(R.id.widget_title, 0xFFFFFFFF.toInt())
                views.setTextColor(R.id.widget_artist, 0xB3FFFFFF.toInt())
                views.setTextColor(R.id.widget_format, 0xFFFFD700.toInt())
                views.setImageViewResource(R.id.widget_btn_previous, R.drawable.ic_widget_previous)
                views.setImageViewResource(R.id.widget_btn_next, R.drawable.ic_widget_next)
                views.setImageViewResource(
                    R.id.widget_btn_play_pause,
                    if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
                )
                views.setInt(R.id.widget_btn_play_pause, "setBackgroundResource", R.drawable.widget_play_bg)
            }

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

            // Audio Format Badge
            if (showFormat && song != null) {
                val ext = song.file.extension.trim().uppercase()
                val badgeText = when (ext) {
                    "FLAC" -> "FLAC"
                    "MP3" -> "MP3"
                    "WAV" -> "WAV"
                    "M4A", "AAC" -> "AAC"
                    "OGG" -> "OGG"
                    "OPUS" -> "OPUS"
                    "ALAC" -> "ALAC"
                    "AIFF" -> "AIFF"
                    else -> if (ext.isNotEmpty()) ext else "AUDIO"
                }
                views.setTextViewText(R.id.widget_format, badgeText)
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

            // Album Cover
            if (!showCover) {
                views.setViewVisibility(R.id.widget_album_art, View.GONE)
            } else {
                views.setViewVisibility(R.id.widget_album_art, View.VISIBLE)
                val coverBitmap = song?.cover?.previewImage?.let { img ->
                    try {
                        val rawBitmap = img.asAndroidBitmap()
                        val cached = lastRoundedCover
                        if (lastCoverSource === rawBitmap && cached != null && !cached.isRecycled && lastCoverShape == coverShape) {
                            cached
                        } else {
                            val processed = when (coverShape) {
                                WidgetCoverShape.ROUNDED -> getRoundedCornerBitmap(rawBitmap, 24f)
                                WidgetCoverShape.CIRCLE -> getCircleBitmap(rawBitmap)
                                WidgetCoverShape.SQUARE -> rawBitmap
                            }
                            lastCoverSource = rawBitmap
                            lastRoundedCover = processed
                            lastCoverShape = coverShape
                            processed
                        }
                    } catch (_: Exception) {
                        null
                    }
                }

                if (coverBitmap != null) {
                    views.setImageViewBitmap(R.id.widget_album_art, coverBitmap)
                } else {
                    lastCoverSource = null
                    lastRoundedCover = null
                    views.setImageViewResource(R.id.widget_album_art, R.drawable.ic_widget_default_cover)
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

        private fun getRoundedCornerBitmap(bitmap: Bitmap, cornerRadius: Float): Bitmap {
            val output = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(output)
            val paint = Paint().apply {
                isAntiAlias = true
                isFilterBitmap = true
            }
            val rect = Rect(0, 0, bitmap.width, bitmap.height)
            val rectF = RectF(rect)

            canvas.drawARGB(0, 0, 0, 0)
            canvas.drawRoundRect(rectF, cornerRadius, cornerRadius, paint)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            canvas.drawBitmap(bitmap, rect, rect, paint)
            return output
        }

        private fun getCircleBitmap(bitmap: Bitmap): Bitmap {
            val size = min(bitmap.width, bitmap.height)
            val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(output)
            val paint = Paint().apply {
                isAntiAlias = true
                isFilterBitmap = true
            }
            val radius = size / 2f
            canvas.drawARGB(0, 0, 0, 0)
            canvas.drawCircle(radius, radius, radius, paint)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            val srcRect = Rect((bitmap.width - size) / 2, (bitmap.height - size) / 2, (bitmap.width + size) / 2, (bitmap.height + size) / 2)
            val dstRect = Rect(0, 0, size, size)
            canvas.drawBitmap(bitmap, srcRect, dstRect, paint)
            return output
        }
    }
}
