package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.FileInputStream
import java.nio.channels.FileChannel
import java.nio.MappedByteBuffer
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.AtomicMoveNotSupportedException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * MODEL MANAGER
 *
 * Manages on-device AI models for try-on processing.
 * Pure Android - no ONNX, no OpenCV dependencies.
 * Models are downloaded from HuggingFace/GitHub and stored locally.
 */
class ModelManager(private val context: Context) {

    companion object {
        private const val TAG = "ModelManager"

        internal const val POSE_MODEL_FILE_NAME = "pose_landmarker_lite.task"
        internal const val POSE_MODEL_EXPECTED_BYTES = 5_777_746L
        internal const val POSE_MODEL_MAX_BYTES = 8L * 1024 * 1024
        internal const val POSE_MODEL_SHA256 =
            "59929e1d1ee95287735ddd833b19cf4ac46d29bc7afddbbf6753c459690d574a"
        internal const val SEGMENTATION_MODEL_FILE_NAME = "selfie_multiclass_256x256.tflite"
        internal const val SEGMENTATION_MODEL_EXPECTED_BYTES = 16_371_837L
        internal const val SEGMENTATION_MODEL_URL =
            "https://storage.googleapis.com/mediapipe-models/image_segmenter/selfie_multiclass_256x256/float32/latest/selfie_multiclass_256x256.tflite"
        internal const val SEGMENTATION_MODEL_MAX_BYTES = 24L * 1024 * 1024
        internal const val SEGMENTATION_MODEL_SHA256 =
            "c6748b1253a99067ef71f7e26ca71096cd449baefa8f101900ea23016507e0e0"
        internal const val MAX_MODEL_DOWNLOAD_ATTEMPTS = 2

        internal fun shouldRetryModelDownload(attemptNumber: Int): Boolean =
            attemptNumber in 1 until MAX_MODEL_DOWNLOAD_ATTEMPTS

        // Free model sources (direct download URLs).
        private val MODEL_SOURCES = mapOf(
            "mediapipe_pose" to "https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/latest/pose_landmarker_lite.task",
            "mediapipe_segmentation" to SEGMENTATION_MODEL_URL
        )

        internal data class ModelArtifact(
            val fileName: String,
            val expectedBytes: Long,
            val maxBytes: Long,
            val sha256: String
        )

        internal fun modelArtifactFor(modelName: String): ModelArtifact? = when (modelName) {
            "mediapipe_pose" -> ModelArtifact(
                POSE_MODEL_FILE_NAME, POSE_MODEL_EXPECTED_BYTES,
                POSE_MODEL_MAX_BYTES, POSE_MODEL_SHA256
            )
            "mediapipe_segmentation" -> ModelArtifact(
                SEGMENTATION_MODEL_FILE_NAME, SEGMENTATION_MODEL_EXPECTED_BYTES,
                SEGMENTATION_MODEL_MAX_BYTES, SEGMENTATION_MODEL_SHA256
            )
            else -> null
        }

        internal fun modelFileNameFor(modelName: String): String? =
            modelArtifactFor(modelName)?.fileName

        /** Verify a model before it is exposed to MediaPipe or replaces a valid copy. */
        internal fun isValidModelArtifact(
            file: File,
            expectedBytes: Long,
            maxBytes: Long,
            expectedSha256: String
        ): Boolean {
            if (!file.isFile || expectedBytes <= 0L || file.length() != expectedBytes ||
                file.length() > maxBytes || !expectedSha256.matches(Regex("[a-fA-F0-9]{64}"))) {
                return false
            }
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            val expected = expectedSha256.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            return MessageDigest.isEqual(digest.digest(), expected)
        }

        data class ModelInfo(
            val name: String,
            val fileName: String,
            val sizeMb: Float,
            val category: ModelCategory,
            val description: String
        )

        enum class ModelCategory {
            POSE, SEGMENTATION, ENHANCEMENT
        }

        val SUPPORTED_MODELS = listOf(
            ModelInfo(
                name = "Pose Detector (Lite)",
                fileName = POSE_MODEL_FILE_NAME,
                sizeMb = 5.5f,
                category = ModelCategory.POSE,
                description = "Lightweight pose detection for all devices"
            ),
            ModelInfo(
                name = "Selfie Segmentation",
                fileName = SEGMENTATION_MODEL_FILE_NAME,
                sizeMb = 16.4f,
                category = ModelCategory.SEGMENTATION,
                description = "Multi-class segmentation for clothes, skin, hair, and background"
            )
        )
    }

    private val modelsDir = File(context.filesDir, "models").apply { mkdirs() }
    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    // ---------------------------------------------------------------- public API

    fun getModelsDirectory(): File = modelsDir

    fun listDownloadedModels(): List<File> {
        return modelsDir.listFiles()?.filter { it.isFile && isModelDownloaded(it.name) } ?: emptyList()
    }

