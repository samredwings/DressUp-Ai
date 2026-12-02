package com.example.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImagePreparationTest {
    @Test
    fun sampleSizeBoundsLargePhotoDecode() {
        assertEquals(8, calculateInSampleSize(6000, 4000, 1280))
    }

    @Test
    fun sampleSizeKeepsSmallPhotoAtFullResolution() {
        assertEquals(1, calculateInSampleSize(1200, 800, 1280))
    }

    @Test
    fun removesOnlyLightBackgroundConnectedToImageEdges() {
        val red = 0xFFFF0000.toInt()
        val white = 0xFFFFFFFF.toInt()
        val pixels = intArrayOf(
            white, white, white, white, white,
            white, red,  red,  red,  white,
            white, red, white, red,  white,
            white, red,  red,  red,  white,
            white, white, white, white, white
        )

        val background = findLightBackgroundPixels(pixels, 5, 5)

        assertTrue(background[0])
        assertFalse(background[12])
    }
}
