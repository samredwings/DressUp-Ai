package com.example.engine.autocolab

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HuggingFaceSpaceContractTest {

    @Test
    fun recognizesTheGenerateEndpointPublishedByTheTryOnSpace() {
        assertTrue(HuggingFaceSpaceContract.supportsGeneration(setOf("/generate"), setOf("base_img", "garment_img", "workflow_choice", "mask_img"), setOf("eyewear", "footwear", "dress", "top")))
    }

    @Test
    fun rejectsAReachableSpaceWithoutTheExpectedGenerateEndpoint() {
        assertFalse(HuggingFaceSpaceContract.supportsGeneration(setOf("/predict"), setOf("base_img", "garment_img", "workflow_choice"), setOf("dress", "top")))
    }

    @Test
    fun rejectsMissingEndpointMetadata() {
        assertFalse(HuggingFaceSpaceContract.supportsGeneration(emptySet(), emptySet(), emptySet()))
    }

    @Test
    fun rejectsAnEndpointWithMismatchedInputNames() {
        assertFalse(HuggingFaceSpaceContract.supportsGeneration(setOf("/generate"), setOf("person", "garment", "category"), setOf("dress", "top")))
    }

    @Test
    fun rejectsAnEndpointWithoutTheWorkflowsUsedByTheApp() {
        assertFalse(HuggingFaceSpaceContract.supportsGeneration(setOf("/generate"), setOf("base_img", "garment_img", "workflow_choice"), setOf("eyewear", "footwear")))
    }

    @Test
    fun acceptsOnlySecureResultFilesFromTheConfiguredPublicSpace() {
        assertTrue(HuggingFaceSpaceContract.isTrustedResultUrl(
            "https://sm4ll-vton-sm4ll-vton-demo.hf.space/gradio_api/file=/tmp/result.webp"
        ))
    }

    @Test
    fun rejectsUntrustedOrInsecureResultFileUrls() {
        assertFalse(HuggingFaceSpaceContract.isTrustedResultUrl("http://sm4ll-vton-sm4ll-vton-demo.hf.space/file"))
        assertFalse(HuggingFaceSpaceContract.isTrustedResultUrl("https://attacker.example/file"))
        assertFalse(HuggingFaceSpaceContract.isTrustedResultUrl("https://user@sm4ll-vton-sm4ll-vton-demo.hf.space/file"))
        assertFalse(HuggingFaceSpaceContract.isTrustedResultUrl("https://sm4ll-vton-sm4ll-vton-demo.hf.space:8443/file"))
    }

    @Test
    fun publicSpaceCopyDoesNotPromiseAFixedMonthlyQuotaOrInstantProcessing() {
        assertTrue(HUGGINGFACE_SPACE_DETAIL.contains("queue", ignoreCase = true))
        assertTrue(HUGGINGFACE_SPACE_USAGE.contains("limits", ignoreCase = true))
        assertFalse(HUGGINGFACE_SPACE_USAGE.contains("req/month", ignoreCase = true))
        assertFalse(HUGGINGFACE_SPACE_DETAIL.contains("instant", ignoreCase = true))
    }
}
