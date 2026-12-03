package com.leafdoc.app.data.repository

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.leafdoc.app.BuildConfig
import com.leafdoc.app.data.local.LeafSessionDao
import com.leafdoc.app.data.model.AlternativeFinding
import com.leafdoc.app.data.model.DiagnosisDisplay
import com.leafdoc.app.data.model.DiagnosisLabels
import com.leafdoc.app.data.model.DiagnosisStatus
import com.leafdoc.app.data.model.ImagingMethod
import com.leafdoc.app.data.model.LeafSession
import com.leafdoc.app.data.model.SymptomRegion
import com.leafdoc.app.data.model.VisualFeatures
import com.leafdoc.app.data.remote.ai.AiProvider
import com.leafdoc.app.data.remote.ai.ModelReply
import com.leafdoc.app.data.remote.ai.prompts.DiagnosisPrompt
import com.leafdoc.app.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import timber.log.Timber
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DiagnosisRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val applicationScope: CoroutineScope,
    private val aiProvider: AiProvider,
    private val sessionDao: LeafSessionDao,
    private val gson: Gson,
    private val preferencesManager: com.leafdoc.app.data.preferences.UserPreferencesManager
) {
    companion object {
        /** Images larger than this are downscaled before upload (the stored capture is untouched). */
        private const val MAX_UPLOAD_PIXELS = 4_000_000L
        private const val RECORD_DIR = "diagnoses"
    }

    private val prettyGson: Gson = GsonBuilder().setPrettyPrinting().serializeNulls().disableHtmlEscaping().create()

    val modelId: String get() = aiProvider.modelId
    val providerName: String get() = aiProvider.providerName
    val isConfigured: Boolean get() = aiProvider.isConfigured()

    /**
     * Runs one diagnosis of [imagePath] with the fixed model and prompt, stores it on the
     * session, and saves a record (prompt, raw reply, parsed fields, capture metadata) to
     * app storage and to Documents/LeafDoc/diagnoses.
     *
     * - Runs on the application scope, so leaving the Results screen doesn't abort the request.
     * - Fails fast (status untouched) when offline.
     * - If a re-run fails, the previous result is kept.
     */
    suspend fun analyzeLeaf(sessionId: String, imagePath: String): Result<DiagnosisDisplay> {
        if (!isOnline()) {
            return Result.failure(Exception("No internet connection. Try again when you're back online."))
        }
        return applicationScope.async(Dispatchers.IO) { runAnalysis(sessionId, imagePath) }.await()
    }

    private suspend fun runAnalysis(sessionId: String, imagePath: String): Result<DiagnosisDisplay> {
        val session = sessionDao.getSessionById(sessionId)
            ?: return Result.failure(Exception("Session not found"))
        val hadPreviousResult = session.diagnosisStatus == DiagnosisStatus.COMPLETED &&
            !session.diagnosisResult.isNullOrBlank()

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
            if (!imageFile.exists()) return fail("Image file not found", Exception("Image file not found"))
            bitmap = loadForUpload(imageFile)
                ?: return fail("Failed to load image", Exception("Failed to load image"))

            sessionDao.updateDiagnosisStatus(sessionId, DiagnosisStatus.PROCESSING)

            val method = ImagingMethod.fromName(session.imagingMethod)

            // Lightbox images: correct for LED dimming against the bare backlight strip before
            // the model sees them. Phone-only images have no reference and are sent as taken.
            var normalization: BacklightNormalizer.Result? = null
            if (method == ImagingMethod.LEAFDOC_CLAMP) {
                val (corrected, result) = BacklightNormalizer.normalize(bitmap)
                normalization = result
                if (corrected != null) {
                    bitmap.recycle()
                    bitmap = corrected
                }
                Timber.i(result.summary())
            }

            val promptText = DiagnosisPrompt.build(method)
            val sentWidth = bitmap.width
            val sentHeight = bitmap.height

            val reply = aiProvider.generate(bitmap, promptText).getOrElse { error ->
                return fail(error.message, error)
            }

            val analyzedAt = System.currentTimeMillis()
            val recordName = recordFileName(session, method, analyzedAt)
            val diagnosis = parseReply(sessionId, reply.text, method, analyzedAt, recordName)
                .copy(
                    sentImageWidth = sentWidth,
                    sentImageHeight = sentHeight,
                    inputNormalization = normalization?.summary()
                )

            saveRecord(
                recordName = recordName,
                session = session,
                method = method,
                imageFile = imageFile,
                sentWidth = sentWidth,
                sentHeight = sentHeight,
                promptText = promptText,
                reply = reply,
                diagnosis = diagnosis,
                normalization = normalization,
                fieldLabels = preferencesManager.fieldLabels.first()
            )

            sessionDao.updateDiagnosis(
                sessionId = sessionId,
                status = DiagnosisStatus.COMPLETED,
                result = gson.toJson(diagnosis),
                confidence = null
            )
            Result.success(diagnosis)
        } catch (e: CancellationException) {
            // Only reachable if the whole app scope is torn down; the startup reset cleans up.
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Error in analyzeLeaf")
            fail(e.message, e)
        } finally {
            bitmap?.recycle()
        }
    }

    /**
     * Parses the model's reply against the output contract. Anything that doesn't parse is kept
     * as an [DiagnosisLabels.UNPARSEABLE] result with the raw reply, never silently repaired.
     */
    private fun parseReply(
        sessionId: String,
        raw: String,
        method: ImagingMethod,
        analyzedAt: Long,
        recordName: String
    ): DiagnosisDisplay {
        fun base(parseError: String?) = DiagnosisDisplay(
            sessionId = sessionId,
            category = DiagnosisLabels.UNPARSEABLE,
            specificCondition = null,
            nitrogenStatus = "cannot_determine",
            confidence = "",
            imageQuality = "",
            imageQualityNotes = null,
            observations = null,
            reasoning = null,
            alternatives = emptyList(),
            wouldHelp = null,
            rawModelOutput = raw,
            parseError = parseError,
            modelId = aiProvider.modelId,
            promptVersion = DiagnosisPrompt.VERSION,
            imagingMethod = method.name,
            analyzedAt = analyzedAt,
            recordFileName = recordName
        )

        val obj: JsonObject = try {
            JsonParser.parseString(extractJsonObject(raw)).asJsonObject
        } catch (e: Exception) {
            return base("Reply is not a JSON object: ${e.message}")
        }

        fun str(key: String): String? =
            obj.get(key)?.takeIf { it.isJsonPrimitive }?.asString?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

        val category = str("category")?.lowercase()
            ?: return base("Reply has no \"category\" field")

        val alternatives = try {
            obj.getAsJsonArray("alternatives")?.mapNotNull { el ->
                val o = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                val cat = o.get("category")?.takeIf { it.isJsonPrimitive }?.asString ?: return@mapNotNull null
                AlternativeFinding(cat.lowercase(), o.get("why")?.takeIf { it.isJsonPrimitive }?.asString)
            } ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        val features = obj.get("visual_features")?.takeIf { it.isJsonObject }?.asJsonObject?.let { f ->
            fun fs(key: String): String? =
                f.get(key)?.takeIf { it.isJsonPrimitive }?.asString?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
            VisualFeatures(
                leafColor = fs("leaf_color"),
                chlorosisPattern = fs("chlorosis_pattern")?.lowercase(),
                chlorosisLocation = fs("chlorosis_location"),
                lesions = fs("lesions")?.lowercase(),
                lesionDescription = fs("lesion_description"),
                necrosis = fs("necrosis")?.lowercase(),
                affectedAreaPercent = fs("affected_area_percent")?.toDoubleOrNull()?.toInt()?.coerceIn(0, 100)
            )
        }

        // Boxes are kept only if they are well-formed; malformed ones are dropped, not guessed at.
        // The raw reply (with every box as sent) is always in the record.
        val regions = try {
            obj.getAsJsonArray("symptom_regions")?.mapNotNull { el ->
                val o = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                val arr = o.get("box_2d")?.takeIf { it.isJsonArray }?.asJsonArray ?: return@mapNotNull null
                if (arr.size() != 4) return@mapNotNull null
                val v = arr.map { it.asDouble.toInt().coerceIn(0, 1000) }
                val box = listOf(minOf(v[0], v[2]), minOf(v[1], v[3]), maxOf(v[0], v[2]), maxOf(v[1], v[3]))
                if (box[2] - box[0] < 1 || box[3] - box[1] < 1) return@mapNotNull null
                val label = o.get("label")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
                SymptomRegion(label.ifEmpty { "marked area" }, box)
            }?.take(DiagnosisPrompt.MAX_REGIONS) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        return base(null).copy(
            visualFeatures = features,
            symptomRegions = regions,
            category = category,
            specificCondition = str("specific_condition"),
            nitrogenStatus = str("nitrogen_status")?.lowercase() ?: "cannot_determine",
            confidence = str("confidence")?.lowercase() ?: "",
            imageQuality = str("image_quality")?.lowercase() ?: "",
            imageQualityNotes = str("image_quality_notes"),
            observations = str("observations"),
            reasoning = str("reasoning"),
            alternatives = alternatives,
            wouldHelp = str("would_help")
        )
    }

    private fun extractJsonObject(text: String): String {
        Regex("```(?:json)?\\s*([\\s\\S]*?)```").find(text)?.let { return it.groupValues[1].trim() }
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        return if (start >= 0 && end > start) text.substring(start, end + 1) else text.trim()
    }

    // ---- Diagnosis records ----

    private fun recordFileName(session: LeafSession, method: ImagingMethod, analyzedAt: Long): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(analyzedAt))
        return CaptureNaming.baseName(session, method) + "_diag_" + stamp + ".json"
    }

    private fun saveRecord(
        recordName: String,
        session: LeafSession,
        method: ImagingMethod,
        imageFile: File,
        sentWidth: Int,
        sentHeight: Int,
        promptText: String,
        reply: ModelReply,
        diagnosis: DiagnosisDisplay,
        normalization: BacklightNormalizer.Result?,
        fieldLabels: com.leafdoc.app.data.preferences.FieldLabels
    ) {
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).apply {
            timeZone = TimeZone.getDefault()
        }
        val record = linkedMapOf<String, Any?>(
            "record_type" to "leafdoc_diagnosis",
            "app_version" to "${BuildConfig.VERSION_NAME} (${BuildConfig.APPLICATION_ID})",
            "session_id" to session.id,
            "capture_name" to CaptureNaming.baseName(session, method),
            "leaf_number" to session.leafNumber,
            "treatment" to session.treatment,
            "farmer_id" to session.farmerId,
            "field_id" to session.fieldId,
            // Display names shown in the app for the three fields above (keys never change).
            "field_labels" to mapOf(
                "farmer_id" to fieldLabels.farmer,
                "field_id" to fieldLabels.field,
                "treatment" to fieldLabels.treatment
            ),
            "imaging_method" to method.name,
            "captured_at" to iso.format(Date(session.createdAt)),
            "analyzed_at" to iso.format(Date(diagnosis.analyzedAt)),
            "image_file_on_device" to imageFile.name,
            "image_sent_to_model_px" to "${sentWidth}x$sentHeight",
            "data_sent_to_provider" to "This image (JPEG) and the prompt text below. No location or session metadata.",
            "input_normalization" to if (normalization == null) linkedMapOf(
                "applied" to false,
                "reason" to "not a lightbox image (no backlight reference)"
            ) else linkedMapOf(
                "applied" to normalization.applied,
                "reason" to normalization.reason,
                "method" to "per-channel gain so the bare backlight strip reaches ${BacklightNormalizer.TARGET.toInt()}; " +
                    "applied to the copy sent to the model only, the stored photo is unchanged",
                "strip_box_x0_y0_x1_y1" to BacklightNormalizer.STRIP.toList(),
                "strip_mean_rgb" to normalization.stripMeanRgb.map { Math.round(it * 10) / 10.0 },
                "center_mean_rgb" to normalization.centerMeanRgb.map { Math.round(it * 10) / 10.0 },
                "strip_clipped_fraction" to Math.round(normalization.clippedFraction * 1000) / 1000.0,
                "gains_rgb" to normalization.gainsRgb.map { Math.round(it * 1000) / 1000.0 }
            ),
            "provider" to aiProvider.providerName,
            "model_id" to aiProvider.modelId,
            "sampling" to "model defaults (no temperature/top-p/top-k set)",
            "prompt_version" to DiagnosisPrompt.VERSION,
            "prompt_text" to promptText,
            "finish_reason" to reply.finishReason,
            "raw_model_output" to reply.text,
            "parse_error" to diagnosis.parseError,
            "parsed" to if (diagnosis.parseError == null) linkedMapOf(
                "category" to diagnosis.category,
                "specific_condition" to diagnosis.specificCondition,
                "nitrogen_status" to diagnosis.nitrogenStatus,
                "confidence" to diagnosis.confidence,
                "image_quality" to diagnosis.imageQuality,
                "visual_features" to diagnosis.visualFeatures?.let { f ->
                    linkedMapOf(
                        "leaf_color" to f.leafColor,
                        "chlorosis_pattern" to f.chlorosisPattern,
                        "chlorosis_location" to f.chlorosisLocation,
                        "lesions" to f.lesions,
                        "lesion_description" to f.lesionDescription,
                        "necrosis" to f.necrosis,
                        "affected_area_percent" to f.affectedAreaPercent
                    )
                },
                "symptom_regions_box_format" to "box_2d = [ymin, xmin, ymax, xmax], 0-1000, relative to the upright image sent to the model",
                "symptom_regions" to diagnosis.symptomRegions.map { r ->
                    linkedMapOf("label" to r.label, "box_2d" to r.box)
                }
            ) else null
        )
        val json = prettyGson.toJson(record)

        // 1. App-private copy (always).
        try {
            val dir = File(context.filesDir, RECORD_DIR).apply { mkdirs() }
            File(dir, recordName).writeText(json)
        } catch (e: Exception) {
            Timber.e(e, "Failed to save diagnosis record in app storage")
        }

        // 2. Shared copy in Documents/LeafDoc/diagnoses, reachable over USB.
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, recordName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOCUMENTS}/LeafDoc/$RECORD_DIR")
                }
                val uri = context.contentResolver.insert(MediaStore.Files.getContentUri("external"), values)
                    ?: throw Exception("MediaStore insert returned null")
                context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
            } else {
                val dir = File(context.getExternalFilesDir(null), RECORD_DIR).apply { mkdirs() }
                File(dir, recordName).writeText(json)
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to export diagnosis record")
        }
    }

    // ---- Helpers ----

    private fun isOnline(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /**
     * Decodes the image upright (applying its EXIF orientation, as the app's image viewer does)
     * and downscales it to at most [MAX_UPLOAD_PIXELS] for upload. Upright matters: the model's
     * boxes are drawn over the displayed image, so both must have the same orientation.
     */
    private fun loadForUpload(file: File): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth.toLong() * bounds.outHeight / (sample.toLong() * sample * 4) >= MAX_UPLOAD_PIXELS) {
            sample *= 2
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        decoded?.let { bmp ->
            val pixels = bmp.width.toLong() * bmp.height
            val scaled = if (pixels > MAX_UPLOAD_PIXELS) {
                val scale = kotlin.math.sqrt(MAX_UPLOAD_PIXELS.toDouble() / pixels)
                Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true)
                    .also { if (it != bmp) bmp.recycle() }
            } else bmp
            applyExifOrientation(file, scaled)
        }
    } catch (e: Exception) {
        Timber.e(e, "Failed to load image for upload")
        null
    }

    private fun applyExifOrientation(file: File, bmp: Bitmap): Bitmap {
        val orientation = try {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
            )
        } catch (e: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.postScale(-1f, 1f) }
            else -> return bmp
        }
        val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
        if (rotated != bmp) bmp.recycle()
        return rotated
    }

    /**
     * Reads a stored result. Results saved by an older build (a different contract) return null,
     * so the screen offers a fresh run instead of showing a misread result.
     */
    fun parseSavedDiagnosis(json: String?): DiagnosisDisplay? {
        if (json.isNullOrBlank()) return null
        return try {
            val parsed = gson.fromJson(json, DiagnosisDisplay::class.java)
            // Gson can leave "non-null" Kotlin fields null when reading an older format.
            if (parsed == null || parsed.promptVersion == null || parsed.category == null ||
                parsed.rawModelOutput == null
            ) null else parsed.copy(
                alternatives = parsed.alternatives ?: emptyList(),
                symptomRegions = parsed.symptomRegions ?: emptyList()
            )
        } catch (e: Exception) {
            Timber.w(e, "Failed to read saved diagnosis")
            null
        }
    }
}

/** File names shared by exported images and diagnosis records, so the two can be matched. */
object CaptureNaming {
    fun baseName(session: LeafSession, method: ImagingMethod): String {
        val parts = mutableListOf("LeafDoc")
        if (session.treatment.isNotBlank()) parts.add(clean(session.treatment))
        parts.add("Leaf${session.leafNumber}")
        parts.add(method.shortCode)
        parts.add(SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(session.createdAt)))
        parts.add(session.id.take(8))
        return parts.joinToString("_")
    }

    private fun clean(s: String): String =
        s.trim().take(24).replace(Regex("[^A-Za-z0-9-]+"), "-").trim('-').ifEmpty { "x" }
}
