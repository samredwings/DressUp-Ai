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
