package io.github.felipepf.semifusa.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import io.github.felipepf.semifusa.AppContextHolder
import io.github.felipepf.semifusa.MainActivity
import io.github.felipepf.semifusa.R
import io.github.felipepf.semifusa.data.DailyQuotes
import io.github.felipepf.semifusa.utils.Preferences
import java.util.Locale

class DailyQuoteWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        if (AppContextHolder.appContext == null) {
            AppContextHolder.appContext = context.applicationContext
        }
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (AppContextHolder.appContext == null) {
            AppContextHolder.appContext = context.applicationContext
        }
        super.onReceive(context, intent)
        when (intent.action) {
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            ACTION_REFRESH_QUOTE -> {
                updateAllWidgets(context)
            }
        }
    }

    companion object {
        const val ACTION_REFRESH_QUOTE = "io.github.felipepf.semifusa.widget.ACTION_REFRESH_QUOTE"

        fun updateAllWidgets(context: Context) {
            val appWidgetManager = AppWidgetManager.getInstance(context) ?: return
            val componentName = ComponentName(context, DailyQuoteWidgetProvider::class.java)
            val appWidgetIds = try {
                appWidgetManager.getAppWidgetIds(componentName)
            } catch (_: Exception) {
                intArrayOf()
            }
            if (appWidgetIds.isEmpty()) return

            for (widgetId in appWidgetIds) {
                updateWidget(context, appWidgetManager, widgetId)
            }
        }

        private fun resolveLocale(context: Context): Locale {
            val savedTag = try {
                context.getSharedPreferences("semifusa_prefs", Context.MODE_PRIVATE)
                    .getString("app_language", "")
                    .orEmpty()
            } catch (_: Exception) {
                ""
            }
            return if (savedTag.isNotBlank()) {
                Locale.forLanguageTag(savedTag)
            } else {
                Locale.getDefault()
            }
        }

        private fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            widgetId: Int,
        ) {
            if (AppContextHolder.appContext == null) {
                AppContextHolder.appContext = context.applicationContext
            }
            val views = RemoteViews(context.packageName, R.layout.widget_daily_quote)
            val theme = Preferences.widgetTheme.get()
            val quote = DailyQuotes.quoteOfTheDay()
            val locale = resolveLocale(context)
            val quoteText = quote.localizedText(locale)

            views.setInt(R.id.widget_quote_root, "setBackgroundResource", theme.bgDrawableRes)
            views.setTextColor(R.id.widget_quote_text, theme.titleColorInt)

            val authorColor = if (theme.isLight) 0xFF925400.toInt() else theme.badgeTextColorInt
            views.setTextColor(R.id.widget_quote_author, authorColor)
            views.setInt(R.id.widget_quote_bar, "setBackgroundColor", authorColor)

            views.setTextViewText(R.id.widget_quote_text, "“$quoteText”")
            views.setTextViewText(R.id.widget_quote_author, "— ${quote.author}")

            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openAppPendingIntent = PendingIntent.getActivity(
                context,
                101,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_quote_root, openAppPendingIntent)

            try {
                appWidgetManager.updateAppWidget(widgetId, views)
            } catch (_: Exception) {
            }
        }
    }
}
