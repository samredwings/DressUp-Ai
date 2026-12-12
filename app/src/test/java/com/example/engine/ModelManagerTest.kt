package com.example.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import org.junit.Test

class ModelManagerTest {

    @Test
    fun segmentationModelUsesTheSixClassClothesModel() {
        assertEquals(
            "selfie_multiclass_256x256.tflite",
            ModelManager.modelFileNameFor("mediapipe_segmentation")
        )
        assertEquals(
            "https://storage.googleapis.com/mediapipe-models/image_segmenter/selfie_multiclass_256x256/float32/latest/selfie_multiclass_256x256.tflite",
            ModelManager.SEGMENTATION_MODEL_URL
        )
    }

    @Test
    fun segmentationDownloadLimitCanHoldThePublishedModel() {
        assertTrue(ModelManager.SEGMENTATION_MODEL_MAX_BYTES >= 16_371_837L)
    }

    @Test
    fun poseModelHasPinnedOfficialIntegrityMetadata() {
        assertEquals(5_777_746L, ModelManager.POSE_MODEL_EXPECTED_BYTES)
        assertEquals(
            "59929e1d1ee95287735ddd833b19cf4ac46d29bc7afddbbf6753c459690d574a",
            ModelManager.POSE_MODEL_SHA256
        )
    }

    @Test
    fun downloadedModelMustMatchItsExpectedDigestAndSize() {
        val file = Files.createTempFile("dressup-model", ".bin").toFile()
        try {
            file.writeBytes("verified model".toByteArray())
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(file.readBytes()).joinToString("") { "%02x".format(it) }
            assertTrue(ModelManager.isValidModelArtifact(file, file.length(), 64, digest))
            assertFalse(ModelManager.isValidModelArtifact(file, file.length(), 64, "0".repeat(64)))
            assertFalse(ModelManager.isValidModelArtifact(file, file.length(), 2, digest))
        } finally {
            file.delete()
        }
    }

    @Test
    fun modelDownloadRetryIsBoundedToOneRetry() {
        assertEquals(2, ModelManager.MAX_MODEL_DOWNLOAD_ATTEMPTS)
        assertTrue(ModelManager.shouldRetryModelDownload(1))
        assertFalse(ModelManager.shouldRetryModelDownload(2))
        assertFalse(ModelManager.shouldRetryModelDownload(0))
    }

    @Test
    fun unknownModelNamesDoNotResolveToAnArbitraryFile() {
        assertNull(ModelManager.modelFileNameFor("unknown_model"))
    }
}
