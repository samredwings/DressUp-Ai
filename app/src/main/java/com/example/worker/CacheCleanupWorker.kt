package com.example.worker

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.hilt.work.HiltWorker
import com.example.data.ModelCacheDao
import com.example.data.TryOnHistoryFileStore
import com.example.data.TryOnHistoryDao
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.File

/**
 * CACHE CLEANUP WORKER
 *
 * Periodically purges:
 * - Try-on history older than 30 days
 * - Model cache files unused for 30 days
 * - Temporary image files in cache directory older than 7 days
 *
 * Scheduled via WorkManager to run daily.
 */
@HiltWorker
class CacheCleanupWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val historyDao: TryOnHistoryDao,
    private val modelCacheDao: ModelCacheDao
) : CoroutineWorker(context, params) {

    companion object {
        private const val TAG = "CacheCleanupWorker"
        private const val HISTORY_RETENTION_DAYS = 30L
        private const val MODEL_RETENTION_DAYS = 30L
        private const val CACHE_RETENTION_DAYS = 7L
        const val WORK_NAME = "cache_cleanup"
        private val MODEL_FILE_NAMES = setOf("pose_landmarker_lite.task", "selfie_multiclass_256x256.tflite")

        internal fun isExpiredModelFile(name: String, lastModified: Long,
                                        modelCutoff: Long, partialCutoff: Long): Boolean =
            (name in MODEL_FILE_NAMES && lastModified < modelCutoff) ||
                (name.endsWith(".part") && lastModified < partialCutoff)
    }

    override suspend fun doWork(): Result {
        return try {
            Log.d(TAG, "Starting cache cleanup...")

            val now = System.currentTimeMillis()
            var cleanedCount = 0

            // 1. Clean old try-on history from Room
            val historyCutoff = now - (HISTORY_RETENTION_DAYS * 24 * 60 * 60 * 1000)
            val oldHistory = historyDao.getHistoryOlderThan(historyCutoff)
            val historyImageStore = TryOnHistoryFileStore(File(applicationContext.filesDir, "tryon_history"))
            oldHistory.forEach { history ->
                historyImageStore.deleteResultFile(history.resultImageUri)
            }
            historyDao.deleteOlderThan(historyCutoff)
            cleanedCount += oldHistory.size
            Log.d(TAG, "Cleaned ${oldHistory.size} history entries and their managed result images")

            // 2. Clean stale model cache
            val modelCutoff = now - (MODEL_RETENTION_DAYS * 24 * 60 * 60 * 1000)
            val partialCutoff = now - (CACHE_RETENTION_DAYS * 24 * 60 * 60 * 1000)
            val staleModels = modelCacheDao.getStaleModels(modelCutoff)
            val modelsRoot = File(applicationContext.filesDir, "models").canonicalFile
            staleModels.forEach { model ->
                // Model metadata is persisted locally; never trust it as an arbitrary
                // filesystem path. Only remove files contained in filesDir/models.
                val candidate = runCatching { File(model.filePath).canonicalFile }.getOrNull()
                if (candidate != null && candidate.toPath().startsWith(modelsRoot.toPath())) {
                    candidate.delete()
                } else {
                    Log.w(TAG, "Skipped model cache path outside models directory")
                }
                modelCacheDao.deleteModel(model)
                cleanedCount++
            }
            // MediaPipe files are managed directly by ModelManager rather than Room.
            // Apply the same 30-day last-used policy and clear abandoned .part files after 7 days.
            modelsRoot.listFiles()?.forEach { file ->
                if (file.isFile && isExpiredModelFile(file.name, file.lastModified(), modelCutoff, partialCutoff)) {
                    if (file.delete()) cleanedCount++
                }
            }
            Log.d(TAG, "Cleaned ${staleModels.size} tracked models and expired model artifacts")

            // 3. Clean temp cache files
            val cacheDir = applicationContext.cacheDir
            val cacheCutoff = now - (CACHE_RETENTION_DAYS * 24 * 60 * 60 * 1000)
            cacheDir.listFiles()?.forEach { file ->
                val expiredTemporary = file.name.startsWith("temp_") && file.lastModified() < cacheCutoff
                // Legacy results were written to cacheDir before persistent history storage existed.
                // Keep them for the same 30-day period as their Room rows.
                val expiredLegacyHistory = file.name.startsWith("tryon_") && file.lastModified() < historyCutoff
                if (expiredTemporary || expiredLegacyHistory) {
                    if (file.delete()) cleanedCount++
                }
            }

            // 4. Clean old files in filesDir
            val filesDir = applicationContext.filesDir
            filesDir.listFiles()?.forEach { file ->
                if (file.isDirectory && file.name == "models") {
                    // Model artifacts were handled above using their last-used timestamps.
                    return@forEach
                }
                if (file.lastModified() < cacheCutoff && file.extension in listOf("jpg", "png", "webp")) {
                    if (file.delete()) cleanedCount++
                }
            }

            Log.d(TAG, "Cache cleanup complete. Total items cleaned: $cleanedCount")
            Result.success()

        } catch (e: Exception) {
            Log.e(TAG, "Cache cleanup failed", e)
            Result.retry()
        }
    }
}
