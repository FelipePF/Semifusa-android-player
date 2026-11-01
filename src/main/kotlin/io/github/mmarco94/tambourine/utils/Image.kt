package io.github.mmarco94.tambourine.utils

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlin.math.roundToInt

internal fun decodeByteArrayToBitmap(bytes: ByteArray): Bitmap? {
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
}

internal fun Bitmap.scaleToMin(
    minWidth: Int,
    minHeight: Int,
): Bitmap {
    if (this.width <= 0 || this.height <= 0) return this
    val height = maxOf(
        ((minWidth * this.height).toFloat() / this.width).roundToInt(),
        minHeight,
    ).coerceAtMost(this.height)
    val width = maxOf(
        ((minHeight * this.width).toFloat() / this.height).roundToInt(),
        minWidth,
    ).coerceAtMost(this.width)
    if (width == this.width && height == this.height) return this
    return Bitmap.createScaledBitmap(this, width.coerceAtLeast(1), height.coerceAtLeast(1), true)
}
