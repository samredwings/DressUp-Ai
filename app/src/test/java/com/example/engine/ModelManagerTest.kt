package com.example.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    fun unknownModelNamesDoNotResolveToAnArbitraryFile() {
        assertNull(ModelManager.modelFileNameFor("unknown_model"))
    }
}
