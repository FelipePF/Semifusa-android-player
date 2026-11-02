package io.github.mmarco94.tambourine.utils

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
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
