package com.leafdoc.app.data.remote.ai

import android.graphics.Bitmap
import android.util.Base64
import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import com.google.gson.annotations.SerializedName
import com.leafdoc.app.data.model.DiseaseInfo
import com.leafdoc.app.data.model.DiseaseSeverity
import com.leafdoc.app.data.model.DiagnosisDisplay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import timber.log.Timber
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * OpenAI ChatGPT AI provider implementation.
 * Uses GPT-6.1 Terra for comprehensive corn leaf disease diagnosis.
 */
@Singleton
class ChatGptAiProvider @Inject constructor(
    private val gson: Gson,
    private val okHttpClient: OkHttpClient,
    private val apiKey: String
) : AiProvider {

    companion object {
        private const val OPENAI_API_URL = "https://api.openai.com/v1/chat/completions"
        // gpt-4o shuts down on 2027-01-14. gpt-6.1-terra is the mid-priced current model and
        // is supported on Chat Completions with image input.
        private const val GPT_MODEL = "gpt-6.1-terra"
        // Reasoning tokens count against max_completion_tokens, so leave room for them on top
        // of the template's answer budget.
        private const val MIN_COMPLETION_TOKENS = 16_000
        private const val MAX_IMAGE_SIZE_BYTES = 20_000_000 // 20MB limit for OpenAI
    }

    override suspend fun analyzeLeafImage(
        sessionId: String,
        bitmap: Bitmap,
        promptText: String,
        latitude: Double?,
        longitude: Double?,
        temperature: Float,
        maxTokens: Int
    ): Result<DiagnosisDisplay> = withContext(Dispatchers.IO) {
        return@withContext try {
            // Convert bitmap to base64
            val base64Image = bitmapToBase64(bitmap)

            // Build OpenAI API request
            val requestBody = OpenAiRequest(
                model = GPT_MODEL,
                messages = listOf(
                    OpenAiMessage(
                        role = "user",
                        content = listOf(
                            OpenAiContent.TextContent(
                                type = "text",
                                text = promptText
                            ),
                            OpenAiContent.ImageContent(
                                type = "image_url",
                                imageUrl = OpenAiImageUrl(
                                    url = "data:image/jpeg;base64,$base64Image"
                                )
                            )
                        )
                    )
                ),
                maxCompletionTokens = maxOf(maxTokens, MIN_COMPLETION_TOKENS),
                // Structured extraction, not a reasoning task: keep reasoning light.
                reasoningEffort = "low",
                responseFormat = OpenAiResponseFormat(type = "json_object")
            )

            val requestBodyJson = gson.toJson(requestBody)

            val request = Request.Builder()
                .url(OPENAI_API_URL)
                .addHeader("Authorization", "Bearer $apiKey")
                .addHeader("Content-Type", "application/json")
                .post(requestBodyJson.toRequestBody("application/json".toMediaType()))
                .build()

            val responseBody = retryWithBackoff {
                okHttpClient.newCall(request).await().use { response ->
                    val body = response.body?.string()
                        ?: throw Exception("Empty response from OpenAI")
                    if (isRetryableStatus(response.code)) {
                        throw RetryableHttpException(response.code, "OpenAI API busy (${response.code})")
                    }
                    if (!response.isSuccessful) {
                        Timber.e("OpenAI API error: ${response.code} ${response.message}")
                        throw Exception("OpenAI API error: ${response.code} - ${response.message}")
                    }
                    body
                }
            }

            Timber.d("OpenAI response received (%d chars)", responseBody.length)

            parseOpenAiResponse(sessionId, responseBody)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Failed to analyze leaf image with ChatGPT")
            Result.failure(e)
        }
    }

    override fun isConfigured(): Boolean {
        return apiKey.isNotBlank()
    }

    override fun getProviderType(): String = "ChatGPT"

    private fun bitmapToBase64(bitmap: Bitmap): String {
        val outputStream = ByteArrayOutputStream()
        var quality = 95
        var compressedBytes: ByteArray

        // Compress until under size limit
        do {
            outputStream.reset()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, outputStream)
            compressedBytes = outputStream.toByteArray()
            quality -= 5
        } while (compressedBytes.size > MAX_IMAGE_SIZE_BYTES && quality > 10)

        return Base64.encodeToString(compressedBytes, Base64.NO_WRAP)
    }

    private fun parseOpenAiResponse(sessionId: String, responseBody: String): Result<DiagnosisDisplay> {
        return try {
            val openAiResponse = gson.fromJson(responseBody, OpenAiResponse::class.java)

            // Extract message content
            val message = openAiResponse.choices.firstOrNull()?.message
            message?.refusal?.let { throw Exception("ChatGPT declined to analyze this image: $it") }
            val messageContent = message?.content?.takeIf { it.isNotBlank() }
                ?: throw Exception("No content in OpenAI response")

            // Extract JSON from response
            val jsonText = extractJsonFromResponse(messageContent)

            val diagnosisResult = gson.fromJson(jsonText, OpenAiDiagnosisResult::class.java)

            val diseases = diagnosisResult.diseases?.map { disease ->
                DiseaseInfo(
                    name = disease.name ?: "Unknown",
                    commonName = disease.common_name,
                    probability = disease.probability ?: 0,
                    description = disease.description,
                    treatments = disease.treatments ?: emptyList(),
                    severity = when (disease.severity?.uppercase()) {
                        "SEVERE" -> DiseaseSeverity.SEVERE
                        "HIGH" -> DiseaseSeverity.HIGH
                        "MODERATE" -> DiseaseSeverity.MODERATE
                        else -> DiseaseSeverity.LOW
                    }
                )
            } ?: emptyList()

            val diagnosis = DiagnosisDisplay(
                sessionId = sessionId,
                isHealthy = diagnosisResult.is_healthy ?: true,
                healthScore = diagnosisResult.health_score ?: 100,
                primaryDiagnosis = diagnosisResult.primary_diagnosis ?: "Healthy",
                confidence = diagnosisResult.confidence ?: 0,
                diseases = diseases.sortedByDescending { it.probability },
                suggestions = diagnosisResult.suggestions ?: listOf("Continue regular monitoring."),
                leafDescription = diagnosisResult.leaf_description,
                analyzedAt = System.currentTimeMillis()
            )

            Result.success(diagnosis)
        } catch (e: JsonSyntaxException) {
            Timber.e(e, "Failed to parse OpenAI JSON response")
            Result.failure(e)
        } catch (e: Exception) {
            Timber.e(e, "Error parsing OpenAI response")
            Result.failure(e)
        }
    }

    private fun extractJsonFromResponse(responseText: String): String {
        // Try to extract JSON from markdown code blocks if present
        val jsonBlockPattern = Regex("```(?:json)?\\s*([\\s\\S]*?)```")
        val match = jsonBlockPattern.find(responseText)
        if (match != null) {
            return match.groupValues[1].trim()
        }

        // Try to find JSON object directly
        val jsonObjectPattern = Regex("\\{[\\s\\S]*}")
        val objectMatch = jsonObjectPattern.find(responseText)
        if (objectMatch != null) {
            return objectMatch.value
        }

        return responseText.trim()
    }
}

