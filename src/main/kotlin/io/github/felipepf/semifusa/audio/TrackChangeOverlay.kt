package io.github.felipepf.semifusa.audio

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.ui.graphics.asAndroidBitmap
import io.github.felipepf.semifusa.MainActivity
import io.github.felipepf.semifusa.R
import io.github.felipepf.semifusa.data.Song
import io.github.felipepf.semifusa.utils.Preferences
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Lightweight, zero-Compose floating overlay pop-up for background track changes (Linux desktop style).
 * Renders without any Android notification chrome or app logo:
 * - Left: "NOW PLAYING" accent label, bold track title, artist • album
 * - Right: rounded album cover
 * Automatically dismisses after 4.5s, on swipe-up, on tap (opens Semifusa), or when returning to the app.
 */
object TrackChangeOverlay {

    private const val ENTER_DURATION_MS = 260L
    private const val EXIT_DURATION_MS = 210L

    private val mainHandler = Handler(Looper.getMainLooper())

    private var windowManager: WindowManager? = null
    private var rootWrapper: FrameLayout? = null
    private var cardView: LinearLayout? = null
    private var labelView: TextView? = null
    private var titleView: TextView? = null
    private var subtitleView: TextView? = null
    private var coverView: ImageView? = null
    private var lastPositionMode: Int = 0
    private var isDismissing = false

    private data class PopupVisualConfig(
        val opacity: Float,
        val durationMs: Long,
        val tintFromCover: Boolean,
        val showCover: Boolean,
        val showAlbum: Boolean,
        val cornerRadiusDp: Int,
        val positionMode: Int, // 0 = Top, 1 = Bottom
    )

    private fun readConfig(): PopupVisualConfig = PopupVisualConfig(
        opacity = Preferences.popupOpacity.get(),
        durationMs = Preferences.popupDurationSec.get() * 1000L,
        tintFromCover = Preferences.popupTintFromCover.get(),
        showCover = Preferences.popupShowCover.get(),
        showAlbum = Preferences.popupShowAlbum.get(),
        cornerRadiusDp = Preferences.popupCornerRadiusDp.get(),
        positionMode = Preferences.popupPosition.get(),
    )

    private val autoDismissRunnable = Runnable {
        dismissInternal(animated = true)
    }

