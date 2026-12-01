package com.leafdoc.app.data.repository

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.leafdoc.app.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import com.google.gson.Gson
import com.leafdoc.app.data.local.LeafSessionDao
import com.leafdoc.app.data.model.*
import com.leafdoc.app.data.preferences.UserPreferencesManager
import com.leafdoc.app.data.remote.ai.AiProviderFactory
import com.leafdoc.app.data.remote.ai.prompts.PromptLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DiagnosisRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val applicationScope: CoroutineScope,
    private val aiProviderFactory: AiProviderFactory,
    private val preferencesManager: UserPreferencesManager,
    private val sessionDao: LeafSessionDao,
    private val gson: Gson
) {
    /**
     * Runs an AI diagnosis for [imagePath] and stores the result on the session.
     *
     * - Runs on the application scope, so leaving the Results screen doesn't abort a paid
     *   request half-way; the screen observes the session row and picks the result up.
     * - Fails fast (status untouched) when the device is offline.
     * - Status transitions don't clear an earlier result: if a re-analysis fails, the previous
     *   successful diagnosis is kept (status back to COMPLETED) and the error is returned.
     */
    suspend fun analyzeLeaf(
        sessionId: String,
        imagePath: String,
        latitude: Double? = null,
        longitude: Double? = null,
        overrideProvider: AiProviderType? = null,
        overridePromptId: String? = null
    ): Result<DiagnosisDisplay> {
        if (!isOnline()) {
            return Result.failure(
                Exception("No internet connection. Try the diagnosis again when you're back online.")
            )
        }
        return applicationScope.async(Dispatchers.IO) {
            runAnalysis(sessionId, imagePath, latitude, longitude, overrideProvider, overridePromptId)
        }.await()
    }

    private suspend fun runAnalysis(
        sessionId: String,
        imagePath: String,
        latitude: Double?,
        longitude: Double?,
        overrideProvider: AiProviderType?,
        overridePromptId: String?
    ): Result<DiagnosisDisplay> {
        val hadPreviousResult = sessionDao.getSessionById(sessionId)
            ?.let { it.diagnosisStatus == DiagnosisStatus.COMPLETED && !it.diagnosisResult.isNullOrBlank() }
            ?: false

        suspend fun fail(message: String?, error: Throwable): Result<DiagnosisDisplay> {
            if (hadPreviousResult) {
                sessionDao.updateDiagnosisStatus(sessionId, DiagnosisStatus.COMPLETED)
            } else {
                sessionDao.updateDiagnosis(sessionId, DiagnosisStatus.FAILED, message, null)
            }
            return Result.failure(error)
        }

        var bitmap: Bitmap? = null
        return try {
            sessionDao.updateDiagnosisStatus(sessionId, DiagnosisStatus.UPLOADING)

            val imageFile = File(imagePath)
            if (!imageFile.exists()) {
                return fail("Image file not found", Exception("Image file not found"))
            }

            bitmap = loadAndResizeBitmap(imageFile)
                ?: return fail("Failed to load image", Exception("Failed to load image"))

            sessionDao.updateDiagnosisStatus(sessionId, DiagnosisStatus.PROCESSING)

            val selectedProvider = overrideProvider ?: preferencesManager.aiProvider.first()
            val promptTemplateId = overridePromptId ?: preferencesManager.promptTemplateId.first()

            val aiProvider = aiProviderFactory.getProvider(selectedProvider)
                ?: run {
                    val msg = "AI provider ${selectedProvider.displayName} is not configured. Please check API keys in settings."
                    return fail(msg, Exception(msg))
                }

            val promptTemplate = PromptLibrary.getTemplateById(promptTemplateId)
                ?: PromptLibrary.getStandardAnalysisTemplate()
            val promptText = promptTemplate.buildPrompt(latitude, longitude)

            Timber.d("Using AI provider: ${selectedProvider.displayName}, Template: ${promptTemplate.info.displayName}")

            val result = aiProvider.analyzeLeafImage(
                sessionId = sessionId,
                bitmap = bitmap,
                promptText = promptText,
                latitude = latitude,
                longitude = longitude,
                temperature = promptTemplate.temperature,
                maxTokens = promptTemplate.maxTokens
            )

            result.fold(
                onSuccess = { diagnosis ->
                    sessionDao.updateDiagnosis(
                        sessionId = sessionId,
                        status = DiagnosisStatus.COMPLETED,
                        result = serializeDiagnosis(diagnosis),
                        confidence = diagnosis.confidence / 100f
                    )
                    Result.success(diagnosis)
                },
                onFailure = { error ->
                    Timber.e(error, "${selectedProvider.displayName} analysis failed")
                    fail(error.message, error)
                }
            )
        } catch (e: CancellationException) {
            // Only reachable if the whole app scope is torn down; the startup reset
            // (resetInterruptedDiagnoses) cleans up any UPLOADING/PROCESSING left behind.
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Error in analyzeLeaf")
            fail(e.message, e)
        } finally {
            bitmap?.recycle()
        }
    }

    private fun isOnline(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
    private fun loadAndResizeBitmap(file: File): Bitmap? {
        return try {
            // First, get dimensions without loading full bitmap
            val options = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeFile(file.absolutePath, options)

            // Calculate sample size to stay under max pixels
            val maxPixels = 4_000_000 // 4 megapixels max for Gemini
            val currentPixels = options.outWidth.toLong() * options.outHeight.toLong()

            val loadOptions = BitmapFactory.Options()
            if (currentPixels > maxPixels) {
                val scale = kotlin.math.sqrt(maxPixels.toDouble() / currentPixels.toDouble())
                val targetWidth = (options.outWidth * scale).toInt()
                val targetHeight = (options.outHeight * scale).toInt()
                loadOptions.inSampleSize = calculateInSampleSize(options, targetWidth, targetHeight)
            }

            val bitmap = BitmapFactory.decodeFile(file.absolutePath, loadOptions)

            // Further resize if still too large
            resizeBitmapIfNeeded(bitmap)
        } catch (e: Exception) {
            Timber.e(e, "Failed to load bitmap from file")
            null
        }
    }

    private fun resizeBitmapIfNeeded(bitmap: Bitmap): Bitmap {
        val maxPixels = 4_000_000 // 4 megapixels max for Gemini
        val currentPixels = bitmap.width.toLong() * bitmap.height.toLong()

        return if (currentPixels > maxPixels) {
            val scale = kotlin.math.sqrt(maxPixels.toDouble() / currentPixels.toDouble())
            val newWidth = (bitmap.width * scale).toInt()
            val newHeight = (bitmap.height * scale).toInt()
            Bitmap.createScaledBitmap(bitmap, newWidth, newHeight, true)
        } else {
            bitmap
        }
    }

    private fun calculateInSampleSize(
        options: BitmapFactory.Options,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        val (height, width) = options.outHeight to options.outWidth
        var inSampleSize = 1

        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2

            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    private fun serializeDiagnosis(diagnosis: DiagnosisDisplay): String {
        return gson.toJson(diagnosis)
    }

    fun parseSavedDiagnosis(sessionId: String, json: String?): DiagnosisDisplay? {
        if (json.isNullOrBlank()) return null

        return try {
            gson.fromJson(json, DiagnosisDisplay::class.java)
        } catch (e: Exception) {
            Timber.w(e, "Failed to parse saved diagnosis JSON")
            // Fallback for legacy format
            try {
                val isHealthy = json.contains("\"isHealthy\":true") || json.contains("\"is_healthy\":true")
                val healthScore = Regex("\"health[Ss]core\":(\\d+)").find(json)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                val primaryDiagnosis = Regex("\"primary[Dd]iagnosis\":\"([^\"]+)\"").find(json)?.groupValues?.get(1)
                val confidence = Regex("\"confidence\":(\\d+)").find(json)?.groupValues?.get(1)?.toIntOrNull() ?: 0

                DiagnosisDisplay(
                    sessionId = sessionId,
                    isHealthy = isHealthy,
                    healthScore = healthScore,
                    primaryDiagnosis = primaryDiagnosis,
                    confidence = confidence,
                    diseases = emptyList(),
                    suggestions = emptyList(),
                    leafDescription = null,
                    analyzedAt = System.currentTimeMillis()
                )
            } catch (e: Exception) {
                Timber.e(e, "Failed to parse legacy diagnosis format")
                null
            }
        }
    }
}
