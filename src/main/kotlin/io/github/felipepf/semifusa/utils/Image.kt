package io.github.felipepf.semifusa.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.roundToInt

internal data class DecodedBitmapInfo(
    val bitmap: Bitmap,
    val originalWidth: Int,
    val originalHeight: Int,
)

internal fun calculateScaledSize(
    srcWidth: Int,
    srcHeight: Int,
    minWidth: Int,
    minHeight: Int,
): Pair<Int, Int> {
    if (srcWidth <= 0 || srcHeight <= 0) return srcWidth to srcHeight
    val height = maxOf(
        ((minWidth * srcHeight).toFloat() / srcWidth).roundToInt(),
        minHeight,
    ).coerceAtMost(srcHeight)
    val width = maxOf(
        ((minHeight * srcWidth).toFloat() / srcHeight).roundToInt(),
        minWidth,
    ).coerceAtMost(srcWidth)
    return width.coerceAtLeast(1) to height.coerceAtLeast(1)
}

internal fun decodeByteArrayToBitmap(
    bytes: ByteArray,
    targetMinWidth: Int = 0,
    targetMinHeight: Int = 0,
    preferHardware: Boolean = false,
): Bitmap? {
    return decodeByteArrayWithInfo(bytes, targetMinWidth, targetMinHeight, preferHardware)?.bitmap
}

internal fun decodeByteArrayWithInfo(
    bytes: ByteArray,
    targetMinWidth: Int = 0,
    targetMinHeight: Int = 0,
    preferHardware: Boolean = false,
): DecodedBitmapInfo? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        try {
            var origW = 0
            var origH = 0
            val source = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
            val bmp = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                origW = info.size.width
                origH = info.size.height
                decoder.allocator = if (preferHardware) {
                    ImageDecoder.ALLOCATOR_HARDWARE
                } else {
                    ImageDecoder.ALLOCATOR_SOFTWARE
                }
                if (targetMinWidth > 0 && targetMinHeight > 0 && origW > 0 && origH > 0) {
                    val (w, h) = calculateScaledSize(origW, origH, targetMinWidth, targetMinHeight)
                    if (w != origW || h != origH) {
                        decoder.setTargetSize(w, h)
                    }
                }
            }
            return DecodedBitmapInfo(
                bitmap = bmp,
                originalWidth = if (origW > 0) origW else bmp.width,
                originalHeight = if (origH > 0) origH else bmp.height,
            )
        } catch (_: Throwable) {
            // Fallback to BitmapFactory
        }
    }
    val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    val origW = raw.width
    val origH = raw.height
    val scaled = if (targetMinWidth > 0 && targetMinHeight > 0) {
        raw.scaleToMin(targetMinWidth, targetMinHeight)
    } else {
        raw
    }
    return DecodedBitmapInfo(
        bitmap = scaled,
        originalWidth = origW,
        originalHeight = origH,
    )
}

internal fun Bitmap.scaleToMin(
    minWidth: Int,
    minHeight: Int,
): Bitmap {
    if (this.width <= 0 || this.height <= 0) return this
    val (width, height) = calculateScaledSize(this.width, this.height, minWidth, minHeight)
    if (width == this.width && height == this.height) return this
    return Bitmap.createScaledBitmap(this, width, height, true)
}

/**
 * Generates a tiny pre-blurred bitmap (default 48x48, ~9 KB VRAM) using a fast 3-pass separable
 * box blur (Gaussian approximation). Upscaling this tiny texture with the GPU's hardware bilinear
 * sampler produces a smooth ambient blur with zero offscreen FBOs, zero GPU blur shader passes
 * per frame, and full compatibility across Android 8+ (API 26+).
 */
