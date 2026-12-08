ponse.body?.string() ?: return@repeat
            val json = JSONObject(responseText)

            when (json.optString("status")) {
                "completed", "succeeded" -> {
                    val imageUrl = json.getString("output_url")
                    return downloadBitmap(imageUrl)
                }
                "failed" -> throw IllegalStateException(
                    json.optString("error", "Self-hosted generation failed")
                )
            }
        }
        throw IllegalStateException("Self-hosted generation timed out")
    }

    // ---------------------------------------------------------------- BACKEND 2: Hugging Face Inference API (FREE)

    /**
     * Uses Hugging Face's FREE Inference API.
     *
     * NO API KEY NEEDED for public models!
     * You get 1,000 requests/month on the free tier.
     *
     * RECOMMENDED FREE MODELS:
     * - yisol/IDM-VTON       (best overall)
     * - levihsu/OOTDiffusion (most realistic)
     * - zhengchong/CatVTON   (fastest)
     *
     * To get MORE requests (optional):
     * 1. Create a free Hugging Face account
     * 2. Get a token from https://huggingface.co/settings/tokens
     * 3. Paste it in app Settings > Hugging Face Token
     *
     * NO CENSORSHIP on most community models!
     * These are research models, not commercial APIs with content filters.
     */
    suspend fun generateWithHuggingFace(
        personImage: Bitmap,
        garmentImage: Bitmap,
        category: String = "upper_body",
        numSamples: Int = 1
    ): Bitmap = withContext(Dispatchers.IO) {
        val personBase64 = bitmapToBase64(personImage)
        val garmentBase64 = bitmapToBase64(garmentImage)

        // Try multiple models in order of preference
        val models = listOf(
            "yisol/IDM-VTON",
            "levihsu/OOTDiffusion",
            "zhengchong/CatVTON"
        )

        val errors = mutableListOf<String>()

        for (modelId in models) {
            try {
                val requestBody = JSONObject().apply {
                    put("inputs", JSONObject().apply {
                        put("human_img", "data:image/jpeg;base64,$personBase64")
                        put("garment_img", "data:image/jpeg;base64,$garmentBase64")
                        put("category", category)
                        put("num_samples", numSamples)
                    })
                }.toString()

                val requestBuilder = Request.Builder()
                    .url("https://api-inference.huggingface.co/models/$modelId")
                    .post(requestBody.toRequestBody("application/json".toMediaType()))

                // Add token if available (increases rate limits)
                huggingFaceToken?.let { token ->
                    requestBuilder.addHeader("Authorization", "Bearer $token")
                }

                val response = okHttpClient.newCall(requestBuilder.build()).execute()

                if (response.code == 503) {
                    // Model is loading, wait and retry
                    delay(10000)
                    val retryResponse = okHttpClient.newCall(requestBuilder.build()).execute()
                    if (retryResponse.isSuccessful) {
                        return@withContext handleHFResponse(retryResponse)
                    }
                    errors.add("$modelId: Model loading timeout")
                    continue
                }

                if (response.isSuccessful) {
                    return@withContext handleHFResponse(response)
                } else {
                    val errorBody = response.body?.string() ?: "Unknown error"
                    errors.add("$modelId: HTTP ${response.code} - $errorBody")
                }
            } catch (e: Exception) {
                errors.add("$modelId: ${e.message}")
            }
        }

        throw IllegalStateException("All HF models failed: ${errors.joinToString("; ")}")
    }

    private fun handleHFResponse(response: okhttp3.Response): Bitmap {
        val bytes = response.body?.bytes()
            ?: throw IllegalStateException("Empty HF response")

        // HF returns the image directly as bytes
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: throw IllegalStateException("Failed to decode HF response image")
    }

    // ---------------------------------------------------------------- BACKEND 3: Google Colab (Free GPU)

    /**
     * Uses a Google Colab notebook running a diffusion model,
     * exposed via ngrok or localtunnel.
     *
     * SETUP:
     * 1. Open a new Colab notebook
     * 2. Set runtime to GPU (Runtime > Change runtime type > GPU)
     * 3. Install and run a try-on model with Gradio
     * 4. Expose with: !pip install pyngrok && ngrok authtoken YOUR_TOKEN
     * 5. Copy the ngrok URL to app Settings > Colab Endpoint
     *
     * LIMITS:
     * - Free tier: ~12 hours/day of GPU time
     * - Session may disconnect after idle time
     * - Good backup when ngrok PC is not running
     */
    suspend fun generateWithColab(
        personImage: Bitmap,
        garmentImage: Bitmap,
        category: String = "upper_body",
        numSamples: Int = 1
    ): Bitmap = withContext(Dispatchers.IO) {
        val endpoint = colabEndpoint
            ?: throw IllegalStateException("Colab endpoint not configured")
        val accessToken = colabAccessToken
            ?: throw IllegalStateException("Colab pairing token unavailable; reconnect the notebook")

        val personBase64 = bitmapToBase64(personImage)
        val garmentBase64 = bitmapToBase64(garmentImage)

        val requestBody = JSONObject().apply {
            put("human_img", "data:image/jpeg;base64,$personBase64")
            put("garment_img", "data:image/jpeg;base64,$garmentBase64")
            put("category", category)
            put("num_samples", numSamples)
        }.toString()

        val request = Request.Builder()
            .url("$endpoint/tryon")
            .header("Authorization", "Bearer $accessToken")
            .post(requestBody.toRequestBody("application/json".toMediaType()))
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            val responseText = response.body?.string()
                ?: throw IllegalStateException("Empty response from Colab")
            if (!response.isSuccessful) {
                val detail = runCatching { JSONObject(responseText).optString("error") }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: responseText.take(300)
                throw IllegalStateException("Colab request failed (${response.code}): $detail")
            }

            val json = JSONObject(responseText)
            val imageData = json.optString("image")
            if (imageData.startsWith("data:image/")) {
                val encoded = imageData.substringAfter(',', "")
                val imageBytes = android.util.Base64.decode(encoded, android.util.Base64.DEFAULT)
                return@withContext BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                    ?: throw IllegalStateException("Colab returned an invalid image")
            }

            // Compatibility with older notebook versions: accept only a URL on
            // the already-paired tunnel host, never an arbitrary download URL.
            val imageUrl = json.optString("output_url")
            val parsedImageUrl = imageUrl.toHttpUrlOrNull()
            val parsedEndpoint = endpoint.toHttpUrlOrNull()
            if (parsedImageUrl == null || parsedEndpoint == null ||
                parsedImageUrl.scheme != "https" || parsedImageUrl.host != parsedEndpoint.host
            ) {
                throw IllegalStateException("Colab returned an unsupported image response")
            }
            downloadBitmap(imageUrl)
        }
    }

    // ---------------------------------------------------------------- BACKEND 4: Kaggle (Free GPU)

    /**
     * Uses Kaggle notebooks with free P100 GPU.
     * Similar setup to Colab but more reliable.
     *
     * LIMITS:
     * - 30 hours/week of GPU time
     * - P100 is faster than Colab's T4
     */
    suspend fun generateWithKaggle(
        personImage: Bitmap,
        garmentImage: Bitmap,
        category: String = "upper_body",
        numSamples: Int = 1
    ): Bitmap = withContext(Dispatchers.IO) {
        val endpoint = kaggleEndpoint
            ?: throw IllegalStateException("Kaggle endpoint not configured")
        val accessToken = kaggleAccessToken
            ?: throw IllegalStateException("Kaggle pairing token unavailable; reconnect the notebook")

        val personBase64 = bitmapToBase64(personImage)
        val garmentBase64 = bitmapToBase64(garmentImage)

        val requestBody = JSONObject().apply {
            put("human_img", "data:image/jpeg;base64,$personBase64")
            put("garment_img", "data:image/jpeg;base64,$garmentBase64")
            put("category", category)
            put("num_samples", numSamples)
        }.toString()

        val request = Request.Builder()
            .url("$endpoint/tryon")
            .header("Authorization", "Bearer $accessToken")
            .post(requestBody.toRequestBody("application/json".toMediaType()))
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            val responseText = response.body?.string()
                ?: throw IllegalStateException("Empty response from Kaggle")
            if (!response.isSuccessful) {
                throw IllegalStateException("Kaggle request failed (${response.code})")
            }

            val json = JSONObject(responseText)
            val imageData = json.optString("image")
            if (imageData.startsWith("data:image/")) {
                val encoded = imageData.substringAfter(',', "")
                val imageBytes = android.util.Base64.decode(encoded, android.util.Base64.DEFAULT)
                return@withContext BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                    ?: throw IllegalStateException("Kaggle returned an invalid image")
            }

            val imageUrl = json.optString("output_url")
            val parsedImageUrl = imageUrl.toHttpUrlOrNull()
            val parsedEndpoint = endpoint.toHttpUrlOrNull()
            if (parsedImageUrl == null || parsedEndpoint == null ||
                parsedImageUrl.scheme != "https" || parsedImageUrl.host != parsedEndpoint.host
            ) {
                throw IllegalStateException("Kaggle returned an unsupported image response")
            }
            downloadBitmap(imageUrl)
        }
    }

    // ---------------------------------------------------------------- utilities

    private fun bitmapToBase64(bitmap: Bitmap): String {
        val (targetWidth, targetHeight) = TryOnImageUploadPolicy.targetSize(bitmap.width, bitmap.height)
        val uploadBitmap = if (targetWidth == bitmap.width && targetHeight == bitmap.height) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true)
        }
        try {
            val output = ByteArrayOutputStream()
            if (!uploadBitmap.compress(Bitmap.CompressFormat.JPEG, 88, output)) {
                throw IllegalStateException("Could not encode image for hosted try-on")
            }
            return if (android.os.Build.VERSION.SDK_INT >= 26) {
                java.util.Base64.getEncoder().encodeToString(output.toByteArray())
            } else {
                android.util.Base64.encodeToString(output.toByteArray(), android.util.Base64.NO_WRAP)
            }
        } finally {
            if (uploadBitmap !== bitmap) uploadBitmap.recycle()
        }
    }

    private fun downloadBitmap(url: String): Bitmap {
        val request = Request.Builder().url(url).build()
        return okHttpClient.newCall(request).execute().use { response ->
            val bytes = response.body?.bytes()
                ?: throw IllegalStateException("Empty image download")
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: throw IllegalStateException("Failed to decode downloaded image")
        }
    }
}
