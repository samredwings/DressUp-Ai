package com.example.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TryOnCloudFailureTest {

    @Test
    fun hostedFailureProvidesExplicitRecoveryChoicesInsteadOfPretendingToSucceed() {
        val error = TryOnCloudFailure.toError(
            backendName = "huggingface",
            cause = IllegalStateException("provider is sleeping")
        )

        assertTrue(error.message.contains("huggingface"))
        assertTrue(error.message.contains("provider is sleeping"))
        assertEquals(listOf("local_preview", "connect_backend"), error.fallbackOptions)
        assertTrue(error.recoverable)
    }

    @Test
    fun hostedFailureMessageIsSingleLineAndBounded() {
        val error = TryOnCloudFailure.toError(
            backendName = "colab",
            cause = IllegalStateException("first line\n" + "x".repeat(500))
        )

        assertTrue(error.message.length < 320)
        assertFalseNewline(error.message)
    }

    private fun assertFalseNewline(value: String) {
        assertTrue(!value.contains('\n') && !value.contains('\r'))
    }
}
