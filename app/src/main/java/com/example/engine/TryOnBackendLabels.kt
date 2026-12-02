package com.example.engine

/** Stable labels for the inference path that actually produced a result. */
internal object TryOnBackendLabels {
    private const val HOSTED_PREFIX = "hosted:"

    const val LOCAL_PREVIEW = "local-overlay-preview"
    const val ON_DEVICE_PREVIEW = "on-device-overlay-preview"
    const val LOCAL_FALLBACK = "local-overlay-fallback"

    fun hosted(provider: String): String = HOSTED_PREFIX + provider

    fun isHosted(label: String): Boolean = label.startsWith(HOSTED_PREFIX)
}
