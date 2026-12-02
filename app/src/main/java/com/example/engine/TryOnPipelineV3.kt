 Bitmap.createBitmap(isolated, left, top, right - left + 1, bottom - top + 1)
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
    ): Bitmap? {
        val connected = unifiedGpuManager.state.value as? UnifiedGpuManager.UnifiedState.Connected
        val backendName = connected?.backend?.id ?: "huggingface"
        emit(TryOnState.CloudGenerating("Connecting to free AI backend", 0.3f, backendName))

        val categoryStr = when (category) {
            GarmentCategory.DRESS -> "dresses"
            GarmentCategory.LOWER -> "lower_body"
            else -> "upper_body"
        }

        return try {
            emit(TryOnState.CloudGenerating("Generating photorealistic try-on", 0.5f, backendName))
            val generated = when (backendName) {
                "colab" -> freeCloudClient.generateWithColab(personImage, garmentImage, categoryStr)
                "kaggle" -> freeCloudClient.generateWithKaggle(personImage, garmentImage, categoryStr)
                else -> hfManager.generateTryOn(personImage, garmentImage, categoryStr)
            }

            emit(TryOnState.EnhancingImage("Post-processing result", 0.85f))
            imageEnhancer.enhanceTryOnResult(generated, personImage)
        } catch (e: Exception) {
            Log.e(TAG, "Hosted try-on failed", e)
            throw IllegalStateException(
                "Cloud try-on failed: ${e.message ?: "the provider returned no result"}. Retry or choose on-device mode.",
                e
            )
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
            GarmentCategory.UPPER -> {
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
            GarmentCategory.UPPER -> Rect(
                (w * 0.15).toInt(), (h * 0.15).toInt(),
                (w * 0.85).toInt(), (h * 0.55).toInt()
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
            ByteArray(buffer.remaining()).also(buffer::get)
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
        val maskBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8)
        val pixels = IntArray(width * height)
        for (i in maskBytes.indices) {
            val category = maskBytes[i].toInt()
            val value = if (category == CATEGORY_CLOTHES) 255 else 0
            pixels[i] = value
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

    private fun saveBitmapToCache(bitmap: Bitmap): String {
        val file = File(context.cacheDir, "tryon_${System.currentTimeMillis()}.jpg")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        return file.absolutePath
    }

    fun getGpuManager(): UnifiedGpuManager = unifiedGpuManager

    fun cleanup() {
        poseLandmarker?.close()
        imageSegmenter?.close()
    }
}

