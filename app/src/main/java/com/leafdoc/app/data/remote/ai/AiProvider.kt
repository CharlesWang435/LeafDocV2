package com.leafdoc.app.data.remote.ai

import android.graphics.Bitmap

/**
 * The vision model used for diagnosis. The evaluation build has exactly one implementation
 * ([GeminiAiProvider]) and one fixed prompt; the provider only transports the request and returns
 * the model's reply text unchanged. Parsing happens in DiagnosisRepository, so the raw reply is
 * always available to save.
 */
interface AiProvider {
    /** Human-readable provider name, e.g. "Google Gemini API". */
    val providerName: String

    /** Exact model identifier sent to the API. */
    val modelId: String

    /** Sends [bitmap] and [promptText] and returns the model's reply text, unmodified. */
    suspend fun generate(bitmap: Bitmap, promptText: String): Result<ModelReply>

    /** True if an API key is configured. */
    fun isConfigured(): Boolean
}

data class ModelReply(
    val text: String,
    val finishReason: String?
)
