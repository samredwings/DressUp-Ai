package com.example.data

/** Maps persisted wardrobe category values back to the try-on domain category. */
internal object WardrobeCategoryMapper {
    fun toGarmentCategory(value: String): GarmentCategory = when (value.trim().lowercase()) {
        "dress", "dresses" -> GarmentCategory.DRESS
        "upper", "tops", "upper_body" -> GarmentCategory.UPPER
        "lower", "bottoms", "lower_body" -> GarmentCategory.LOWER
        "outerwear" -> GarmentCategory.OUTERWEAR
        "lingerie" -> GarmentCategory.LINGERIE
        "swimwear" -> GarmentCategory.SWIMWEAR
        else -> GarmentCategory.UNDEFINED
    }
}
