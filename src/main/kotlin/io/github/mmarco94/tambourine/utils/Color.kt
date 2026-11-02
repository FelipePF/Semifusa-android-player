package io.github.mmarco94.tambourine.utils

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import io.github.mmarco94.tambourine.color.MMCQ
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
        return HSLColor(
            (hue..another.hue).progress(progress),
            (saturation..another.saturation).progress(progress),
            (lightness..another.lightness).progress(progress),
        )
    }

    fun pastel(): HSLColor {
        return interpolate(copy(saturation = 0.35f, lightness = 1f))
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
    val saturation = if (maxC <= 0f) 0f else delta / maxC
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
    // Middle component of (r, g, b)
    val lightness = max(min(r, g), min(max(r, g), b))
    return HSLColor(hue, saturation, lightness)
}