    fun isModelDownloaded(fileName: String): Boolean {
        val artifact = when (fileName) {
            POSE_MODEL_FILE_NAME -> modelArtifactFor("mediapipe_pose")
            SEGMENTATION_MODEL_FILE_NAME -> modelArtifactFor("mediapipe_segmentation")
            else -> null
        } ?: return false
        val file = File(modelsDir, fileName)
        val valid = isValidModelArtifact(file, artifact.expectedBytes, artifact.maxBytes, artifact.sha256)
        if (valid) file.setLastModified(System.currentTimeMillis())
        return valid
    }

    fun getModelPath(fileName: String): String? {
        if (!isModelDownloaded(fileName)) return null
        return File(modelsDir, fileName).absolutePath
    }

    /**
     * Maps a downloaded model into a read-only direct buffer accepted by
     * MediaPipe BaseOptions.setModelAssetBuffer().
     */
    fun getMappedModelBuffer(fileName: String): MappedByteBuffer? {
        if (!isModelDownloaded(fileName)) return null
        val file = File(modelsDir, fileName)
        return FileInputStream(file).channel.use { channel ->
            channel.map(FileChannel.MapMode.READ_ONLY, 0L, channel.size())
        }
    }

    /**
     * Downloads a model with progress tracking.
     */
    fun downloadModel(modelName: String): Flow<DownloadProgress> = flow {
        var partialDownload: File? = null
        try {
            val url = MODEL_SOURCES[modelName]
                ?: throw IllegalArgumentException("Unknown model: $modelName")

            val artifact = modelArtifactFor(modelName)
                ?: throw IllegalArgumentException("Unknown model: $modelName")
            val fileName = artifact.fileName

            val outputFile = File(modelsDir, fileName)
            if (isModelDownloaded(fileName)) {
                emit(DownloadProgress.Success(outputFile.absolutePath))
                return@flow
            }
            val tempFile = File(modelsDir, "$fileName.part")
            partialDownload = tempFile
            val maxBytes = artifact.maxBytes
            val digest = MessageDigest.getInstance("SHA-256")

            emit(DownloadProgress.Starting)

            val request = Request.Builder().url(url).build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Download failed: HTTP ${response.code}")
                }
                val body = response.body ?: throw IllegalStateException("Empty response")
                val totalBytes = body.contentLength()
                if (totalBytes != artifact.expectedBytes || totalBytes > maxBytes) {
                    throw IllegalStateException("Model size does not match the pinned catalogue entry")
                }

                var downloadedBytes = 0L
                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val bytesRead = input.read(buffer)
                            if (bytesRead == -1) break
                            downloadedBytes += bytesRead
                            digest.update(buffer, 0, bytesRead)
                            if (downloadedBytes > maxBytes) {
                                throw IllegalStateException("Model download exceeds size limit")
                            }
                            output.write(buffer, 0, bytesRead)
                            if (totalBytes > 0) {
                                val progress = (downloadedBytes * 100 / totalBytes).toInt().coerceAtMost(100)
                                emit(DownloadProgress.Progress(progress, downloadedBytes, totalBytes))
                            }
                        }
                        output.flush()
                    }
                }
                if (downloadedBytes != artifact.expectedBytes) {
                    throw IllegalStateException("Downloaded model size does not match the pinned catalogue entry")
                }
            }

            val actualSha256 = digest.digest().joinToString("") { byte -> "%02x".format(byte) }
            if (!actualSha256.equals(artifact.sha256, ignoreCase = true)) {
                throw IllegalStateException("Model checksum mismatch for $modelName")
            }

            try {
                Files.move(tempFile.toPath(), outputFile.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tempFile.toPath(), outputFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }

            emit(DownloadProgress.Success(outputFile.absolutePath))

        } catch (e: CancellationException) {
            partialDownload?.delete()
            throw e
        } catch (e: Exception) {
            partialDownload?.delete()
            emit(DownloadProgress.Error(e.message ?: "Unknown error"))
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Deletes a downloaded model.
     */
    suspend fun deleteModel(fileName: String) = withContext(Dispatchers.IO) {
        File(modelsDir, fileName).delete()
    }

    /**
     * Gets total storage used by models.
     */
    fun getStorageUsed(): Long {
        return listDownloadedModels().sumOf { it.length() }
    }

    /**
     * Ensures required models are available.
     * Returns list of missing model names.
     */
    fun checkRequiredModels(): List<String> {
        val missing = mutableListOf<String>()
        if (!isModelDownloaded(POSE_MODEL_FILE_NAME)) {
            missing.add("mediapipe_pose")
        }
        if (!isModelDownloaded(SEGMENTATION_MODEL_FILE_NAME)) {
            missing.add("mediapipe_segmentation")
        }
        return missing
    }

    // ---------------------------------------------------------------- download progress

    sealed class DownloadProgress {
        object Starting : DownloadProgress()
        data class Progress(val percent: Int, val bytesDownloaded: Long, val totalBytes: Long) : DownloadProgress()
        data class Success(val filePath: String) : DownloadProgress()
        data class Error(val message: String) : DownloadProgress()
    }
}
