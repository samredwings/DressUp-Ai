package com.example.engine.autocolab

import com.example.data.GarmentCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HuggingFaceWorkflowMapperTest {

    @Test
    fun mapsUpperBodyAndDressToWorkflowsPublishedByTheSpace() {
        assertEquals("top", HuggingFaceWorkflowMapper.toWorkflow(GarmentCategory.UPPER))
        assertEquals("top", HuggingFaceWorkflowMapper.toWorkflow(GarmentCategory.OUTERWEAR))
        assertEquals("top", HuggingFaceWorkflowMapper.toWorkflow(GarmentCategory.LINGERIE))
        assertEquals("top", HuggingFaceWorkflowMapper.toWorkflow(GarmentCategory.SWIMWEAR))
        assertEquals("dress", HuggingFaceWorkflowMapper.toWorkflow(GarmentCategory.DRESS))
    }

    @Test
    fun rejectsLowerBodyInsteadOfSendingItToTheDressWorkflow() {
        val error = runCatching {
            HuggingFaceWorkflowMapper.toWorkflow(GarmentCategory.LOWER)
        }.exceptionOrNull()

        assertTrue(error is UnsupportedOperationException)
        assertTrue(error?.message.orEmpty().contains("lower-body", ignoreCase = true))
        assertTrue(error?.message.orEmpty().contains("Colab", ignoreCase = true))
    }

    @Test
    fun rejectsUndefinedCategoryInsteadOfGuessingAWorkflow() {
        val error = runCatching {
            HuggingFaceWorkflowMapper.toWorkflow(GarmentCategory.UNDEFINED)
        }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
    }
}
