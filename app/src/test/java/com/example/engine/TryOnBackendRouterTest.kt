package com.example.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class TryOnBackendRouterTest {

    @Test
    fun knownBackendIdsResolveToTheirOwnProvider() {
        assertEquals(TryOnBackendRouter.Route.SELF_HOSTED, TryOnBackendRouter.resolve("selfhosted"))
        assertEquals(TryOnBackendRouter.Route.SELF_HOSTED, TryOnBackendRouter.resolve("ngrok"))
        assertEquals(TryOnBackendRouter.Route.COLAB, TryOnBackendRouter.resolve("colab"))
        assertEquals(TryOnBackendRouter.Route.KAGGLE, TryOnBackendRouter.resolve("kaggle"))
        assertEquals(TryOnBackendRouter.Route.HUGGING_FACE, TryOnBackendRouter.resolve("huggingface"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun lightningDoesNotSilentlyRouteToHuggingFace() {
        TryOnBackendRouter.resolve("lightning")
    }

    @Test(expected = IllegalArgumentException::class)
    fun modalDoesNotSilentlyRouteToHuggingFace() {
        TryOnBackendRouter.resolve("modal")
    }

    @Test(expected = IllegalArgumentException::class)
    fun runPodDoesNotSilentlyRouteToHuggingFace() {
        TryOnBackendRouter.resolve("runpod")
    }

    @Test(expected = IllegalArgumentException::class)
    fun unknownBackendDoesNotSilentlyRouteToHuggingFace() {
        TryOnBackendRouter.resolve("not-a-backend")
    }
}
