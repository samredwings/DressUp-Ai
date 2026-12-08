package com.example.engine

/** Builds an actionable error when a requested hosted generation cannot run. */
internal object TryOnCloudFailure {
    fun toError(backendName: String, cause: Throwable): TryOnState.Error {
        val detail = cause.message
            ?.replace(Regex("\\s+"), " ")
            ?.take(220)
            ?.takeIf { it.isNotBlank() }
            ?: "The provider could not complete this request."
        return TryOnState.Error(
            message = "$backendName try-on failed: $detail Choose Retry, connect a compatible backend, or use Local preview.",
            recoverable = true,
            fallbackOptions = listOf("local_preview", "connect_backend")
        )
    }
}
