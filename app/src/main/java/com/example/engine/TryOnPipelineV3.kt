package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.util.Log
import com.example.data.GarmentCategory
import com.example.data.TryOnHistoryEntity
import com.example.data.TryOnHistoryFileStore
import com.example.engine.autocolab.HuggingFaceManager
import com.example.engine.autocolab.UnifiedGpuManager
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.ByteBufferExtractor
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.imagesegmenter.ImageSegmenter
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

/**
 * PRODUCTION-GRADE TRY-ON PIPELINE V3
 *
 * Uses SelfieMulticlass (category 4 = clothes) for precise garment replacement.
 * Emits TryOnState via Flow for real-time UI progress tracking.
 *
 * 3-Tier architecture with automatic fallback:
 *   Tier 1: Ultra-Light (heuristic body region + Canvas overlay)
 *   Tier 2: On-Device AI (Pose landmarks + SelfieMulticlass clothes segmentation)
 *   Tier 3: Free Cloud GPU (HuggingFace / Colab / Kaggle via UnifiedGpuManager)
 *
 * All processing runs on Dispatchers.IO via flowOn().
 */
private data class TryOnOutput(val bitmap: Bitmap, val backendUsed: String)

class TryOnPipelineV3(
    private val context: Context,
    private val unifiedGpuManager: UnifiedGpuManager,
    private val freeCloudClient: FreeCloudClient,
    private val imageEnhancer: ImageEnhancer,
    private val modelManager: ModelManager,
    private val deviceProfiler: DeviceProfiler
) {

    companion object {
        private const val TAG = "TryOnPipelineV3"

        // SelfieMulticlass category indices
        private const val CATEGORY_BACKGROUND = 0
        private const val CATEGORY_HAIR = 1
        private const val CATEGORY_BODY_SKIN = 2
        private const val CATEGORY_FACE_SKIN = 3
        private const val CATEGORY_CLOTHES = 4
        private const val CATEGORY_OTHERS = 5
    }

    private val hfManager = HuggingFaceManager(context)
    private val historyImageStore = TryOnHistoryFileStore(File(context.filesDir, "tryon_history"))

    private var poseLandmarker: PoseLandmarker? = null
    private var imageSegmenter: ImageSegmenter? = null

    init {
        initializeMediaPipe()
    }

    private fun initializeMediaPipe() {
        // Pose Landmarker (lite) - loaded from the downloaded model cache or assets.
        if (poseLandmarker == null) {
            try {
                val baseOptions = createModelBaseOptions(
                    ModelManager.POSE_MODEL_FILE_NAME,
                    ModelManager.POSE_MODEL_FILE_NAME
                )
                if (baseOptions != null) {
                    val poseOptions = PoseLandmarker.PoseLandmarkerOptions.builder()
                        .setBaseOptions(baseOptions)
                        .setRunningMode(RunningMode.IMAGE)
                        .setNumPoses(1)
                        .setMinPoseDetectionConfidence(0.5f)
                        .setMinPosePresenceConfidence(0.5f)
                        .setMinTrackingConfidence(0.5f)
                        .build()
                    poseLandmarker = PoseLandmarker.createFromOptions(context, poseOptions)
                    Log.d(TAG, "PoseLandmarker (lite) initialized")
                } else {
                    Log.i(TAG, "Pose model is not downloaded or bundled yet")
                }
            } catch (e: LinkageError) {
                Log.w(TAG, "Pose model unavailable on this ABI: ${e.message}")
            } catch (e: Exception) {
                Log.w(TAG, "Pose model unavailable: ${e.message}")
            }
        }

        // SelfieMulticlass segmenter: category 4 represents clothing pixels.
        if (imageSegmenter == null) {
            try {
                val baseOptions = createModelBaseOptions(
                    ModelManager.SEGMENTATION_MODEL_FILE_NAME,
                    ModelManager.SEGMENTATION_MODEL_FILE_NAME
                )
                if (baseOptions != null) {
                    val segOptions = ImageSegmenter.ImageSegmenterOptions.builder()
                        .setBaseOptions(baseOptions)
                        .setRunningMode(RunningMode.IMAGE)
                        .setOutputCategoryMask(true)
                        .build()
                    imageSegmenter = ImageSegmenter.createFromOptions(context, segOptions)
                    Log.d(TAG, "SelfieMulticlass segmenter initialized")
                } else {
                    Log.i(TAG, "SelfieMulticlass model is not downloaded or bundled yet")
                }
            } catch (e: LinkageError) {
                Log.w(TAG, "SelfieMulticlass unavailable on this ABI: ${e.message}")
                imageSegmenter = null
            } catch (e: Exception) {
                Log.w(TAG, "SelfieMulticlass unavailable: ${e.message}")
                imageSegmenter = null
            }
        }
    }

    private fun createModelBaseOptions(downloadedFileName: String, assetFileName: String): BaseOptions? {
        val mappedBuffer = modelManager.getMappedModelBuffer(downloadedFileName)
        if (mappedBuffer != null) {
            return BaseOptions.builder().setModelAssetBuffer(mappedBuffer).build()
        }

        val assetExists = try {
            context.assets.open(assetFileName).use { true }
        } catch (_: Exception) {
            false
        }
        return if (assetExists) {
            BaseOptions.builder().setModelAssetPath(assetFileName).build()
        } else {
            null
        }
    }

    private suspend fun ensureRequiredModels(emit: suspend (TryOnState) -> Unit): Boolean {
        val missingModels = modelManager.checkRequiredModels()
        if (missingModels.isEmpty()) return true

        val availableStorageMb = deviceProfiler.getDeviceCapability().storageFreeMB
        if (availableStorageMb < 64L) {
            emit(TryOnState.Preprocessing("Not enough free storage for on-device AI models; using lightweight processing", 0.20f))
            return false
        }

        missingModels.forEachIndexed { index, modelName ->
            var downloaded = false
            var downloadError: String? = null
            for (attempt in 1..ModelManager.MAX_MODEL_DOWNLOAD_ATTEMPTS) {
                downloaded = false
                downloadError = null
                modelManager.downloadModel(modelName).collect { progress ->
                    when (progress) {
                        is ModelManager.DownloadProgress.Starting -> {
                            val retryLabel = if (attempt > 1) " (retry $attempt/${ModelManager.MAX_MODEL_DOWNLOAD_ATTEMPTS})" else ""
                            emit(TryOnState.Preprocessing("Downloading on-device AI model ${index + 1}/${missingModels.size}$retryLabel", 0.18f))
                        }
                        is ModelManager.DownloadProgress.Progress -> {
                            val baseProgress = 0.18f + (index * 0.035f)
                            val progressFraction = progress.percent / 1000f
                            emit(TryOnState.Preprocessing("Downloading on-device AI model ${index + 1}/${missingModels.size}: ${progress.percent}%", (baseProgress + progressFraction).coerceAtMost(0.25f)))
                        }
                        is ModelManager.DownloadProgress.Success -> downloaded = true
                        is ModelManager.DownloadProgress.Error -> downloadError = progress.message
                    }
                }
                if (downloaded) break
                if (ModelManager.shouldRetryModelDownload(attempt)) {
                    emit(TryOnState.Preprocessing("Model download failed; retrying once before using local preview", 0.24f))
                }
            }
            if (!downloaded) {
                Log.w(TAG, "On-device model download failed for $modelName: ${downloadError ?: "no success signal"}")
                emit(TryOnState.Preprocessing("On-device AI model unavailable; using the clearly labelled lightweight local preview", 0.25f))
                return false
            }
        }
        return modelManager.checkRequiredModels().isEmpty()
    }

    /**
     * Main entry point. Executes try-on with real-time state emission.
     *
     * @param personImage The user's photo
     * @param garmentImage The garment to try on
     * @param category Garment category for body region detection
     * @param preferCloud If true, attempts cloud generation first
     */
    fun executeTryOn(
        personImage: Bitmap,
        garmentImage: Bitmap,
        category: GarmentCategory = GarmentCategory.UPPER,
        preferCloud: Boolean = false
    ): Flow<TryOnState> = flow {
        val startTime = System.currentTimeMillis()

        if (!currentCoroutineContext().isActive) {
            emit(TryOnState.Cancelled())
            return@flow
        }

        emit(TryOnState.Preprocessing("Loading and validating images", 0.05f))

        try {
            // Validate inputs
            if (personImage.width < 64 || personImage.height < 64) {
                emit(TryOnState.Error("Person image too small. Minimum 64x64 required.", false))
                return@flow
            }
            if (garmentImage.width < 64 || garmentImage.height < 64) {
                emit(TryOnState.Error("Garment image too small. Minimum 64x64 required.", false))
                return@flow
            }

            emit(TryOnState.Preprocessing("Analyzing device capability", 0.15f))
            var capability = deviceProfiler.getDeviceCapability()
            if (!preferCloud && capability.hardwareSupportsMode2 && !capability.modelsAvailable) {
                if (ensureRequiredModels { state -> emit(state) }) {
                    initializeMediaPipe()
                    if (poseLandmarker == null || imageSegmenter == null) {
                        emit(TryOnState.Preprocessing("On-device AI models downloaded but could not initialize; using the clearly labelled local preview", 0.25f))
                    }
                }
                capability = deviceProfiler.getDeviceCapability()
            }
            val mediaPipeReady = poseLandmarker != null && imageSegmenter != null
            val mode = if (
                capability.recommendedMode == DeviceProfiler.ProcessingMode.ON_DEVICE_AI && mediaPipeReady
            ) {
                DeviceProfiler.ProcessingMode.ON_DEVICE_AI
            } else {
                DeviceProfiler.ProcessingMode.ULTRA_LIGHT
            }
            Log.d(TAG, "Device: $capability, MediaPipe ready: $mediaPipeReady, Mode: $mode")
            if (!preferCloud && mode != DeviceProfiler.ProcessingMode.ON_DEVICE_AI) {
                emit(TryOnState.Preprocessing("On-device AI is unavailable; using the clearly labelled lightweight local preview", 0.28f))
            }

            emit(TryOnState.Preprocessing("Preparing images", 0.30f))

            val output = when {
                preferCloud -> {
                    executeCloudTier(personImage, garmentImage, category) { state -> emit(state) }
                }
                mode == DeviceProfiler.ProcessingMode.ON_DEVICE_AI -> {
                    executeOnDeviceTier(personImage, garmentImage, category) { state -> emit(state) }
                        ?.let { TryOnOutput(it, TryOnBackendLabels.ON_DEVICE_PREVIEW) }
                }
                else -> {
                    executeUltraLightTier(personImage, garmentImage, category) { state -> emit(state) }
                        ?.let { TryOnOutput(it, TryOnBackendLabels.LOCAL_PREVIEW) }
                }
            }

            if (output != null) {
                emit(TryOnState.SavingResult("Saving result", 0.95f))
                val uri = saveBitmapToHistory(output.bitmap)
                val elapsed = System.currentTimeMillis() - startTime
                emit(TryOnState.Success(output.bitmap, uri, elapsed, output.backendUsed))
            }

        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Log.e(TAG, "Pipeline error", e)
            emit(TryOnState.Error(
                message = e.message ?: "Unknown pipeline error",
                recoverable = true,
                fallbackOptions = listOf("huggingface", "ultra_light")
            ))
        }
    }.flowOn(Dispatchers.IO)

    // ---------------------------------------------------------------- tier 1: ultra-light

    private suspend fun executeUltraLightTier(
        personImage: Bitmap,
        garmentImage: Bitmap,
        category: GarmentCategory,
        emit: suspend (TryOnState) -> Unit
    ): Bitmap? {
        emit(TryOnState.DetectingBody("Detecting body region", 0.3f))
        val bodyRect = detectBodyRegionSafe(personImage, category)

        emit(TryOnState.GarmentWarping("Positioning garment", 0.5f))
        val result = personImage.copy(Bitmap.Config.ARGB_8888, true)!!
        val canvas = Canvas(result)

        val isolatedGarment = isolateLightBackground(garmentImage)
        val scaledGarment = Bitmap.createScaledBitmap(
            isolatedGarment, bodyRect.width(), bodyRect.height(), true
        )
        if (isolatedGarment !== garmentImage) isolatedGarment.recycle()

        val paint = Paint().apply {
            alpha = 255
            isFilterBitmap = true
            isDither = true
        }

        canvas.drawBitmap(scaledGarment, bodyRect.left.toFloat(), bodyRect.top.toFloat(), paint)
        scaledGarment.recycle()

        emit(TryOnState.EnhancingImage("Applying enhancements", 0.8f))
        return imageEnhancer.enhanceTryOnResult(result, personImage)
    }

    /** Removes a plain white product-photo background and crops to the garment silhouette. */
    private fun isolateLightBackground(source: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)
        val background = findLightBackgroundPixels(pixels, width, height)
        var left = width
        var top = height
        var right = -1
        var bottom = -1
        for (index in pixels.indices) {
            if (background[index]) {
                pixels[index] = pixels[index] and 0x00FFFFFF
            } else if (android.graphics.Color.alpha(pixels[index]) > 16) {
                val x = index % width
                val y = index / width
                left = min(left, x)
                top = min(top, y)
                right = max(right, x)
                bottom = max(bottom, y)
            }
        }
        if (right < left || bottom < top) return source
        val isolated = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        isolated.setPixels(pixels, 0, width, 0, 0, width, height)
        val cropped = Bitmap.createBitmap(isolated, left, top, right - left + 1, bottom - top + 1)
        isolated.recycle()
        return cropped
    }

    // ---------------------------------------------------------------- tier 2: on-device AI

    private suspend fun executeOnDeviceTier(
        personImage: Bitmap,
        garmentImage: Bitmap,
        category: GarmentCategory,
        emit: suspend (TryOnState) -> Unit
    ): Bitmap? {
        val width = personImage.width
        val height = personImage.height

        emit(TryOnState.Segmenting("Segmenting clothes region", 0.35f))
        val mask = getSegmentationMask(personImage)

        emit(TryOnState.DetectingBody("Detecting body landmarks", 0.45f))
        val bodyRect = detectBodyRegionSafe(personImage, category)

        emit(TryOnState.GarmentWarping("Replacing clothes with new garment", 0.6f))
        val scaledGarment = Bitmap.createScaledBitmap(
            garmentImage, bodyRect.width(), bodyRect.height(), true
        )

        // Use SelfieMulticlass clothes mask (category 4) if available
        val clothesMaskBitmap = if (mask != null && imageSegmenter != null) {
            createClothesMaskBitmap(mask, width, height)
        } else {
            // Fallback: heuristic rectangle mask
            Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8).apply {
                val c = Canvas(this)
                c.drawRect(bodyRect, Paint().apply { alpha = 255 })
            }
        }

        val blended = blendWithClothesMask(personImage, scaledGarment, clothesMaskBitmap, bodyRect)
        scaledGarment.recycle()
        clothesMaskBitmap.recycle()

        emit(TryOnState.EnhancingImage("Enhancing photorealism", 0.85f))
        return imageEnhancer.enhanceTryOnResult(blended, personImage)
    }

    // ---------------------------------------------------------------- tier 3: free cloud

    private suspend fun executeCloudTier(
        personImage: Bitmap,
        garmentImage: Bitmap,
        category: GarmentCategory,
        emit: suspend (TryOnState) -> Unit
    ): TryOnOutput? {
        val connected = unifiedGpuManager.state.value as? UnifiedGpuManager.UnifiedState.Connected
        val backendName = connected?.backend?.id ?: "huggingface"
        emit(TryOnState.CloudGenerating("Connecting to free AI backend", 0.3f, backendName))

        val categoryStr = GarmentCategoryMapper.toBackendCategory(category)

        return try {
            emit(TryOnState.CloudGenerating("Generating photorealistic try-on", 0.5f, backendName))
            val generated = when (TryOnBackendRouter.resolve(backendName)) {
                TryOnBackendRouter.Route.SELF_HOSTED ->
                    freeCloudClient.generateWithNgrok(personImage, garmentImage, categoryStr)
                TryOnBackendRouter.Route.COLAB ->
                    freeCloudClient.generateWithColab(personImage, garmentImage, categoryStr)
                TryOnBackendRouter.Route.KAGGLE ->
                    freeCloudClient.generateWithKaggle(personImage, garmentImage, categoryStr)
                TryOnBackendRouter.Route.HUGGING_FACE ->
                    hfManager.generateTryOn(personImage, garmentImage, categoryStr)
            }

            emit(TryOnState.EnhancingImage("Post-processing result", 0.85f))
            TryOnOutput(
                imageEnhancer.enhanceTryOnResult(generated, personImage),
                TryOnBackendLabels.hosted(backendName)
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Log.w(TAG, "Hosted try-on failed", e)
            emit(TryOnCloudFailure.toError(backendName, e))
            // Do not silently report a geometric overlay as successful AI
            // inference. The UI offers Local preview as an explicit user choice.
            null
        }
    }

    // ---------------------------------------------------------------- body detection

    /**
     * Detects body region using pose landmarks when available,
     * falls back to heuristic rectangle detection.
     */
    private fun detectBodyRegionSafe(bitmap: Bitmap, category: GarmentCategory): Rect {
        if (poseLandmarker == null) return detectBodyRegionHeuristic(bitmap, category)
        return try {
            val mpImage = BitmapImageBuilder(bitmap).build()
            try {
                val landmarks = poseLandmarker?.detect(mpImage)?.landmarks()?.firstOrNull()
                if (landmarks != null && landmarks.size >= 33) {
                    detectBodyRegionFromLandmarks(bitmap, landmarks, category)
                } else {
                    detectBodyRegionHeuristic(bitmap, category)
                }
            } finally {
                mpImage.close()
            }
        } catch (e: LinkageError) {
            Log.w(TAG, "Pose detection unavailable on this ABI; using heuristic fallback")
            detectBodyRegionHeuristic(bitmap, category)
        } catch (e: Exception) {
            Log.w(TAG, "Pose detection failed, using heuristic fallback")
            detectBodyRegionHeuristic(bitmap, category)
        }
    }

    /**
     * Landmark-aware body region detection using Pose Landmarker.
     * Key landmarks: 11=left shoulder, 12=right shoulder, 23=left hip, 24=right hip
     */
    private fun detectBodyRegionFromLandmarks(
        bitmap: Bitmap,
        landmarks: List<com.google.mediapipe.tasks.components.containers.NormalizedLandmark>,
        category: GarmentCategory
    ): Rect {
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()

        val leftShoulder = landmarks[11]
        val rightShoulder = landmarks[12]
        val leftHip = landmarks[23]
        val rightHip = landmarks[24]

        return when (category) {
            GarmentCategory.UPPER, GarmentCategory.OUTERWEAR -> {
                val left = (min(leftShoulder.x(), rightShoulder.x()) * w * 0.85f).toInt()
                    .coerceAtLeast(0)
                val top = (min(leftShoulder.y(), rightShoulder.y()) * h * 0.9f).toInt()
                    .coerceAtLeast(0)
                val right = (max(leftShoulder.x(), rightShoulder.x()) * w * 1.15f).toInt()
                    .coerceAtMost(bitmap.width)
                val bottom = (((leftHip.y() + rightHip.y()) / 2f) * h * 1.05f).toInt()
                    .coerceAtMost(bitmap.height)
                Rect(left, top, right, bottom)
            }
            GarmentCategory.LINGERIE -> {
                val shoulderY = (leftShoulder.y() + rightShoulder.y()) / 2f
                val hipY = (leftHip.y() + rightHip.y()) / 2f
                val left = (min(leftShoulder.x(), rightShoulder.x()) * w * 0.9f).toInt().coerceAtLeast(0)
                val right = (max(leftShoulder.x(), rightShoulder.x()) * w * 1.1f).toInt().coerceAtMost(bitmap.width)
                val top = (shoulderY * h * 0.95f).toInt().coerceAtLeast(0)
                val bottom = (((shoulderY + hipY) / 2f) * h).toInt().coerceAtMost(bitmap.height)
                Rect(left, top, right, bottom)
            }
            GarmentCategory.SWIMWEAR -> {
                val left = (min(min(leftShoulder.x(), leftHip.x()), min(rightShoulder.x(), rightHip.x())) * w * 0.9f)
                    .toInt().coerceAtLeast(0)
                val right = (max(max(leftShoulder.x(), leftHip.x()), max(rightShoulder.x(), rightHip.x())) * w * 1.1f)
                    .toInt().coerceAtMost(bitmap.width)
                val top = (min(leftShoulder.y(), rightShoulder.y()) * h * 0.9f).toInt().coerceAtLeast(0)
                val bottom = (max(leftHip.y(), rightHip.y()) * h * 1.05f).toInt().coerceAtMost(bitmap.height)
                Rect(left, top, right, bottom)
            }
            GarmentCategory.LOWER -> {
                val left = (min(leftHip.x(), rightHip.x()) * w * 0.9f).toInt()
                    .coerceAtLeast(0)
                val top = (((leftHip.y() + rightHip.y()) / 2f) * h * 0.95f).toInt()
                    .coerceAtLeast(0)
                val right = (max(leftHip.x(), rightHip.x()) * w * 1.1f).toInt()
                    .coerceAtMost(bitmap.width)
                val bottom = (h * 0.95f).toInt().coerceAtMost(bitmap.height)
                Rect(left, top, right, bottom)
            }
            GarmentCategory.DRESS -> {
                val left = (min(leftShoulder.x(), rightShoulder.x()) * w * 0.85f).toInt()
                    .coerceAtLeast(0)
                val top = (min(leftShoulder.y(), rightShoulder.y()) * h * 0.85f).toInt()
                    .coerceAtLeast(0)
                val right = (max(leftShoulder.x(), rightShoulder.x()) * w * 1.15f).toInt()
                    .coerceAtMost(bitmap.width)
                val bottom = (h * 0.95f).toInt().coerceAtMost(bitmap.height)
                Rect(left, top, right, bottom)
            }
            else -> detectBodyRegionHeuristic(bitmap, category)
        }
    }

    /**
     * Heuristic body region detection when pose landmarks are unavailable.
     */
    private fun detectBodyRegionHeuristic(bitmap: Bitmap, category: GarmentCategory): Rect {
        val w = bitmap.width
        val h = bitmap.height
        return when (category) {
            GarmentCategory.UPPER, GarmentCategory.OUTERWEAR -> Rect(
                (w * 0.15).toInt(), (h * 0.15).toInt(),
                (w * 0.85).toInt(), (h * 0.55).toInt()
            )
            GarmentCategory.LINGERIE -> Rect(
                (w * 0.2).toInt(), (h * 0.28).toInt(),
                (w * 0.8).toInt(), (h * 0.62).toInt()
            )
            GarmentCategory.SWIMWEAR -> Rect(
                (w * 0.15).toInt(), (h * 0.18).toInt(),
                (w * 0.85).toInt(), (h * 0.76).toInt()
            )
            GarmentCategory.LOWER -> Rect(
                (w * 0.2).toInt(), (h * 0.45).toInt(),
                (w * 0.8).toInt(), (h * 0.9).toInt()
            )
            GarmentCategory.DRESS -> Rect(
                (w * 0.34).toInt(), (h * 0.37).toInt(),
                (w * 0.66).toInt(), (h * 0.84).toInt()
            )
            else -> Rect(
                (w * 0.15).toInt(), (h * 0.15).toInt(),
                (w * 0.85).toInt(), (h * 0.7).toInt()
            )
        }
    }

    // ---------------------------------------------------------------- segmentation helpers

    private fun getSegmentationMask(bitmap: Bitmap): ByteArray? {
        if (imageSegmenter == null) return null
        var inputImage: com.google.mediapipe.framework.image.MPImage? = null
        var categoryMask: com.google.mediapipe.framework.image.MPImage? = null
        return try {
            inputImage = BitmapImageBuilder(bitmap).build()
            categoryMask = imageSegmenter
                ?.segment(inputImage)
                ?.categoryMask()
                ?.orElse(null)
                ?: return null
            val buffer = ByteBufferExtractor.extract(categoryMask).apply { rewind() }
            val sourceBytes = ByteArray(buffer.remaining()).also(buffer::get)
            resizeCategoryMaskNearestNeighbor(
                source = sourceBytes,
                sourceWidth = categoryMask.width,
                sourceHeight = categoryMask.height,
                targetWidth = bitmap.width,
                targetHeight = bitmap.height
            )
        } catch (e: LinkageError) {
            Log.w(TAG, "Segmentation unavailable on this ABI: ${e.message}")
            null
        } catch (e: Exception) {
            Log.w(TAG, "Segmentation failed: ${e.message}")
            null
        } finally {
            categoryMask?.close()
            inputImage?.close()
        }
    }

    /**
     * Creates a mask where ONLY the clothes region (category 4 from SelfieMulticlass)
     * is opaque (255). All other categories (background, hair, skin, face, accessories)
     * are transparent (0).
     *
     * SelfieMulticlass categories:
     *   0 = background
     *   1 = hair
     *   2 = body-skin
     *   3 = face-skin
     *   4 = clothes        <-- we target this
     *   5 = others (accessories)
     */
    private fun createClothesMaskBitmap(maskBytes: ByteArray, width: Int, height: Int): Bitmap {
        val pixelCount = width * height
        require(maskBytes.size == pixelCount) {
            "Clothes mask dimensions do not match the person image"
        }
        val maskBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8)
        val pixels = IntArray(pixelCount)
        for (i in pixels.indices) {
            val category = maskBytes[i].toInt() and 0xFF
            pixels[i] = clothesMaskAlphaPixel(category)
        }
        maskBitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        return maskBitmap
    }

    // ---------------------------------------------------------------- blending

    /**
     * Blends the new garment into the person image using the clothes mask.
     * Only pixels where the mask is opaque (clothes region) get replaced.
     * Skin, hair, face, and background remain untouched.
     */
    private fun blendWithClothesMask(
        original: Bitmap,
        garment: Bitmap,
        clothesMask: Bitmap,
        position: Rect
    ): Bitmap {
        val result = original.copy(Bitmap.Config.ARGB_8888, true)!!
        val canvas = Canvas(result)

        // Create a full-size garment layer positioned at the body rect
        val garmentLayer = Bitmap.createBitmap(original.width, original.height, Bitmap.Config.ARGB_8888)
        val garmentCanvas = Canvas(garmentLayer)
        garmentCanvas.drawBitmap(garment, position.left.toFloat(), position.top.toFloat(), null)

        // Apply the clothes mask to the garment layer using DST_IN
        // This makes only the clothes-region pixels visible
        val maskPaint = Paint().apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        garmentCanvas.drawBitmap(clothesMask, 0f, 0f, maskPaint)

        // Blend the masked garment onto the original with slight transparency
        val blendPaint = Paint().apply {
            alpha = 240
            isFilterBitmap = true
            isDither = true
        }
        canvas.drawBitmap(garmentLayer, 0f, 0f, blendPaint)
        garmentLayer.recycle()

        return result
    }

    // ---------------------------------------------------------------- persistence

    private fun saveBitmapToHistory(bitmap: Bitmap): String {
        val file = historyImageStore.createResultFile()
        FileOutputStream(file).use { out ->
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)) {
                file.delete()
                throw IllegalStateException("Could not encode try-on result")
            }
        }
        return file.toURI().toString()
    }

    fun getGpuManager(): UnifiedGpuManager = unifiedGpuManager

    fun clearRemoteCredentials() {
        freeCloudClient.clearAllCredentials()
    }

    fun cleanup() {
        poseLandmarker?.close()
        imageSegmenter?.close()
        poseLandmarker = null
        imageSegmenter = null
    }
}




/** ARGB pixel encoding consumed by Bitmap.setPixels for an ALPHA_8 mask. */
internal fun clothesMaskAlphaPixel(category: Int): Int =
    if (category == 4) 0xFF000000.toInt() else 0x00000000
