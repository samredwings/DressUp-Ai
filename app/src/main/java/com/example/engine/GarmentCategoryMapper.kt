package com.example.engine

import com.example.data.GarmentCategory

/** Maps UI garment types to the category values accepted by current hosted try-on APIs. */
internal object GarmentCategoryMapper {
    fun toBackendCategory(category: GarmentCategory): String = when (category) {
        GarmentCategory.DRESS -> "dresses"
        GarmentCategory.LOWER -> "lower_body"
        GarmentCategory.UPPER,
        GarmentCategory.OUTERWEAR,
        GarmentCategory.LINGERIE,
        GarmentCategory.SWIMWEAR,
        GarmentCategory.UNDEFINED -> "upper_body"
    }
}
