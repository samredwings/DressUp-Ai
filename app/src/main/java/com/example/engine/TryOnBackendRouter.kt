package com.example.engine

/**
 * Resolves the selected GPU backend to an explicitly implemented provider.
 * Unsupported IDs fail closed rather than sending images to another provider.
 */
internal object TryOnBackendRouter {

    enum class Route {
        SELF_HOSTED,
        COLAB,
        KAGGLE,
        HUGGING_FACE
    }

    data class BackendCandidate(
        val id: String,
        val isAvailable: Boolean,
        val isActive: Boolean
    )

    /** Prefer active GPU backends, then reachable HF, then Colab as the launch fallback. */
    fun selectBackendToConnect(candidates: List<BackendCandidate>): String {
        val supported = candidates.filter { isImplemented(it.id) }
        val active = supported.filter { it.isActive }
        listOf("selfhosted", "kaggle", "colab").firstOrNull { id ->
            active.any { it.id.equals(id, ignoreCase = true) }
        }?.let { return it }

        if (supported.any { it.id.equals("huggingface", ignoreCase = true) && it.isAvailable }) {
            return "huggingface"
        }
        if (supported.any { it.id.equals("colab", ignoreCase = true) }) return "colab"
        return supported.firstOrNull { it.isAvailable }?.id ?: "colab"
    }

    fun isImplemented(backendId: String): Boolean =
        runCatching { resolve(backendId) }.isSuccess

    fun resolve(backendId: String): Route = when (backendId.trim().lowercase()) {
        "selfhosted", "ngrok" -> Route.SELF_HOSTED
        "colab" -> Route.COLAB
        "kaggle" -> Route.KAGGLE
        "huggingface" -> Route.HUGGING_FACE
        else -> throw IllegalArgumentException(
            "Try-on backend '$backendId' is not implemented. Select self-hosted, Colab, Kaggle, or Hugging Face."
        )
    }
}
