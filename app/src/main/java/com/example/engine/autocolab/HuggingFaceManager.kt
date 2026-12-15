package com.example.engine.autocolab

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit

/** Public Gradio Space URL used by both discovery and try-on inference. */
internal const val HUGGINGFACE_SPACE_URL = "https://sm4ll-vton-sm4ll-vton-demo.hf.space"
internal const val HUGGINGFACE_SPACE_DETAIL = "No setup; public Space, queue times vary"
internal const val HUGGINGFACE_SPACE_USAGE = "Public Space limits apply; queue times vary"

/** Contract shared by the live health check and its regression tests. */
internal object HuggingFaceSpaceContract {
    private val requiredParameters = setOf("base_img", "garment_img", "workflow_choice")
    private val supportedWorkflows = setOf("dress", "top")

    fun supportsGeneration(
        endpointNames: Set<String>,
        parameterNames: Set<String>,
        workflowChoices: Set<String>
    ): Boolean = "/generate" in endpointNames &&
        parameterNames.containsAll(requiredParameters) &&
        workflowChoices.containsAll(supportedWorkflows)

    /** Gradio's generated-file route must stay on the known public Space host. */
    fun isTrustedResultUrl(value: String): Boolean = runCatching {
        val uri = URI(value)
        uri.scheme.equals("https", ignoreCase = true) &&
            uri.host.equals(HUGGINGFACE_SPACE_HOST, ignoreCase = true) &&
            uri.userInfo == null && uri.port in listOf(-1, 443)
    }.getOrDefault(false)
}

private const val HUGGINGFACE_SPACE_HOST = "sm4ll-vton-sm4ll-vton-demo.hf.space"

private class GradioGenerationException(
    message: String,
    val retryable: Boolean
) : IOException(message)

/**
 * Optional hosted virtual try-on backend using the public SM4LL-VTON Gradio Space.
 * Input photos are uploaded to Hugging Face for inference.
 */
class HuggingFaceManager(private val context: Context) {
    companion object {
        private const val TAG = "HuggingFaceManager"
        private const val MAX_IMAGE_SIDE = 1024
        private const val MAX_GENERATION_ATTEMPTS = 2
        private const val RETRY_DELAY_MS = 1500L
    }

