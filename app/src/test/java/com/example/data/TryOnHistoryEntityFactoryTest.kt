package com.example.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TryOnHistoryEntityFactoryTest {
    @Test
    fun historyRecordKeepsBothInputUrisAndTheGeneratedOutput() {
        val history = createTryOnHistoryEntity(
            personImageUri = "content://media/person/123",
            garmentImageUri = "content://media/garment/456",
            resultImageUri = "file:///cache/result.png",
            backendUsed = "local_preview",
            processingTimeMs = 842L
        )

        assertEquals("content://media/person/123", history.personImageUri)
        assertEquals("content://media/garment/456", history.garmentImageUri)
        assertEquals("file:///cache/result.png", history.resultImageUri)
        assertEquals("local_preview", history.backendUsed)
        assertEquals(842L, history.processingTimeMs)
        assertTrue(history.success)
    }

    @Test(expected = IllegalArgumentException::class)
    fun historyRecordRejectsMissingSourceUris() {
        createTryOnHistoryEntity(
            personImageUri = "",
            garmentImageUri = "content://media/garment/456",
            resultImageUri = "file:///cache/result.png",
            backendUsed = "local_preview",
            processingTimeMs = 842L
        )
    }
}
