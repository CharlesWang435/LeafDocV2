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
 * Anthropic Claude AI provider implementation.
 * Uses Claude Opus 5.5 for detailed, nuanced corn leaf disease diagnosis.
 */
@Singleton
class ClaudeAiProvider @Inject constructor(
    private val gson: Gson,
    private val okHttpClient: OkHttpClient,
    private val apiKey: String
) : AiProvider {

    companion object {
        private const val CLAUDE_API_URL = "https://api.anthropic.com/v1/messages"
        private const val CLAUDE_MODEL = "claude-opus-5-5"
        private const val CLAUDE_API_VERSION = "2023-06-01"
        // On a safety-classifier decline the API re-runs the request on a fallback model
        // chosen by refusal category, inside the same call.
        private const val FALLBACK_BETA = "server-side-fallback-2026-07-01"
        // Opus 5.5 always thinks, and thinking shares max_tokens with the answer, so give the
        // request room beyond the template's answer budget so the JSON isn't cut off.
        private const val MIN_MAX_TOKENS = 16_000
        private const val MAX_IMAGE_SIZE_BYTES = 5_000_000 // 5MB limit for Claude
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

            // Build Claude API request
            val requestBody = ClaudeRequest(
                model = CLAUDE_MODEL,
                maxTokens = maxOf(maxTokens, MIN_MAX_TOKENS),
                messages = listOf(
                    ClaudeMessage(
                        role = "user",
                        content = listOf(
                            ClaudeContent.ImageContent(
                                type = "image",
                                source = ClaudeImageSource(
                                    type = "base64",
                                    mediaType = "image/jpeg",
                                    data = base64Image
                                )
                            ),
                            ClaudeContent.TextContent(
                                type = "text",
                                text = promptText
                            )
                        )
                    )
                ),
                // Opus 5.5 rejects disabled thinking; effort is the only depth control, and
                // its default is medium, so set it explicitly.
                outputConfig = ClaudeOutputConfig(effort = "medium"),
                fallbacks = "default"
            )

            val requestBodyJson = gson.toJson(requestBody)

            val request = Request.Builder()
                .url(CLAUDE_API_URL)
                .addHeader("x-api-key", apiKey)
                .addHeader("anthropic-version", CLAUDE_API_VERSION)
                .addHeader("anthropic-beta", FALLBACK_BETA)
                .addHeader("content-type", "application/json")
                .post(requestBodyJson.toRequestBody("application/json".toMediaType()))
                .build()

            val responseBody = retryWithBackoff {
                okHttpClient.newCall(request).await().use { response ->
                    val body = response.body?.string()
                        ?: throw Exception("Empty response from Claude")
                    if (isRetryableStatus(response.code)) {
                        throw RetryableHttpException(response.code, "Claude API busy (${response.code})")
                    }
                    if (!response.isSuccessful) {
                        Timber.e("Claude API error: ${response.code} ${response.message}")
                        throw Exception("Claude API error: ${response.code} - ${response.message}")
                    }
                    body
                }
            }

            Timber.d("Claude response received (%d chars)", responseBody.length)

            parseClaudeResponse(sessionId, responseBody)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Failed to analyze leaf image with Claude")
            Result.failure(e)
        }
    }

    override fun isConfigured(): Boolean {
        return apiKey.isNotBlank()
    }

    override fun getProviderType(): String = "Claude"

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

    private fun parseClaudeResponse(sessionId: String, responseBody: String): Result<DiagnosisDisplay> {
        return try {
            val claudeResponse = gson.fromJson(responseBody, ClaudeResponse::class.java)

            // A refusal is an HTTP 200, so check stop_reason before reading content. It means
            // the fallback model declined too.
            if (claudeResponse.stopReason == "refusal") {
                throw Exception("Claude declined to analyze this image")
            }
            if (claudeResponse.stopReason == "max_tokens") {
                Timber.w("Claude response hit max_tokens; JSON may be truncated")
            }

            // Extract text content from response
            val responseText = claudeResponse.content
                .firstOrNull { it.type == "text" && !it.text.isNullOrBlank() }
                ?.text
                ?: throw Exception("No text content in Claude response")

            // Extract JSON from response
            val jsonText = extractJsonFromResponse(responseText)

            val diagnosisResult = gson.fromJson(jsonText, ClaudeDiagnosisResult::class.java)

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
            Timber.e(e, "Failed to parse Claude JSON response")
            Result.failure(e)
        } catch (e: Exception) {
            Timber.e(e, "Error parsing Claude response")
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

// Claude API request models
private data class ClaudeRequest(
    val model: String,
    @SerializedName("max_tokens")
    val maxTokens: Int,
    // No `temperature` field: current Claude models reject sampling parameters with a 400, so
    // the template temperature is intentionally not forwarded to this provider.
    val messages: List<ClaudeMessage>,
    // No `thinking` field: Opus 5.5 always runs adaptive thinking and rejects "disabled".
    @SerializedName("output_config")
    val outputConfig: ClaudeOutputConfig,
    // "default" routes a refusal to a fallback model by refusal category.
    val fallbacks: String
)

private data class ClaudeOutputConfig(
    val effort: String
)

private data class ClaudeMessage(
    val role: String,
    val content: List<ClaudeContent>
)

private sealed class ClaudeContent {
    data class TextContent(
        val type: String,
        val text: String
    ) : ClaudeContent()

    data class ImageContent(
        val type: String,
        val source: ClaudeImageSource
    ) : ClaudeContent()
}

private data class ClaudeImageSource(
    val type: String,
    @SerializedName("media_type")
    val mediaType: String,
    val data: String
)

// Claude API response models
private data class ClaudeResponse(
    val content: List<ClaudeResponseContent>,
    val model: String,
    val role: String,
    @SerializedName("stop_reason")
    val stopReason: String?
)

// Deliberately a concrete class rather than a sealed hierarchy: Gson cannot instantiate an
// abstract type when deserializing, so a sealed content block fails to parse at runtime.
// Blocks other than text (e.g. thinking) arrive with a null `text` and are skipped.
private data class ClaudeResponseContent(
    val type: String,
    val text: String?
)

// Diagnosis result parsing models
private data class ClaudeDiagnosisResult(
    val is_healthy: Boolean?,
    val health_score: Int?,
    val primary_diagnosis: String?,
    val confidence: Int?,
    val leaf_description: String?,
    val diseases: List<ClaudeDisease>?,
    val suggestions: List<String>?
)

private data class ClaudeDisease(
    val name: String?,
    val common_name: String?,
    val probability: Int?,
    val severity: String?,
    val description: String?,
    val treatments: List<String>?
)
