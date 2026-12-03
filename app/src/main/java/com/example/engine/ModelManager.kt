package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.FileInputStream
import java.nio.channels.FileChannel
import java.nio.MappedByteBuffer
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
        internal const val SEGMENTATION_MODEL_FILE_NAME = "selfie_multiclass_256x256.tflite"
        internal const val SEGMENTATION_MODEL_URL =
            "https://storage.googleapis.com/mediapipe-models/image_segmenter/selfie_multiclass_256x256/float32/latest/selfie_multiclass_256x256.tflite"
        internal const val SEGMENTATION_MODEL_MAX_BYTES = 24L * 1024 * 1024
        internal const val SEGMENTATION_MODEL_SHA256 =
            "c6748b1253a99067ef71f7e26ca71096cd449baefa8f101900ea23016507e0e0"

        // Free model sources (direct download URLs).
        private val MODEL_SOURCES = mapOf(
            "mediapipe_pose" to "https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/latest/pose_landmarker_lite.task",
            "mediapipe_segmentation" to SEGMENTATION_MODEL_URL
        )

        internal fun modelFileNameFor(modelName: String): String? = when (modelName) {
            "mediapipe_pose" -> POSE_MODEL_FILE_NAME
            "mediapipe_segmentation" -> SEGMENTATION_MODEL_FILE_NAME
            else -> null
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
        return modelsDir.listFiles()?.filter { it.isFile } ?: emptyList()
    }

    fun isModelDownloaded(fileName: String): Boolean {
        val file = File(modelsDir, fileName)
        return file.isFile && file.length() > 0L
    }

    fun getModelPath(fileName: String): String? {
        val file = File(modelsDir, fileName)
        return if (file.isFile && file.length() > 0L) file.absolutePath else null
    }

    /**
     * Maps a downloaded model into a read-only direct buffer accepted by
     * MediaPipe BaseOptions.setModelAssetBuffer().
     */
    fun getMappedModelBuffer(fileName: String): MappedByteBuffer? {
        val file = File(modelsDir, fileName)
        if (!file.isFile || file.length() <= 0L) return null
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

            val fileName = modelFileNameFor(modelName)
                ?: throw IllegalArgumentException("Unknown model: $modelName")

            val outputFile = File(modelsDir, fileName)
            val tempFile = File(modelsDir, "$fileName.part")
            partialDownload = tempFile
            val maxBytes = when (modelName) {
                "mediapipe_pose" -> 16L * 1024 * 1024
                "mediapipe_segmentation" -> SEGMENTATION_MODEL_MAX_BYTES
                else -> throw IllegalArgumentException("Unsupported model: $modelName")
            }
            val digest = MessageDigest.getInstance("SHA-256")

            emit(DownloadProgress.Starting)

            val request = Request.Builder().url(url).build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Download failed: HTTP ${response.code}")
                }
                val body = response.body ?: throw IllegalStateException("Empty response")
                val totalBytes = body.contentLength()
                if (totalBytes > maxBytes) throw IllegalStateException("Model download exceeds size limit")

                var downloadedBytes = 0L
                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(8192)
                        while (true) {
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
                if (downloadedBytes == 0L) throw IllegalStateException("Downloaded model is empty")
            }

            if (modelName == "mediapipe_segmentation") {
                val actualSha256 = digest.digest().joinToString("") { byte -> "%02x".format(byte) }
                if (!actualSha256.equals(SEGMENTATION_MODEL_SHA256, ignoreCase = true)) {
                    throw IllegalStateException("Segmentation model checksum mismatch")
                }
            }

            if (outputFile.exists() && !outputFile.delete()) {
                throw IllegalStateException("Unable to replace the existing model")
            }
            if (!tempFile.renameTo(outputFile)) {
                throw IllegalStateException("Unable to finalize the model download")
            }

            emit(DownloadProgress.Success(outputFile.absolutePath))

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
        return modelsDir.listFiles()?.sumOf { it.length() } ?: 0L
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
