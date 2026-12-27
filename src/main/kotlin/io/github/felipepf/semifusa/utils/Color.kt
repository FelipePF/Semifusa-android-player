package io.github.felipepf.semifusa.utils

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import io.github.felipepf.semifusa.color.MMCQ
import kotlin.math.*

fun ImageBitmap.palette(maxColors: Int, reduction: Int = 8): List<Color> {
    return MMCQ.quantize(this, maxColors, reduction).palette()
}

data class HSLColor(
    val hue: Float,
    val saturation: Float,
    val lightness: Float,
) {
    val color = Color.hsl(hue, saturation, lightness)

    fun darker(strength: Float = 1f) = copy(lightness = lightness / 2f.pow(strength))

    fun lighter(strength: Float = 1f) = copy(lightness = 1 - (1 - lightness) / 1.5f.pow(strength))

    fun makeContrasty(strength: Float = 3f): HSLColor {
        return HSLColor(
            hue,
            // Increasing saturation to compensate for brightness
            (saturation * 1.2f).coerceAtMost(1f),
            when {
                lightness < .5f -> lightness / strength
                else -> 1f - (1f - lightness) / strength
            }
        )
    }

    fun hueDistance(another: HSLColor): Float {
        return minOf(
            (hue - another.hue).absoluteValue,
            (hue - another.hue + 360f).absoluteValue,
            (hue - another.hue - 360f).absoluteValue,
        )
    }

    fun contrast(): HSLColor {
        return HSLColor(
            (hue + 30f).mod(360f),
            saturation / 2f,
            if (lightness < .5f) {
                0.8f + lightness * 2 * 0.2f
            } else {
                0.1f + (1 - lightness) * 2 * 0.15f
            },
        )
    }

    fun interpolate(another: HSLColor, progress: Float = .5f): HSLColor {
        require(progress in 0.0..1.0)
        // Shortest-arc hue interpolation around the 360° color wheel
        val diff = ((another.hue - hue + 540f) % 360f) - 180f
        val interpHue = (hue + diff * progress).mod(360f)
        return HSLColor(
            interpHue,
            (saturation..another.saturation).progress(progress),
            (lightness..another.lightness).progress(progress),
        )
    }

    /**
     * Preserves the album cover's true hue and rich saturation while keeping
     * lightness in a clean, legible range for dark/AMOLED/light UI elements.
     * Genuinely monochrome/B&W covers remain neutral instead of tinted.
     */
    fun pastel(): HSLColor {
        val targetSat = if (saturation < 0.08f) {
            saturation
        } else {
            (saturation * 0.88f).coerceIn(0.32f, 0.82f)
        }
        val targetLight = lightness.coerceIn(0.58f, 0.78f)
        return copy(saturation = targetSat, lightness = targetLight)
    }

    companion object {
        fun fromRgb(color: Triple<Double, Double, Double>): HSLColor {
            return Color(color.first.toFloat(), color.second.toFloat(), color.third.toFloat()).hsb()
        }
    }
}

fun Color.hsb(): HSLColor {
    val r = this.red
    val g = this.green
    val b = this.blue
    val maxC = maxOf(r, g, b)
    val minC = minOf(r, g, b)
    val delta = maxC - minC
    // True HSL lightness and saturation (matches Color.hsl(...) accurately)
    val lightness = (maxC + minC) * 0.5f
    val saturation = if (delta <= 0f) {
        0f
    } else {
        val denom = 1f - abs(2f * lightness - 1f)
        if (denom <= 1e-5f) 0f else (delta / denom).coerceIn(0f, 1f)
    }
    val hue = if (delta <= 0f) {
        0f
    } else {
        val h = when (maxC) {
            r -> (g - b) / delta
            g -> 2f + (b - r) / delta
            else -> 4f + (r - g) / delta
        } * 60f
        if (h < 0f) h + 360f else h
    }
    return HSLColor(hue, saturation, lightness)
}