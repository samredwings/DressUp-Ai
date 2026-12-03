package com.example.engine

import com.example.data.GarmentCategory
import org.junit.Assert.assertEquals
import org.junit.Test

class GarmentCategoryMapperTest {

    @Test
    fun mapsEveryCategoryToAValueAcceptedByCurrentHostedBackends() {
        assertEquals("dresses", GarmentCategoryMapper.toBackendCategory(GarmentCategory.DRESS))
        assertEquals("upper_body", GarmentCategoryMapper.toBackendCategory(GarmentCategory.UPPER))
        assertEquals("lower_body", GarmentCategoryMapper.toBackendCategory(GarmentCategory.LOWER))
        assertEquals("upper_body", GarmentCategoryMapper.toBackendCategory(GarmentCategory.OUTERWEAR))
        assertEquals("upper_body", GarmentCategoryMapper.toBackendCategory(GarmentCategory.LINGERIE))
        assertEquals("upper_body", GarmentCategoryMapper.toBackendCategory(GarmentCategory.SWIMWEAR))
        assertEquals("upper_body", GarmentCategoryMapper.toBackendCategory(GarmentCategory.UNDEFINED))
    }
}
