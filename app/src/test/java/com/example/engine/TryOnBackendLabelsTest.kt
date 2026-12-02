package com.example.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TryOnBackendLabelsTest {
    @Test
    fun hostedLabelIsOnlyUsedForHostedSuccess() {
        assertEquals("hosted:huggingface", TryOnBackendLabels.hosted("huggingface"))
        assertTrue(TryOnBackendLabels.isHosted(TryOnBackendLabels.hosted("huggingface")))
    }

    @Test
    fun localAndFallbackLabelsAreNotReportedAsHosted() {
        assertFalse(TryOnBackendLabels.isHosted(TryOnBackendLabels.LOCAL_PREVIEW))
        assertFalse(TryOnBackendLabels.isHosted(TryOnBackendLabels.ON_DEVICE_PREVIEW))
        assertFalse(TryOnBackendLabels.isHosted(TryOnBackendLabels.LOCAL_FALLBACK))
    }
}
