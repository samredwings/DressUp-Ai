package com.example.engine.autocolab

/** Parses terminal events from Gradio's Server-Sent Events generation endpoint. */
object GradioEventParser {
    fun errorMessageFromSse(body: String): String? {
        val normalized = body.filter { it != 13.toChar() }
        val events = normalized.split("${10.toChar()}${10.toChar()}")
        for (chunk in events.asReversed()) {
            val lines = chunk.lineSequence().toList()
            val event = lines.firstOrNull { it.startsWith("event:") }
                ?.substringAfter("event:")?.trim()
            if (event != "error") continue
            val data = lines.firstOrNull { it.startsWith("data:") }
                ?.substringAfter("data:")?.trim().orEmpty()
            if (data.isBlank() || data == "null") {
                return "The provider returned no error details. It may be busy or its model service may be unavailable."
            }
            return data.removeSurrounding("\"")
                .replace(Regex("\\s+"), " ")
                .take(500)
        }
        return null
    }

    fun resultUrlFromSse(body: String): String? {
        val normalized = body.filter { it != 13.toChar() }
        val events = normalized.split("${10.toChar()}${10.toChar()}")
        for (chunk in events.asReversed()) {
            val lines = chunk.lineSequence().toList()
            val event = lines.firstOrNull { it.startsWith("event:") }
                ?.substringAfter("event:")?.trim()
            if (event == "error") return null
            if (event != "complete") continue
            val data = lines.firstOrNull { it.startsWith("data:") }
                ?.substringAfter("data:")?.trim() ?: continue
            val url = Regex("""url":\s*"([^"]+)"""")
                .find(data)?.groupValues?.getOrNull(1)
            if (url?.startsWith("http") == true) return url
        }
        return null
    }
}
