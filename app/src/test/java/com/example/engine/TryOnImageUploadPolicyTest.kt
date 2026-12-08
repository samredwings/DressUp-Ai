package com.example.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class TryOnImageUploadPolicyTest {
    @Test
    fun leavesAlreadySmallImagesUnchanged() {
        assertEquals(1200 to 1600, TryOnImageUploadPolicy.targetSize(1200, 1600))
    }

    @Test
    fun scalesLargePortraitImagesWithoutChangingTheirAspectRatioMaterially() {
        val (width, height) = TryOnImageUploadPolicy.targetSize(4000, 6000)
        assertEquals(1365, width)
        assertEquals(2048, height)
    }

    @Test
    fun scalesLargeLandscapeImagesAndCapsTheLongestSide() {
        val (width, height) = TryOnImageUploadPolicy.targetSize(8000, 4500)
        assertEquals(2048, width)
        assertEquals(1152, height)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsZeroSizedImages() {
        TryOnImageUploadPolicy.targetSize(0, 100)
    }
}
