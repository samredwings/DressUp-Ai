package com.example.engine

import kotlin.math.roundToInt

/** Bounds mobile image uploads before JPEG/base64 encoding for remote VTON APIs. */
internal object TryOnImageUploadPolicy {
    const val MAX_SIDE_PIXELS = 2048

    fun targetSize(width: Int, height: Int): Pair<Int, Int> {
        require(width > 0 && height > 0) { "Image dimensions must be positive" }
        val longestSide = maxOf(width, height)
        if (longestSide <= MAX_SIDE_PIXELS) return width to height
        val scale = MAX_SIDE_PIXELS.toDouble() / longestSide
        return (width * scale).roundToInt().coerceAtLeast(1) to
            (height * scale).roundToInt().coerceAtLeast(1)
    }
}
