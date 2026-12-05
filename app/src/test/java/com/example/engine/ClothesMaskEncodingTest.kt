package com.example.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class ClothesMaskEncodingTest {
    @Test
    fun clothesCategoryProducesAnOpaqueAlphaPixel() {
        assertEquals(0xFF000000.toInt(), clothesMaskAlphaPixel(4))
    }

    @Test
    fun nonClothingCategoriesRemainTransparent() {
        listOf(0, 1, 2, 3, 5, 255).forEach { category ->
            assertEquals(0x00000000, clothesMaskAlphaPixel(category))
        }
    }
}
