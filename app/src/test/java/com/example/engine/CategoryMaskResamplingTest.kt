package com.example.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class CategoryMaskResamplingTest {
    @Test
    fun nearestNeighborResamplingPreservesCategoryIdsAndFillsTargetDimensions() {
        val source = byteArrayOf(0, 1, 2, 3)

        val resized = resizeCategoryMaskNearestNeighbor(
            source = source,
            sourceWidth = 2,
            sourceHeight = 2,
            targetWidth = 4,
            targetHeight = 4
        )

        assertArrayEquals(
            byteArrayOf(
                0, 0, 1, 1,
                0, 0, 1, 1,
                2, 2, 3, 3,
                2, 2, 3, 3
            ),
            resized
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsCategoryBufferThatDoesNotMatchItsDeclaredDimensions() {
        resizeCategoryMaskNearestNeighbor(
            source = byteArrayOf(0, 1, 2),
            sourceWidth = 2,
            sourceHeight = 2,
            targetWidth = 4,
            targetHeight = 4
        )
    }
}