    data class ModelConfig(val modelId: String, val category: String, val description: String)

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.MINUTES)
        .writeTimeout(60, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.MINUTES)
        .build()

    suspend fun testConnection(): Boolean = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url("$HUGGINGFACE_SPACE_URL/gradio_api/info").get().build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext false
                val info = JSONObject(response.body?.string().orEmpty())
                val namedEndpoints = info.optJSONObject("named_endpoints") ?: return@withContext false
                val generate = namedEndpoints.optJSONObject("/generate") ?: return@withContext false
                val parameters = generate.optJSONArray("parameters") ?: return@withContext false
                val parameterNames = buildSet {
                    for (index in 0 until parameters.length()) {
                        parameters.optJSONObject(index)?.optString("parameter_name")
                            ?.takeIf { it.isNotBlank() }?.let(::add)
                    }
                }
                val workflowParameter = (0 until parameters.length())
                    .mapNotNull { parameters.optJSONObject(it) }
                    .firstOrNull { it.optString("parameter_name") == "workflow_choice" }
                val workflowChoices = workflowParameter
                    ?.optJSONObject("type")?.optJSONArray("enum")?.let { values ->
                        buildSet {
                            for (index in 0 until values.length()) {
                                val value = values.optString(index)
                                if (value.isNotBlank()) add(value)
                            }
                        }
                    }.orEmpty()
                HuggingFaceSpaceContract.supportsGeneration(
                    setOf("/generate"), parameterNames, workflowChoices
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "VTON Space health check failed: ${e.message}")
            false
        }
    }

    suspend fun generateTryOn(
        personImage: Bitmap,
        garmentImage: Bitmap,
        category: String = "upper_body",
        apiToken: String? = null
    ): Bitmap = withContext(Dispatchers.IO) {
        // Resolve support before uploading either image. In particular, never
        // route lower-body garments through the unrelated full-body dress model.
        val appCategory = when (category.lowercase()) {
            "dresses", "dress" -> com.example.data.GarmentCategory.DRESS
            "upper_body", "top", "outerwear", "lingerie", "swimwear" ->
                when (category.lowercase()) {
                    "outerwear" -> com.example.data.GarmentCategory.OUTERWEAR
                    "lingerie" -> com.example.data.GarmentCategory.LINGERIE
                    "swimwear" -> com.example.data.GarmentCategory.SWIMWEAR
                    else -> com.example.data.GarmentCategory.UPPER
                }
            "lower_body", "bottom", "bottoms" -> com.example.data.GarmentCategory.LOWER
            else -> com.example.data.GarmentCategory.UNDEFINED
        }
        val workflow = HuggingFaceWorkflowMapper.toWorkflow(appCategory)
        val personPath = uploadImage(personImage, "person.jpg", apiToken)
        val garmentPath = uploadImage(garmentImage, "garment.jpg", apiToken)

        val input = JSONArray().apply {
            put(fileData(personPath))
            put(fileData(garmentPath))
            put(workflow)
            put(JSONObject.NULL)
        }
        var imageUrl: String? = null
        var lastFailure: Exception? = null
        repeat(MAX_GENERATION_ATTEMPTS) { attempt ->
            if (imageUrl != null) return@repeat
            try {
                val callRequest = Request.Builder()
                    .url("$HUGGINGFACE_SPACE_URL/gradio_api/call/generate")
                    .post(JSONObject().put("data", input).toString()
                        .toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                val eventId = okHttpClient.newCall(callRequest).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw GradioGenerationException(
                            "VTON request failed (HTTP ${response.code}): ${body.take(500)}",
                            retryable = response.code == 408 || response.code in 500..599
                        )
                    }
                    JSONObject(body).optString("event_id").takeIf { it.isNotBlank() }
                        ?: throw IllegalStateException("VTON Space did not return a generation id")
                }

                val eventsRequest = Request.Builder()
                    .url("$HUGGINGFACE_SPACE_URL/gradio_api/call/generate/$eventId")
                    .get()
                    .build()
                imageUrl = okHttpClient.newCall(eventsRequest).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw GradioGenerationException(
                            "VTON generation failed (HTTP ${response.code}): ${body.take(500)}",
                            retryable = response.code == 408 || response.code in 500..599
                        )
                    }
                    GradioEventParser.resultUrlFromSse(body) ?: run {
                        val providerError = GradioEventParser.errorMessageFromSse(body)
                        if (providerError != null) {
                            // A null Gradio error payload is commonly emitted when a shared
                            // Space worker is restarting or loses a queued job. Retry once.
                            throw GradioGenerationException(
                                "VTON Space reported a generation error: $providerError",
                                retryable = providerError.contains("no error details", ignoreCase = true)
                            )
                        }
                        throw IllegalStateException(
                            "VTON generation ended without an image. Check the provider status and retry."
                        )
                    }
                }
            } catch (e: Exception) {
                lastFailure = e
                val retryable = when (e) {
                    is GradioGenerationException -> e.retryable
                    is IOException -> true
                    else -> false
                }
                if (retryable && attempt + 1 < MAX_GENERATION_ATTEMPTS) {
                    Log.w(TAG, "Hosted generation attempt ${attempt + 1} failed transiently; retrying once", e)
                    delay(RETRY_DELAY_MS)
                } else {
                    return@withContext throw (e)
                }
            }
        }
        val resultUrl = imageUrl ?: throw (lastFailure
            ?: IllegalStateException("VTON did not produce an image after retries"))
        if (!HuggingFaceSpaceContract.isTrustedResultUrl(resultUrl)) {
            throw IllegalStateException("VTON Space returned an untrusted result URL")
        }

        val resultRequest = Request.Builder().url(resultUrl).get().build()
        okHttpClient.newCall(resultRequest).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("Could not download VTON result (HTTP ${response.code})")
            val bytes = response.body?.bytes() ?: throw IllegalStateException("VTON returned an empty image")
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: throw IllegalStateException("VTON returned an unsupported image")
        }
    }

    fun getRecommendedModels(): List<ModelConfig> = listOf(
        ModelConfig("sm4ll-VTON/sm4ll-VTON-Demo", "Virtual try-on", "Hosted photo try-on (internet required)")
    )

    private fun fileData(path: String) = JSONObject()
        .put("path", path)
        .put("meta", JSONObject().put("_type", "gradio.FileData"))

    private fun uploadImage(bitmap: Bitmap, filename: String, apiToken: String?): String {
        val scaled = scaledForUpload(bitmap)
        val bytes = ByteArrayOutputStream().use { output ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 90, output)
            output.toByteArray()
        }
        if (scaled !== bitmap) scaled.recycle()

        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("files", filename,
                bytes.toRequestBody("image/jpeg".toMediaType()))
            .build()
        val requestBuilder = Request.Builder().url("$HUGGINGFACE_SPACE_URL/gradio_api/upload").post(body)
        apiToken?.takeIf { it.isNotBlank() }?.let { requestBuilder.header("Authorization", "Bearer $it") }
        return okHttpClient.newCall(requestBuilder.build()).execute().use { response ->
            val content = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IllegalStateException("Photo upload failed (HTTP ${response.code}): ${content.take(300)}")
            val result = JSONArray(content)
            result.optString(0).takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("VTON Space did not accept the uploaded photo")
        }
    }

    private fun scaledForUpload(bitmap: Bitmap): Bitmap {
        val maxSide = maxOf(bitmap.width, bitmap.height)
        if (maxSide <= MAX_IMAGE_SIDE) return bitmap
        val scale = MAX_IMAGE_SIDE.toFloat() / maxSide
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1),
            true
        )
    }
}
