package com.example.engine.autocolab

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HuggingFaceSpaceContractTest {

    @Test
    fun recognizesTheGenerateEndpointPublishedByTheTryOnSpace() {
        assertTrue(HuggingFaceSpaceContract.supportsGeneration(setOf("/generate")))
    }

    @Test
    fun rejectsAReachableSpaceWithoutTheExpectedGenerateEndpoint() {
        assertFalse(HuggingFaceSpaceContract.supportsGeneration(setOf("/predict")))
    }

    @Test
    fun rejectsMissingEndpointMetadata() {
        assertFalse(HuggingFaceSpaceContract.supportsGeneration(emptySet()))
    }

    @Test
    fun publicSpaceCopyDoesNotPromiseAFixedMonthlyQuotaOrInstantProcessing() {
        assertTrue(HUGGINGFACE_SPACE_DETAIL.contains("queue", ignoreCase = true))
        assertTrue(HUGGINGFACE_SPACE_USAGE.contains("limits", ignoreCase = true))
        assertFalse(HUGGINGFACE_SPACE_USAGE.contains("req/month", ignoreCase = true))
        assertFalse(HUGGINGFACE_SPACE_DETAIL.contains("instant", ignoreCase = true))
    }
}
