package io.github.felipepf.semifusa.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.ui.graphics.Color
import io.github.felipepf.semifusa.R
import io.github.felipepf.semifusa.data.Song
import io.github.felipepf.semifusa.generated.resources.*
import org.jetbrains.compose.resources.StringResource
import kotlin.io.path.extension
import kotlin.math.min

/**
 * Single source of truth for Widget themes across both RemoteViews and Compose UI preview.
 * Encapsulates all color tokens, drawables, and style parameters without duplicate code.
 */
enum class WidgetTheme(
    val titleRes: StringResource,
    val descRes: StringResource,
    val bgDrawableRes: Int,
    val titleColorInt: Int,
    val artistColorInt: Int,
    val badgeTextColorInt: Int,
    val iconColorInt: Int,
    val playBgDrawableRes: Int,
    // Compose preview properties (unified design system)
    val composeBgColor: Color,
    val composeBorderColor: Color,
    val composeTitleColor: Color,
    val composeArtistColor: Color,
    val composeBadgeTextColor: Color,
    val composeBadgeBgColor: Color,
    val composePlayBgColor: Color,
    val composeIconColor: Color,
    val previewSwatchBg: Color,
    val previewSwatchBorder: Color,
) {
    TRANSLUCENT(
        titleRes = Res.string.widget_theme_translucent,
        descRes = Res.string.widget_theme_translucent_desc,
        bgDrawableRes = R.drawable.widget_bg_translucent,
        titleColorInt = 0xFFFFFFFF.toInt(),
        artistColorInt = 0xB3FFFFFF.toInt(),
        badgeTextColorInt = 0xFFFFD700.toInt(),
        iconColorInt = 0xFFFFFFFF.toInt(),
        playBgDrawableRes = R.drawable.widget_play_bg,
        composeBgColor = Color(0xB3161618),
        composeBorderColor = Color(0x26FFFFFF),
        composeTitleColor = Color(0xFFFFFFFF),
        composeArtistColor = Color(0xB3FFFFFF),
        composeBadgeTextColor = Color(0xFFFFD700),
        composeBadgeBgColor = Color(0x33FFD700),
        composePlayBgColor = Color(0x26FFFFFF),
        composeIconColor = Color(0xFFFFFFFF),
        previewSwatchBg = Color(0xB3161618),
        previewSwatchBorder = Color(0x33FFFFFF),
    ),
    AMOLED(
        titleRes = Res.string.widget_theme_amoled,
        descRes = Res.string.widget_theme_amoled_desc,
        bgDrawableRes = R.drawable.widget_bg_amoled,
        titleColorInt = 0xFFFFFFFF.toInt(),
        artistColorInt = 0xB3FFFFFF.toInt(),
        badgeTextColorInt = 0xFFFFD700.toInt(),
        iconColorInt = 0xFFFFFFFF.toInt(),
        playBgDrawableRes = R.drawable.widget_play_bg,
        composeBgColor = Color(0xFF000000),
        composeBorderColor = Color(0x2EFFFFFF),
        composeTitleColor = Color(0xFFFFFFFF),
        composeArtistColor = Color(0xB3FFFFFF),
        composeBadgeTextColor = Color(0xFFFFD700),
        composeBadgeBgColor = Color(0x33FFD700),
        composePlayBgColor = Color(0x26FFFFFF),
        composeIconColor = Color(0xFFFFFFFF),
        previewSwatchBg = Color(0xFF000000),
        previewSwatchBorder = Color(0x40FFFFFF),
    ),
    DARK(
        titleRes = Res.string.widget_theme_dark,
        descRes = Res.string.widget_theme_dark_desc,
        bgDrawableRes = R.drawable.widget_bg_dark,
        titleColorInt = 0xFFFFFFFF.toInt(),
        artistColorInt = 0xB3FFFFFF.toInt(),
        badgeTextColorInt = 0xFFFFD700.toInt(),
        iconColorInt = 0xFFFFFFFF.toInt(),
        playBgDrawableRes = R.drawable.widget_play_bg,
        composeBgColor = Color(0xF21E1E22),
        composeBorderColor = Color(0x1AFFFFFF),
        composeTitleColor = Color(0xFFFFFFFF),
        composeArtistColor = Color(0xB3FFFFFF),
        composeBadgeTextColor = Color(0xFFFFD700),
        composeBadgeBgColor = Color(0x33FFD700),
        composePlayBgColor = Color(0x26FFFFFF),
        composeIconColor = Color(0xFFFFFFFF),
        previewSwatchBg = Color(0xF21E1E22),
        previewSwatchBorder = Color(0x26FFFFFF),
    ),
    LIGHT(
        titleRes = Res.string.widget_theme_light,
        descRes = Res.string.widget_theme_light_desc,
        bgDrawableRes = R.drawable.widget_bg_light,
        titleColorInt = 0xFF1C1B1F.toInt(),
        artistColorInt = 0x991C1B1F.toInt(),
        badgeTextColorInt = 0xFF8F5800.toInt(),
        iconColorInt = 0xFF1C1B1F.toInt(),
        playBgDrawableRes = R.drawable.widget_play_bg_dark,
        composeBgColor = Color(0xF7FFFFFF),
        composeBorderColor = Color(0x1F000000),
        composeTitleColor = Color(0xFF1C1B1F),
        composeArtistColor = Color(0x991C1B1F),
        composeBadgeTextColor = Color(0xFF8F5800),
        composeBadgeBgColor = Color(0x26E5A93C),
        composePlayBgColor = Color(0x1A000000),
        composeIconColor = Color(0xFF1C1B1F),
        previewSwatchBg = Color(0xFFF7F7F9),
        previewSwatchBorder = Color(0x26000000),
    ),
    BLACK(
        titleRes = Res.string.widget_theme_black,
        descRes = Res.string.widget_theme_black_desc,
        bgDrawableRes = R.drawable.widget_bg_black,
        titleColorInt = 0xFFFFFFFF.toInt(),
        artistColorInt = 0xB3FFFFFF.toInt(),
        badgeTextColorInt = 0xFFFFD700.toInt(),
        iconColorInt = 0xFFFFFFFF.toInt(),
        playBgDrawableRes = R.drawable.widget_play_bg,
        composeBgColor = Color(0xFF121214),
        composeBorderColor = Color(0x26FFFFFF),
        composeTitleColor = Color(0xFFFFFFFF),
        composeArtistColor = Color(0xB3FFFFFF),
        composeBadgeTextColor = Color(0xFFFFD700),
        composeBadgeBgColor = Color(0x33FFD700),
        composePlayBgColor = Color(0x26FFFFFF),
        composeIconColor = Color(0xFFFFFFFF),
        previewSwatchBg = Color(0xFF121214),
        previewSwatchBorder = Color(0x33FFFFFF),
    ),
    TRANSPARENT(
        titleRes = Res.string.widget_theme_transparent,
        descRes = Res.string.widget_theme_transparent_desc,
        bgDrawableRes = R.drawable.widget_bg_transparent,
        titleColorInt = 0xFFFFFFFF.toInt(),
        artistColorInt = 0xD9FFFFFF.toInt(),
        badgeTextColorInt = 0xFFFFD700.toInt(),
        iconColorInt = 0xFFFFFFFF.toInt(),
        playBgDrawableRes = R.drawable.widget_play_bg,
        composeBgColor = Color.Transparent,
        composeBorderColor = Color.Transparent,
        composeTitleColor = Color(0xFFFFFFFF),
        composeArtistColor = Color(0xD9FFFFFF),
        composeBadgeTextColor = Color(0xFFFFD700),
        composeBadgeBgColor = Color(0x33FFD700),
        composePlayBgColor = Color(0x26FFFFFF),
        composeIconColor = Color(0xFFFFFFFF),
        previewSwatchBg = Color.Transparent,
        previewSwatchBorder = Color(0x88888888),
    );

    val isLight: Boolean get() = this == LIGHT
}

