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
 * Google Gemini AI provider, calling the Gemini REST API (generateContent) directly over OkHttp,
 * the same way the Claude and ChatGPT providers do. Timeouts come from the shared OkHttpClient
 * (callTimeout), and transient failures go through [retryWithBackoff].
 */
@Singleton
class GeminiAiProvider @Inject constructor(
    private val gson: Gson,
    private val okHttpClient: OkHttpClient,
    private val apiKey: String
) : AiProvider {

    companion object {
        // gemini-2.5-flash was shut down on 2026-12-01.
        private const val GEMINI_MODEL = "gemini-3.6-flash"
        // Gemini 3 models can't turn thinking fully off, and thinking tokens count against
        // maxOutputTokens, so reserve room for them on top of the template's answer budget.
        private const val THINKING_HEADROOM_TOKENS = 4096
        private const val GEMINI_API_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/$GEMINI_MODEL:generateContent"
        // Inline image data must keep the whole request under 20 MB; stay well below that.
        private const val MAX_IMAGE_SIZE_BYTES = 7_000_000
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
            if (!isConfigured()) throw IllegalStateException("Gemini API key not configured")

            val requestBody = GeminiRequest(
                contents = listOf(
                    GeminiContent(
                        role = "user",
                        parts = listOf(
                            GeminiPart(inlineData = GeminiInlineData("image/jpeg", bitmapToBase64(bitmap))),
                            GeminiPart(text = promptText)
                        )
                    )
                ),
                generationConfig = GeminiGenerationConfig(
                    temperature = temperature,
                    topK = 40,
                    topP = 0.95f,
                    maxOutputTokens = maxTokens + THINKING_HEADROOM_TOKENS,
                    responseMimeType = "application/json",
                    // This is a structured extraction rather than a reasoning task, so keep
                    // thinking at the lowest level the model accepts.
                    thinkingConfig = GeminiThinkingConfig(thinkingLevel = "LOW")
                )
            )

            val request = Request.Builder()
                .url(GEMINI_API_URL)
                .addHeader("x-goog-api-key", apiKey)
                .post(gson.toJson(requestBody).toRequestBody("application/json".toMediaType()))
                .build()

            val responseBody = retryWithBackoff {
                okHttpClient.newCall(request).await().use { response ->
                    val body = response.body?.string()
                        ?: throw Exception("Empty response from Gemini")
                    if (isRetryableStatus(response.code)) {
                        throw RetryableHttpException(response.code, "Gemini API busy (${response.code})")
                    }
                    if (!response.isSuccessful) {
                        Timber.e("Gemini API error: ${response.code} ${response.message}")
                        throw Exception("Gemini API error: ${response.code} - ${response.message}")
                    }
                    body
                }
            }

            Timber.d("Gemini response received (%d chars)", responseBody.length)

            parseGeminiResponse(sessionId, responseBody)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Failed to analyze leaf image with Gemini")
            Result.failure(e)
        }
    }

    override fun isConfigured(): Boolean {
        return apiKey.isNotBlank()
    }

    override fun getProviderType(): String = "Gemini"

    private fun bitmapToBase64(bitmap: Bitmap): String {
        val outputStream = ByteArrayOutputStream()
        var quality = 95
        var compressedBytes: ByteArray

        do {
            outputStream.reset()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, outputStream)
            compressedBytes = outputStream.toByteArray()
            quality -= 5
        } while (compressedBytes.size > MAX_IMAGE_SIZE_BYTES && quality > 10)

        return Base64.encodeToString(compressedBytes, Base64.NO_WRAP)
    }

    private fun parseGeminiResponse(sessionId: String, responseBody: String): Result<DiagnosisDisplay> {
        return try {
            val geminiResponse = gson.fromJson(responseBody, GeminiResponse::class.java)

            geminiResponse.promptFeedback?.blockReason?.let {
                throw Exception("Gemini blocked the request ($it)")
            }
            val candidate = geminiResponse.candidates?.firstOrNull()
                ?: throw Exception("No candidates in Gemini response")

            // Thought-summary parts (thought = true) are skipped; only the answer text is used.
            val responseText = candidate.content?.parts
                ?.filter { it.thought != true && !it.text.isNullOrBlank() }
                ?.joinToString("") { it.text.orEmpty() }
                ?.takeIf { it.isNotBlank() }
                ?: throw Exception("Empty response from Gemini (finish reason: ${candidate.finishReason})")

            val jsonText = extractJsonFromResponse(responseText)

            val geminiResult = gson.fromJson(jsonText, GeminiDiagnosisResult::class.java)

            val diseases = geminiResult.diseases?.map { disease ->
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
                isHealthy = geminiResult.is_healthy ?: true,
                healthScore = geminiResult.health_score ?: 100,
                primaryDiagnosis = geminiResult.primary_diagnosis ?: "Healthy",
                confidence = geminiResult.confidence ?: 0,
                diseases = diseases.sortedByDescending { it.probability },
                suggestions = geminiResult.suggestions ?: listOf("Continue regular monitoring."),
                leafDescription = geminiResult.leaf_description,
                analyzedAt = System.currentTimeMillis()
            )

            Result.success(diagnosis)
        } catch (e: JsonSyntaxException) {
            // Don't fabricate a verdict from a keyword scan — a malformed response is a
            // failure, not a diagnosis. Surface it so the UI can offer a retry.
            Timber.e(e, "Failed to parse Gemini JSON response (%d chars)", responseBody.length)
            Result.failure(e)
        } catch (e: Exception) {
            Timber.e(e, "Error parsing Gemini response")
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

// Gemini API request models (Gson omits null fields, so a part carries only text or inlineData)
private data class GeminiRequest(
    val contents: List<GeminiContent>,
    val generationConfig: GeminiGenerationConfig
)

private data class GeminiContent(
    val role: String?,
    val parts: List<GeminiPart>?
)

private data class GeminiPart(
    val text: String? = null,
    val inlineData: GeminiInlineData? = null,
    // Set on response parts that are thought summaries.
    val thought: Boolean? = null
)

private data class GeminiInlineData(
    @SerializedName("mimeType")
    val mimeType: String,
    val data: String
)

private data class GeminiGenerationConfig(
    val temperature: Float,
    val topK: Int,
    val topP: Float,
    val maxOutputTokens: Int,
    val responseMimeType: String,
    val thinkingConfig: GeminiThinkingConfig?
)

private data class GeminiThinkingConfig(
    val thinkingLevel: String
)

// Gemini API response models
private data class GeminiResponse(
    val candidates: List<GeminiCandidate>?,
    val promptFeedback: GeminiPromptFeedback?
)

private data class GeminiCandidate(
    val content: GeminiContent?,
    val finishReason: String?
)

private data class GeminiPromptFeedback(
    val blockReason: String?
)

// Internal data classes for diagnosis JSON parsing
private data class GeminiDiagnosisResult(
    val is_healthy: Boolean?,
    val health_score: Int?,
    val primary_diagnosis: String?,
    val confidence: Int?,
    val leaf_description: String?,
    val diseases: List<GeminiDisease>?,
    val suggestions: List<String>?
)

private data class GeminiDisease(
    val name: String?,
    val common_name: String?,
    val probability: Int?,
    val severity: String?,
    val description: String?,
    val treatments: List<String>?
)
