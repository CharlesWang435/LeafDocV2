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
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * OpenAI, called through the Chat Completions REST API over OkHttp.
 *
 * Only the image and the prompt text are sent. No location, operator/source IDs, group or other
 * session metadata leave the device. The model is a reasoning model: no temperature is sent, and
 * the reasoning effort is fixed so every run uses the same setting.
 */
class OpenAiProvider(
    private val gson: Gson,
    private val okHttpClient: OkHttpClient,
    private val apiKey: String
) : AiProvider {

    companion object {
        /** The one model used for every evaluation run. Change it here only. */
        // Since 2026-12-03 (was gemini-3.5-flash): the Gemini free tier was overloaded (503) and
        // capped at 20 requests per model per day, too few for the capture-day runs.
        // gpt-6.1-terra: the model OpenAI's model-selection guide recommends for interpreting
        // visual information, at half the price of gpt-6.2-sol (the flagship gpt-6.2-astra costs 8x).
        const val MODEL_ID = "gpt-6.1-terra"
        const val REASONING_EFFORT = "medium"
        private const val API_URL = "https://api.openai.com/v1/chat/completions"
        // Room for the JSON answer plus the reasoning tokens the model spends first.
        private const val MAX_COMPLETION_TOKENS = 32000
        // "high" detail works on an image scaled to fit 2048 px, so larger uploads only cost time.
        private const val MAX_SIDE_PX = 2048
    }

    override val providerName: String = "OpenAI API"
    override val modelId: String = MODEL_ID

    override fun isConfigured(): Boolean = apiKey.isNotBlank()

    override suspend fun generate(bitmap: Bitmap, promptText: String): Result<ModelReply> =
        withContext(Dispatchers.IO) {
            try {
                if (!isConfigured()) {
                    throw IllegalStateException("No OpenAI API key. Add CHATGPT_API_KEY to local.properties and rebuild.")
                }

                val body = mapOf(
                    "model" to MODEL_ID,
                    "messages" to listOf(
                        mapOf(
                            "role" to "user",
                            "content" to listOf(
                                mapOf(
                                    "type" to "image_url",
                                    "image_url" to mapOf(
                                        "url" to "data:image/jpeg;base64," + toBase64Jpeg(bitmap),
                                        "detail" to "high"
                                    )
                                ),
                                mapOf("type" to "text", "text" to promptText)
                            )
                        )
                    ),
                    "response_format" to mapOf("type" to "json_object"),
                    "reasoning_effort" to REASONING_EFFORT,
                    "max_completion_tokens" to MAX_COMPLETION_TOKENS
                )

                val request = Request.Builder()
                    .url(API_URL)
                    .addHeader("Authorization", "Bearer $apiKey")
                    .post(gson.toJson(body).toRequestBody("application/json".toMediaType()))
                    .build()

                val responseBody = retryWithBackoff {
                    okHttpClient.newCall(request).await().use { response ->
                        val text = response.body?.string() ?: throw Exception("Empty response from OpenAI")
                        // No credit left won't clear by retrying: fail at once and say so.
                        if (response.code == 429 && text.contains("insufficient_quota")) {
                            throw Exception("OpenAI account has no credit left (insufficient_quota). Add credit in the OpenAI dashboard.")
                        }
                        if (isRetryableStatus(response.code)) {
                            throw RetryableHttpException(response.code, "OpenAI API busy (${response.code})")
                        }
                        if (!response.isSuccessful) {
                            Timber.e("OpenAI API error %d: %s", response.code, text.take(500))
                            throw Exception("OpenAI API error ${response.code}: ${errorMessage(text) ?: response.message}")
                        }
                        text
                    }
                }

                val parsed = gson.fromJson(responseBody, ChatResponse::class.java)
                val choice = parsed.choices?.firstOrNull() ?: throw Exception("No answer in OpenAI response")
                choice.message?.refusal?.takeIf { it.isNotBlank() }?.let { throw Exception("OpenAI refused: $it") }
                val answer = choice.message?.content?.takeIf { it.isNotBlank() }
                    ?: throw Exception("Empty answer from OpenAI (finish reason: ${choice.finishReason})")

                Result.success(ModelReply(text = answer, finishReason = choice.finishReason))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "OpenAI request failed")
                Result.failure(e)
            }
        }

    private fun toBase64Jpeg(bitmap: Bitmap): String {
        val longSide = max(bitmap.width, bitmap.height)
        val scaled = if (longSide > MAX_SIDE_PX) {
            val f = MAX_SIDE_PX.toFloat() / longSide
            Bitmap.createScaledBitmap(bitmap, (bitmap.width * f).roundToInt(), (bitmap.height * f).roundToInt(), true)
        } else bitmap
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 92, out)
        if (scaled !== bitmap) scaled.recycle()
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    private fun errorMessage(body: String): String? = try {
        gson.fromJson(body, OpenAiErrorEnvelope::class.java)?.error?.message
    } catch (_: Exception) {
        null
    }
}

private data class ChatResponse(val choices: List<ChatChoice>?)

private data class ChatChoice(
    val message: ChatMessage?,
    @com.google.gson.annotations.SerializedName("finish_reason") val finishReason: String?
)

private data class ChatMessage(val content: String?, val refusal: String?)

private data class OpenAiErrorEnvelope(val error: OpenAiError?)
private data class OpenAiError(val message: String?)
