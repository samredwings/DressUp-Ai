package com.example.worker

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CacheCleanupWorkerTest {
    @Test
    fun onlyKnownModelFilesExpireAfterThirtyDays() {
        assertTrue(CacheCleanupWorker.isExpiredModelFile("pose_landmarker_lite.task", 10L, 20L, 30L))
        assertTrue(CacheCleanupWorker.isExpiredModelFile("selfie_multiclass_256x256.tflite", 10L, 20L, 30L))
        assertFalse(CacheCleanupWorker.isExpiredModelFile("user-photo.jpg", 10L, 20L, 30L))
        assertFalse(CacheCleanupWorker.isExpiredModelFile("pose_landmarker_lite.task", 25L, 20L, 30L))
    }

    @Test
    fun abandonedPartialDownloadsExpireAfterSevenDays() {
        assertTrue(CacheCleanupWorker.isExpiredModelFile("pose_landmarker_lite.task.part", 10L, 20L, 30L))
        assertFalse(CacheCleanupWorker.isExpiredModelFile("pose_landmarker_lite.task.part", 35L, 20L, 30L))
    }
}
