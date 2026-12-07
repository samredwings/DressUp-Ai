package com.example.data

import org.junit.Assert.assertEquals
import org.junit.Test

class WardrobeItemEntityFactoryTest {
    @Test
    fun savedGarmentKeepsItsNameCategoryAndOriginalContentUri() {
        val item = createWardrobeItemEntity(
            name = "  Summer dress  ",
            category = "dress",
            localUri = "content://media/garment/456"
        )

        assertEquals("Summer dress", item.name)
        assertEquals("dress", item.category)
        assertEquals("content://media/garment/456", item.localUri)
        assertEquals("content://media/garment/456", item.thumbnailUri)
    }

    @Test(expected = IllegalArgumentException::class)
    fun savedGarmentRejectsBlankName() {
        createWardrobeItemEntity("  ", "dress", "content://media/garment/456")
    }

    @Test(expected = IllegalArgumentException::class)
    fun savedGarmentRejectsMissingSourceUri() {
        createWardrobeItemEntity("Summer dress", "dress", " ")
    }
}