internal fun createBlurredBackgroundBitmap(
    source: Bitmap,
    targetSize: Int = 48,
    radius: Int = 6,
): Bitmap {
    val srcW = source.width.coerceAtLeast(1)
    val srcH = source.height.coerceAtLeast(1)
    val scale = targetSize.toFloat() / maxOf(srcW, srcH).toFloat()
    val w = (srcW * scale).roundToInt().coerceIn(8, targetSize)
    val h = (srcH * scale).roundToInt().coerceIn(8, targetSize)

    val scaled = Bitmap.createScaledBitmap(source, w, h, true)
    val working = if (scaled.config != Bitmap.Config.ARGB_8888) {
        val copy = scaled.copy(Bitmap.Config.ARGB_8888, true)
        if (scaled !== source) scaled.recycle()
        copy
    } else if (!scaled.isMutable) {
        val copy = scaled.copy(Bitmap.Config.ARGB_8888, true)
        if (scaled !== source) scaled.recycle()
        copy
    } else {
        scaled
    }

    val total = w * h
    val pixels = IntArray(total)
    val tmp = IntArray(total)
    working.getPixels(pixels, 0, w, 0, 0, w, h)

    val r = radius.coerceIn(1, (minOf(w, h) - 1).coerceAtLeast(1))
    val div = r * 2 + 1
    val wMinus1 = w - 1
    val hMinus1 = h - 1

    repeat(3) {
        // Horizontal pass
        for (y in 0 until h) {
            val row = y * w
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (i in -r..r) {
                val c = pixels[row + i.coerceIn(0, wMinus1)]
                rSum += (c shr 16) and 0xFF
                gSum += (c shr 8) and 0xFF
                bSum += c and 0xFF
            }
            for (x in 0 until w) {
                tmp[row + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val addX = (x + r + 1).coerceAtMost(wMinus1)
                val remX = (x - r).coerceAtLeast(0)
                val cAdd = pixels[row + addX]
                val cRem = pixels[row + remX]
                rSum += ((cAdd shr 16) and 0xFF) - ((cRem shr 16) and 0xFF)
                gSum += ((cAdd shr 8) and 0xFF) - ((cRem shr 8) and 0xFF)
                bSum += (cAdd and 0xFF) - (cRem and 0xFF)
            }
        }
        // Vertical pass
        for (x in 0 until w) {
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (i in -r..r) {
                val c = tmp[i.coerceIn(0, hMinus1) * w + x]
                rSum += (c shr 16) and 0xFF
                gSum += (c shr 8) and 0xFF
                bSum += c and 0xFF
            }
            for (y in 0 until h) {
                pixels[y * w + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val addY = (y + r + 1).coerceAtMost(hMinus1)
                val remY = (y - r).coerceAtLeast(0)
                val cAdd = tmp[addY * w + x]
                val cRem = tmp[remY * w + x]
                rSum += ((cAdd shr 16) and 0xFF) - ((cRem shr 16) and 0xFF)
                gSum += ((cAdd shr 8) and 0xFF) - ((cRem shr 8) and 0xFF)
                bSum += (cAdd and 0xFF) - (cRem and 0xFF)
            }
        }
    }

    working.setPixels(pixels, 0, w, 0, 0, w, h)
    return working
}

/**
 * Progressive blur for custom background images (0f..1f).
 * At 0%, returns the original sharp bitmap. Above 0%, smoothly trades resolution and 3-pass
 * separable box-blur radius so the blur grows monotonically from subtle (~4px) to dreamy ambient
 * wash while staying < 3ms off-thread and requiring ZERO GPU blur FBOs per frame on Android 8+.
 */
internal fun createProgressiveBlurredBitmap(
    source: Bitmap,
    blurFraction: Float,
): Bitmap {
    val clamped = blurFraction.coerceIn(0f, 1f)
    if (clamped <= 0.005f) return source
    val targetSize = (480f / (1f + clamped * 7.5f)).roundToInt().coerceIn(56, 480)
    val radius = (1f + clamped * 14f).roundToInt().coerceIn(1, 16)
    return createBlurredBackgroundBitmap(source, targetSize = targetSize, radius = radius)
}

/**
 * Imports a user-picked image URI into private app storage, scaled to maxDimension px (preserving
 * aspect ratio and EXIF orientation via ImageDecoder on API 28+), and cleans up any previous file.
 */
internal fun importCustomBackgroundImage(
    context: Context,
    uri: Uri,
    maxDimension: Int = 1440,
): String? {
    val decoded: Bitmap = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val origW = info.size.width
                val origH = info.size.height
                val maxSide = maxOf(origW, origH)
                if (maxSide > maxDimension && origW > 0 && origH > 0) {
                    val scale = maxDimension.toFloat() / maxSide.toFloat()
                    decoder.setTargetSize(
                        (origW * scale).roundToInt().coerceAtLeast(1),
                        (origH * scale).roundToInt().coerceAtLeast(1),
                    )
                }
            }
        } else {
            val raw = context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input)
            } ?: return null
            val maxSide = maxOf(raw.width, raw.height)
            if (maxSide > maxDimension && raw.width > 0 && raw.height > 0) {
                val scale = maxDimension.toFloat() / maxSide.toFloat()
                val scaled = Bitmap.createScaledBitmap(
                    raw,
                    (raw.width * scale).roundToInt().coerceAtLeast(1),
                    (raw.height * scale).roundToInt().coerceAtLeast(1),
                    true,
                )
                if (scaled !== raw) raw.recycle()
                scaled
            } else {
                raw
            }
        }
    } catch (_: Throwable) {
        return null
    }

    return try {
        val dir = File(context.filesDir, "custom_bg").apply { mkdirs() }
        val outFile = File(dir, "bg_${System.currentTimeMillis()}.jpg")
        outFile.outputStream().use { out ->
            decoded.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        decoded.recycle()
        dir.listFiles()?.forEach { existing ->
            if (existing.name != outFile.name && existing.name.startsWith("bg_")) {
                existing.delete()
            }
        }
        outFile.absolutePath
    } catch (_: Throwable) {
        decoded.recycle()
        null
    }
}

internal fun loadCustomBackgroundBitmap(path: String): Bitmap? {
    if (path.isBlank()) return null
    val file = File(path)
    if (!file.exists()) return null
    return try {
        BitmapFactory.decodeFile(file.absolutePath)
    } catch (_: Throwable) {
        null
    }
}
