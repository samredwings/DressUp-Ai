package com.example.data

import org.junit.Assert.assertEquals
import org.junit.Test

class WardrobeCategoryMapperTest {
    @Test
    fun restoresEachSavedGarmentCategoryForTryOn() {
        assertEquals(GarmentCategory.DRESS, WardrobeCategoryMapper.toGarmentCategory("dress"))
        assertEquals(GarmentCategory.UPPER, WardrobeCategoryMapper.toGarmentCategory("upper"))
        assertEquals(GarmentCategory.LOWER, WardrobeCategoryMapper.toGarmentCategory("lower"))
        assertEquals(GarmentCategory.OUTERWEAR, WardrobeCategoryMapper.toGarmentCategory("outerwear"))
        assertEquals(GarmentCategory.LINGERIE, WardrobeCategoryMapper.toGarmentCategory("lingerie"))
        assertEquals(GarmentCategory.SWIMWEAR, WardrobeCategoryMapper.toGarmentCategory("swimwear"))
    }

    @Test
    fun supportsDisplayAliasesAndIgnoresCase() {
        assertEquals(GarmentCategory.UPPER, WardrobeCategoryMapper.toGarmentCategory("Tops"))
        assertEquals(GarmentCategory.LOWER, WardrobeCategoryMapper.toGarmentCategory("LOWER_BODY"))
        assertEquals(GarmentCategory.DRESS, WardrobeCategoryMapper.toGarmentCategory("Dresses"))
    }

    @Test
    fun unknownSavedCategoryDoesNotSilentlyBecomeDress() {
        assertEquals(GarmentCategory.UNDEFINED, WardrobeCategoryMapper.toGarmentCategory("unknown"))
    }
}