enum class WidgetCoverShape(val titleRes: StringResource) {
    ROUNDED(Res.string.widget_cover_shape_rounded),
    CIRCLE(Res.string.widget_cover_shape_circle),
    SQUARE(Res.string.widget_cover_shape_square),
}

/**
 * Dedicated Widget engine to handle formatting, bitmap caching, and transformations cleanly.
 */
object WidgetManager {

    /**
     * Resolves audio codec format badge text (e.g. "FLAC", "MP3", "WAV", etc.)
     * Used by both RemoteViews and Compose UI.
     */
    fun resolveFormatBadge(song: Song?): String {
        if (song == null) return "FLAC"
        val ext = song.file.extension.trim().uppercase()
        return when (ext) {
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
    }

    // High-performance cache: avoids redundant bitmap allocations during playback ticks
    private var lastRawSource: Bitmap? = null
    private var lastShape: WidgetCoverShape? = null
    private var lastTransformedCover: Bitmap? = null

    @Synchronized
    fun getTransformedCover(rawBitmap: Bitmap, shape: WidgetCoverShape): Bitmap {
        val cached = lastTransformedCover
        if (lastRawSource === rawBitmap && lastShape == shape && cached != null && !cached.isRecycled) {
            return cached
        }

        val transformed = when (shape) {
            WidgetCoverShape.ROUNDED -> createRoundedBitmap(rawBitmap, 24f)
            WidgetCoverShape.CIRCLE -> createCircleBitmap(rawBitmap)
            WidgetCoverShape.SQUARE -> rawBitmap
        }

        lastRawSource = rawBitmap
        lastShape = shape
        lastTransformedCover = transformed
        return transformed
    }

    @Synchronized
    fun clearCoverCache() {
        lastRawSource = null
        lastShape = null
        lastTransformedCover = null
    }

    private fun createRoundedBitmap(bitmap: Bitmap, cornerRadius: Float): Bitmap {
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

    private fun createCircleBitmap(bitmap: Bitmap): Bitmap {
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
