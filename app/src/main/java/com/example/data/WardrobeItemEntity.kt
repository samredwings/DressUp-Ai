package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room Entity for wardrobe items.
 * Reactive persistence with Flow-based queries.
 */
@Entity(tableName = "wardrobe_items")
data class WardrobeItemEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val category: String,
    val localUri: String,
    val thumbnailUri: String = "",
    val createdAt: Long = System.currentTimeMillis()
)


/** Creates a validated wardrobe entry from the original selected garment photo. */
internal fun createWardrobeItemEntity(
    name: String,
    category: String,
    localUri: String
): WardrobeItemEntity {
    val normalizedName = name.trim()
    val normalizedCategory = category.trim()
    val normalizedUri = localUri.trim()
    require(normalizedName.isNotEmpty()) { "Wardrobe item name must not be blank" }
    require(normalizedCategory.isNotEmpty()) { "Wardrobe item category must not be blank" }
    require(normalizedUri.isNotEmpty()) { "Wardrobe item URI must not be blank" }

    return WardrobeItemEntity(
        name = normalizedName,
        category = normalizedCategory,
        localUri = normalizedUri,
        thumbnailUri = normalizedUri
    )
}