// OpenAI API request models
private data class OpenAiRequest(
    val model: String,
    val messages: List<OpenAiMessage>,
    // max_tokens is deprecated in favor of max_completion_tokens, which includes reasoning tokens.
    @SerializedName("max_completion_tokens")
    val maxCompletionTokens: Int,
    // No `temperature` field: the docs don't confirm sampling support on the GPT-6 reasoning
    // models, so the template temperature is not forwarded to this provider.
    @SerializedName("reasoning_effort")
    val reasoningEffort: String,
    @SerializedName("response_format")
    val responseFormat: OpenAiResponseFormat
)

private data class OpenAiResponseFormat(
    val type: String
)

private data class OpenAiMessage(
    val role: String,
    val content: List<OpenAiContent>
)

private sealed class OpenAiContent {
    data class TextContent(
        val type: String,
        val text: String
    ) : OpenAiContent()

    data class ImageContent(
        val type: String,
        @SerializedName("image_url")
        val imageUrl: OpenAiImageUrl
    ) : OpenAiContent()
}

private data class OpenAiImageUrl(
    val url: String
)

// OpenAI API response models
private data class OpenAiResponse(
    val choices: List<OpenAiChoice>
)

private data class OpenAiChoice(
    val message: OpenAiResponseMessage
)

private data class OpenAiResponseMessage(
    // Null when reasoning used the whole token budget or the model refused.
    val content: String?,
    val refusal: String?
)

// Diagnosis result parsing models
private data class OpenAiDiagnosisResult(
    val is_healthy: Boolean?,
    val health_score: Int?,
    val primary_diagnosis: String?,
    val confidence: Int?,
    val leaf_description: String?,
    val diseases: List<OpenAiDisease>?,
    val suggestions: List<String>?
)

private data class OpenAiDisease(
    val name: String?,
    val common_name: String?,
    val probability: Int?,
    val severity: String?,
    val description: String?,
    val treatments: List<String>?
)