    fun canDrawOverlays(context: Context): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)
    }

    fun openOverlayPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).apply {
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        try {
            context.startActivity(intent)
        } catch (_: Throwable) {
            try {
                val fallback = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                    if (context !is Activity) {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
                context.startActivity(fallback)
            } catch (_: Throwable) {
            }
        }
    }

    fun show(context: Context, song: Song) {
        val appCtx = context.applicationContext
        if (!canDrawOverlays(appCtx)) return

        val config = readConfig()
        val nowPlayingText = appCtx.getString(R.string.popup_track_change_now_playing).uppercase()
        val titleText = song.title
        val artistName = song.artist.name.trim()
        val albumTitle = if (config.showAlbum) song.album.title.trim() else ""
        val subtitleText = when {
            artistName.isNotEmpty() && albumTitle.isNotEmpty() -> "$artistName • $albumTitle"
            artistName.isNotEmpty() -> artistName
            else -> albumTitle
        }

        val rawCover: Bitmap? = song.cover?.previewImage?.let { img ->
            try {
                img.asAndroidBitmap()
            } catch (_: Throwable) {
                null
            }
        }
        val accentColor = if (config.tintFromCover) extractSoftAccentColor(rawCover) else Color.parseColor("#90CAF9")
        val coverToShow = if (config.showCover) rawCover else null

        mainHandler.post {
            showOnMainThread(
                context = appCtx,
                nowPlayingText = nowPlayingText,
                titleText = titleText,
                subtitleText = subtitleText,
                accentColor = accentColor,
                coverBitmap = coverToShow,
                config = config,
            )
        }
    }

    /**
     * Launches a live test preview of the floating overlay directly from Settings.
     */
    fun showTestPreview(context: Context, currentSong: Song?) {
        val appCtx = context.applicationContext
        if (!canDrawOverlays(appCtx)) return
        if (currentSong != null) {
            show(appCtx, currentSong)
            return
        }
        val config = readConfig()
        val nowPlayingText = appCtx.getString(R.string.popup_track_change_now_playing).uppercase()
        val subtitle = if (config.showAlbum) "Pink Floyd • The Dark Side of the Moon" else "Pink Floyd"
        mainHandler.post {
            showOnMainThread(
                context = appCtx,
                nowPlayingText = nowPlayingText,
                titleText = "Time (2023 Remaster)",
                subtitleText = subtitle,
                accentColor = Color.parseColor("#90CAF9"),
                coverBitmap = null,
                config = config,
            )
        }
    }

    fun dismiss() {
        mainHandler.post {
            dismissInternal(animated = false)
        }
    }

    private fun showOnMainThread(
        context: Context,
        nowPlayingText: String,
        titleText: String,
        subtitleText: String,
        accentColor: Int,
        coverBitmap: Bitmap?,
        config: PopupVisualConfig,
    ) {
        mainHandler.removeCallbacks(autoDismissRunnable)

        val wm = (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager) ?: return
        windowManager = wm

        val existingWrapper = rootWrapper
        if (existingWrapper != null && !isDismissing && lastPositionMode == config.positionMode) {
            updateContent(nowPlayingText, titleText, subtitleText, accentColor, coverBitmap, config, context)
            cardView?.animate()?.cancel()
            cardView?.translationY = 0f
            cardView?.alpha = 1f
            mainHandler.postDelayed(autoDismissRunnable, config.durationMs)
            return
        }

        // Remove any lingering view before creating a fresh one
        removeViewImmediately()
        isDismissing = false
        lastPositionMode = config.positionMode

        val dm = context.resources.displayMetrics
        fun dp(v: Float): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, dm).toInt()

        val verticalOffsetY = if (config.positionMode == 1) {
            getCachedBottomOffsetPx(context, wm, dm)
        } else {
            getCachedTopOffsetPx(context, wm, dm)
        }

        val wrapper = FrameLayout(context).apply {
            setPadding(dp(14f), dp(4f), dp(14f), dp(12f))
            clipChildren = false
            clipToPadding = false
        }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16f), dp(12f), dp(12f), dp(12f))
            elevation = dp(12f).toFloat()
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            )
        }

        val textColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(14f)
            }
        }

        val tvLabel = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

        val tvTitle = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#F5F6FA"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(2f), 0, 0)
        }

        val tvSubtitle = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(Color.parseColor("#B8BECA"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(2f), 0, 0)
        }

        val ivCover = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = LinearLayout.LayoutParams(dp(54f), dp(54f))
        }

        textColumn.addView(tvLabel)
        textColumn.addView(tvTitle)
        textColumn.addView(tvSubtitle)
        card.addView(textColumn)
        card.addView(ivCover)
        wrapper.addView(card)

        // Touch handling: swipe up to dismiss, tap to open Semifusa
        var downY = 0f
        var isSwiping = false
        card.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = event.rawY
                    isSwiping = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = event.rawY - downY
                    if (dy < -dp(8f)) {
                        isSwiping = true
                        v.translationY = dy
                        v.alpha = (1f - (abs(dy) / dp(90f).toFloat())).coerceIn(0.15f, 1f)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val dy = event.rawY - downY
                    if (isSwiping && dy < -dp(28f)) {
                        dismissInternal(animated = true)
                    } else if (isSwiping) {
                        v.animate()
                            .translationY(0f)
                            .alpha(1f)
                            .setDuration(150L)
                            .setInterpolator(DecelerateInterpolator())
                            .start()
                    } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                        openApp(context)
                        dismissInternal(animated = false)
                    }
                    true
                }
                else -> false
            }
        }

        rootWrapper = wrapper
        cardView = card
        labelView = tvLabel
        titleView = tvTitle
        subtitleView = tvSubtitle
        coverView = ivCover

        updateContent(nowPlayingText, titleText, subtitleText, accentColor, coverBitmap, config, context)

        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val maxCardWidth = dp(420f)
        val screenWidth = dm.widthPixels
        val overlayWidth = if (screenWidth > maxCardWidth) maxCardWidth else WindowManager.LayoutParams.MATCH_PARENT

        val params = WindowManager.LayoutParams(
            overlayWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = (if (config.positionMode == 1) Gravity.BOTTOM else Gravity.TOP) or Gravity.CENTER_HORIZONTAL
            x = 0
            y = verticalOffsetY
            windowAnimations = android.R.style.Animation_Toast
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                fitInsetsTypes = 0
            }
        }

        try {
            card.translationY = 0f
            card.alpha = 1f
            card.scaleX = 1f
            card.scaleY = 1f
            wm.addView(wrapper, params)
            mainHandler.postDelayed(autoDismissRunnable, config.durationMs)
        } catch (_: Throwable) {
            removeViewImmediately()
        }
    }

    private fun updateContent(
        nowPlayingText: String,
        titleText: String,
        subtitleText: String,
        accentColor: Int,
        coverBitmap: Bitmap?,
        config: PopupVisualConfig,
        context: Context,
    ) {
        val dm = context.resources.displayMetrics
        fun dpF(v: Float): Float = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, dm)

        val bgColor = blendDarkGlassBackground(
            accentColor = accentColor,
            opacity = config.opacity,
            tintFromCover = config.tintFromCover,
        )
        val strokeAlpha = (95f * config.opacity).roundToInt().coerceIn(30, 120)
        val strokeColor = if (config.tintFromCover) {
            Color.argb(
                strokeAlpha,
                Color.red(accentColor),
                Color.green(accentColor),
                Color.blue(accentColor),
            )
        } else {
            Color.argb(strokeAlpha, 255, 255, 255)
        }
        cardView?.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpF(config.cornerRadiusDp.toFloat())
            setColor(bgColor)
            setStroke(dpF(1f).toInt().coerceAtLeast(1), strokeColor)
        }

        labelView?.text = nowPlayingText
        labelView?.setTextColor(accentColor)

        titleView?.text = titleText

        if (subtitleText.isNotEmpty()) {
            subtitleView?.visibility = View.VISIBLE
            subtitleView?.text = subtitleText
        } else {
            subtitleView?.visibility = View.GONE
        }

        if (coverBitmap != null) {
            val coverCornerPx = dpF((config.cornerRadiusDp * 0.6f).coerceIn(4f, 16f))
            coverView?.apply {
                visibility = View.VISIBLE
                clipToOutline = true
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, coverCornerPx)
                    }
                }
                setImageBitmap(coverBitmap)
            }
        } else {
            coverView?.visibility = View.GONE
            coverView?.setImageBitmap(null)
        }
    }

    private fun dismissInternal(animated: Boolean) {
        mainHandler.removeCallbacks(autoDismissRunnable)
        // WindowManager's Animation_Toast handles smooth OS-composited fade-out even when app is in background
        removeViewImmediately()
    }

    private fun removeViewImmediately() {
        val wrapper = rootWrapper
        val wm = windowManager
        rootWrapper = null
        cardView = null
        labelView = null
        titleView = null
        subtitleView = null
        coverView = null
        isDismissing = false

        if (wrapper != null && wm != null) {
            try {
                wm.removeViewImmediate(wrapper)
            } catch (_: Throwable) {
            }
        }
    }

    private fun openApp(context: Context) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        try {
            context.startActivity(intent)
        } catch (_: Throwable) {
        }
    }

    /**
     * Computes the exact Y offset (in pixels) right below the Android status/notification bar
     * and display cutout once per device screen configuration, caching it in SharedPreferences
     * so subsequent pop-ups never recalculate it.
     */
    private fun getCachedTopOffsetPx(
        context: Context,
        wm: WindowManager,
        dm: android.util.DisplayMetrics,
    ): Int {
        val prefs = context.getSharedPreferences("semifusa_prefs", Context.MODE_PRIVATE)
        val cacheKey = "overlay_top_inset_px_${dm.widthPixels}x${dm.heightPixels}_${dm.densityDpi}"
        val cached = prefs.getInt(cacheKey, -1)
        if (cached > 0) {
            return cached
        }

        val marginPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 10f, dm).toInt()
        val minStatusBarPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 28f, dm).toInt()

        var topInsetPx = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val insets = wm.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()
                )
                topInsetPx = insets.top
            } catch (_: Throwable) {
            }
        }

        val resId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        val resStatusBarPx = if (resId > 0) context.resources.getDimensionPixelSize(resId) else 0

        val computed = maxOf(topInsetPx, resStatusBarPx, minStatusBarPx) + marginPx
        prefs.edit().putInt(cacheKey, computed).apply()
        return computed
    }

    private fun getCachedBottomOffsetPx(
        context: Context,
        wm: WindowManager,
        dm: android.util.DisplayMetrics,
    ): Int {
        val prefs = context.getSharedPreferences("semifusa_prefs", Context.MODE_PRIVATE)
        val cacheKey = "overlay_bottom_inset_px_${dm.widthPixels}x${dm.heightPixels}_${dm.densityDpi}"
        val cached = prefs.getInt(cacheKey, -1)
        if (cached > 0) {
            return cached
        }

        val marginPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 18f, dm).toInt()
        var bottomInsetPx = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val insets = wm.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.navigationBars()
                )
                bottomInsetPx = insets.bottom
            } catch (_: Throwable) {
            }
        }
        val resId = context.resources.getIdentifier("navigation_bar_height", "dimen", "android")
        val resNavBarPx = if (resId > 0) context.resources.getDimensionPixelSize(resId) else 0

        val computed = maxOf(bottomInsetPx, resNavBarPx) + marginPx
        prefs.edit().putInt(cacheKey, computed).apply()
        return computed
    }

    private fun extractSoftAccentColor(bitmap: Bitmap?): Int {
        val defaultAccent = Color.parseColor("#90CAF9")
        if (bitmap == null || bitmap.width <= 0 || bitmap.height <= 0) return defaultAccent
        return try {
            var rSum = 0L
            var gSum = 0L
            var bSum = 0L
            var count = 0
            val w = bitmap.width
            val h = bitmap.height
            for (gx in 1..3) {
                for (gy in 1..3) {
                    val px = bitmap.getPixel((w * gx) / 4, (h * gy) / 4)
                    rSum += Color.red(px)
                    gSum += Color.green(px)
                    bSum += Color.blue(px)
                    count++
                }
            }
            if (count == 0) return defaultAccent
            val hsv = FloatArray(3)
            Color.RGBToHSV((rSum / count).toInt(), (gSum / count).toInt(), (bSum / count).toInt(), hsv)
            hsv[1] = hsv[1].coerceIn(0.32f, 0.72f)
            hsv[2] = hsv[2].coerceIn(0.78f, 0.96f)
            Color.HSVToColor(hsv)
        } catch (_: Throwable) {
            defaultAccent
        }
    }

    private fun blendDarkGlassBackground(
        accentColor: Int,
        opacity: Float,
        tintFromCover: Boolean,
    ): Int {
        val baseR = 22
        val baseG = 24
        val baseB = 30
        val alpha = (opacity.coerceIn(0.40f, 1.0f) * 255f).roundToInt()
        if (!tintFromCover) {
            return Color.argb(alpha, baseR, baseG, baseB)
        }
        val r = (baseR * 0.86f + Color.red(accentColor) * 0.14f).toInt().coerceIn(0, 255)
        val g = (baseG * 0.86f + Color.green(accentColor) * 0.14f).toInt().coerceIn(0, 255)
        val b = (baseB * 0.86f + Color.blue(accentColor) * 0.14f).toInt().coerceIn(0, 255)
        return Color.argb(alpha, r, g, b)
    }
}
