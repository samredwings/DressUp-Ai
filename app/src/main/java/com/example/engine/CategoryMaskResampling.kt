package com.example.engine

/**
 * Resizes a categorical segmentation mask without inventing intermediate class IDs.
 * Nearest-neighbor sampling preserves the discrete MediaPipe category values.
 */
internal fun resizeCategoryMaskNearestNeighbor(
    source: ByteArray,
    sourceWidth: Int,
    sourceHeight: Int,
    targetWidth: Int,
    targetHeight: Int
): ByteArray {
    require(sourceWidth > 0 && sourceHeight > 0) { "Source mask dimensions must be positive" }
    require(targetWidth > 0 && targetHeight > 0) { "Target mask dimensions must be positive" }
    require(source.size == sourceWidth * sourceHeight) {
        "Source mask buffer size does not match its dimensions"
    }

    if (sourceWidth == targetWidth && sourceHeight == targetHeight) return source.copyOf()

    val result = ByteArray(targetWidth * targetHeight)
    for (targetY in 0 until targetHeight) {
        val sourceY = (((targetY + 0.5) * sourceHeight) / targetHeight)
            .toInt().coerceIn(0, sourceHeight - 1)
        for (targetX in 0 until targetWidth) {
            val sourceX = (((targetX + 0.5) * sourceWidth) / targetWidth)
                .toInt().coerceIn(0, sourceWidth - 1)
            result[targetY * targetWidth + targetX] = source[sourceY * sourceWidth + sourceX]
        }
    }
    return result
}
