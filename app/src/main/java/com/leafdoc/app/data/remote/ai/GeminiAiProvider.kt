package com.leafdoc.app.data.remote.ai

import android.graphics.Bitmap
import android.util.Base64
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import timber.log.Timber
import java.io.ByteArrayOutputStream

/**
 * Google Gemini, called through its REST API (generateContent) over OkHttp.
 *
 * Only the image and the prompt text are sent. No location, farmer/field IDs, treatment or
 * other session metadata leave the device. Sampling settings are left at the model's defaults
 * and recorded as such in the README; the repeatability test measures that default behavior.
 */
class GeminiAiProvider(
    private val gson: Gson,
    private val okHttpClient: OkHttpClient,
    private val apiKey: String
) : AiProvider {

    companion object {
        /** The one model used for every evaluation run. Change it here only. */
        // Was gemini-4-hydrogen until 2026-12-03: on the free tier it was overloaded (503) and
        // capped at 20 requests a day, too few for the capture-day test.
        const val MODEL_ID = "gemini-3.5-flash"
        private const val API_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/$MODEL_ID:generateContent"
        // Room for the JSON answer plus any reasoning tokens the model spends first.
        private const val MAX_OUTPUT_TOKENS = 16384
        // Inline image data must keep the whole request under 20 MB; stay well below that.
        private const val MAX_IMAGE_BYTES = 7_000_000
    }

    override val providerName: String = "Google Gemini API"
    override val modelId: String = MODEL_ID

    override fun isConfigured(): Boolean = apiKey.isNotBlank()

    override suspend fun generate(bitmap: Bitmap, promptText: String): Result<ModelReply> =
        withContext(Dispatchers.IO) {
            try {
                if (!isConfigured()) {
                    throw IllegalStateException("No Gemini API key. Add GEMINI_API_KEY to local.properties and rebuild.")
                }

                val body = mapOf(
                    "contents" to listOf(
                        mapOf(
                            "role" to "user",
                            "parts" to listOf(
                                mapOf("inlineData" to mapOf("mimeType" to "image/jpeg", "data" to toBase64Jpeg(bitmap))),
                                mapOf("text" to promptText)
                            )
                        )
                    ),
                    "generationConfig" to mapOf(
                        "maxOutputTokens" to MAX_OUTPUT_TOKENS,
                        "responseMimeType" to "application/json"
                    )
                )

                val request = Request.Builder()
                    .url(API_URL)
                    .addHeader("x-goog-api-key", apiKey)
                    .post(gson.toJson(body).toRequestBody("application/json".toMediaType()))
                    .build()

                val responseBody = retryWithBackoff {
                    okHttpClient.newCall(request).await().use { response ->
                        val text = response.body?.string() ?: throw Exception("Empty response from Gemini")
                        // A used-up daily quota won't clear by retrying: fail at once and say so.
                        if (response.code == 429 && text.contains("PerDay")) {
                            throw Exception(
                                "Gemini daily quota used up for $MODEL_ID (free tier). " +
                                    "It resets at midnight Pacific time, or enable billing for the API key."
                            )
                        }
                        if (isRetryableStatus(response.code)) {
                            throw RetryableHttpException(response.code, "Gemini API busy (${response.code})")
                        }
                        if (!response.isSuccessful) {
                            Timber.e("Gemini API error %d: %s", response.code, text.take(500))
                            throw Exception("Gemini API error ${response.code}: ${errorMessage(text) ?: response.message}")
                        }
                        text
                    }
                }

                val parsed = gson.fromJson(responseBody, GeminiResponse::class.java)
                parsed.promptFeedback?.blockReason?.let { throw Exception("Gemini blocked the request ($it)") }
                val candidate = parsed.candidates?.firstOrNull()
                    ?: throw Exception("No answer in Gemini response")

                // Thought-summary parts (thought = true) are skipped; only the answer text is kept.
                val answer = candidate.content?.parts
                    ?.filter { it.thought != true && !it.text.isNullOrEmpty() }
                    ?.joinToString("") { it.text.orEmpty() }
                    ?.takeIf { it.isNotBlank() }
                    ?: throw Exception("Empty answer from Gemini (finish reason: ${candidate.finishReason})")

                Result.success(ModelReply(text = answer, finishReason = candidate.finishReason))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Gemini request failed")
                Result.failure(e)
            }
        }

    private fun toBase64Jpeg(bitmap: Bitmap): String {
        val out = ByteArrayOutputStream()
        var quality = 95
        var bytes: ByteArray
        do {
            out.reset()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            bytes = out.toByteArray()
            quality -= 5
        } while (bytes.size > MAX_IMAGE_BYTES && quality > 10)
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun errorMessage(body: String): String? = try {
        gson.fromJson(body, GeminiErrorEnvelope::class.java)?.error?.message
    } catch (_: Exception) {
        null
    }
}

private data class GeminiResponse(
    val candidates: List<GeminiCandidate>?,
    val promptFeedback: GeminiPromptFeedback?
)

private data class GeminiCandidate(
    val content: GeminiContent?,
    val finishReason: String?
)

private data class GeminiContent(
    val parts: List<GeminiPart>?
)

private data class GeminiPart(
    val text: String?,
    val thought: Boolean?
)

private data class GeminiPromptFeedback(
    val blockReason: String?
)

private data class GeminiErrorEnvelope(val error: GeminiError?)
private data class GeminiError(val message: String?)
