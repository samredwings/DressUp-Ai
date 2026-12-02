package com.example.engine

/** Chooses a power-of-two decode size that bounds both output dimensions. */
internal fun calculateInSampleSize(width: Int, height: Int, maxSide: Int): Int {
    if (width <= 0 || height <= 0 || maxSide <= 0) return 1
    var sampleSize = 1
    while (width / sampleSize > maxSide || height / sampleSize > maxSide) {
        sampleSize *= 2
    }
    return sampleSize
}

/** Marks only near-white pixels connected to an image edge as removable background. */
internal fun findLightBackgroundPixels(pixels: IntArray, width: Int, height: Int): BooleanArray {
    require(width > 0 && height > 0 && pixels.size == width * height)
    val background = BooleanArray(pixels.size)
    val queue = IntArray(pixels.size)
    var head = 0
    var tail = 0

    fun enqueueIfBackground(index: Int) {
        if (!background[index] && isLightBackground(pixels[index])) {
            background[index] = true
            queue[tail++] = index
        }
    }

    for (x in 0 until width) {
        enqueueIfBackground(x)
        enqueueIfBackground((height - 1) * width + x)
    }
    for (y in 1 until height - 1) {
        enqueueIfBackground(y * width)
        enqueueIfBackground(y * width + width - 1)
    }

    while (head < tail) {
        val index = queue[head++]
        val x = index % width
        val y = index / width
        for (dy in -1..1) {
            for (dx in -1..1) {
                if (dx == 0 && dy == 0) continue
                val nx = x + dx
                val ny = y + dy
                if (nx in 0 until width && ny in 0 until height) {
                    enqueueIfBackground(ny * width + nx)
                }
            }
        }
    }
    return background
}

private fun isLightBackground(color: Int): Boolean {
    val alpha = color ushr 24
    if (alpha <= 16) return false
    val red = color ushr 16 and 0xFF
    val green = color ushr 8 and 0xFF
    val blue = color and 0xFF
    val light = minOf(red, green, blue)
    val spread = maxOf(red, green, blue) - light
    return light >= 238 && spread <= 32
}
