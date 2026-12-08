package com.example.data

import java.io.File
import java.net.URI
import java.util.UUID

/** Owns generated result files for as long as their Room history records are retained. */
internal class TryOnHistoryFileStore(historyDirectory: File) {
    private val directory = historyDirectory.canonicalFile

    fun createResultFile(): File {
        if (!directory.exists() && !directory.mkdirs()) {
            throw IllegalStateException("Could not create try-on history storage")
        }
        return File(directory, "tryon_${System.currentTimeMillis()}_${UUID.randomUUID()}.jpg")
    }

    /** Returns only file paths contained by this store; external/content URIs are never deleted. */
    fun resolveResultFile(uriString: String): File? {
        val candidate = runCatching {
            val uri = URI(uriString)
            when (uri.scheme?.lowercase()) {
                null -> File(uriString)
                "file" -> File(uri)
                else -> return null
            }
        }.getOrNull() ?: return null

        val canonicalCandidate = runCatching { candidate.canonicalFile }.getOrNull() ?: return null
        return canonicalCandidate.takeIf {
            it != directory && it.toPath().startsWith(directory.toPath())
        }
    }

    fun deleteResultFile(uriString: String): Boolean =
        resolveResultFile(uriString)?.let { it.isFile && it.delete() } ?: false
}
