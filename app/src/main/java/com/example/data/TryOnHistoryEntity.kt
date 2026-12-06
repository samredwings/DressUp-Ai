package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Entity for storing try-on generation history.
 */
@Entity(tableName = "tryon_history")
data class TryOnHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val personImageUri: String,
    val garmentImageUri: String,
    val resultImageUri: String,
    val garmentName: String = "",
    val category: String = "upper_body",
    val backendUsed: String = "local",
    val processingMode: String = "ultra_light",
    val success: Boolean = true,
    val errorMessage: String? = null,
    val processingTimeMs: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)


/** Builds a history row while preserving the source and generated image locations. */
internal fun createTryOnHistoryEntity(
    personImageUri: String,
    garmentImageUri: String,
    resultImageUri: String,
    backendUsed: String,
    processingTimeMs: Long,
    category: String = "upper_body"
): TryOnHistoryEntity {
    require(personImageUri.isNotBlank()) { "Person image URI must not be blank" }
    require(garmentImageUri.isNotBlank()) { "Garment image URI must not be blank" }
    require(resultImageUri.isNotBlank()) { "Result image URI must not be blank" }
    require(processingTimeMs >= 0L) { "Processing time must not be negative" }

    return TryOnHistoryEntity(
        personImageUri = personImageUri,
        garmentImageUri = garmentImageUri,
        resultImageUri = resultImageUri,
        category = category,
        backendUsed = backendUsed,
        processingTimeMs = processingTimeMs,
        success = true
    )
}
