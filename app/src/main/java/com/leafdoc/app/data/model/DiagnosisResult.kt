package com.leafdoc.app.data.model

/**
 * One diagnosis run, as stored on the session and shown on the Results screen.
 *
 * The model's reply is kept verbatim in [rawModelOutput]; every other field is parsed from it.
 * If the reply could not be parsed, [parseError] is set and [category] is
 * [DiagnosisLabels.UNPARSEABLE], so a malformed answer is shown as a failure rather than hidden.
 */
data class DiagnosisDisplay(
    val sessionId: String,
    val category: String,
    val specificCondition: String?,
    val nitrogenStatus: String,
    val confidence: String,
    val imageQuality: String,
    val imageQualityNotes: String?,
    val observations: String?,
    val reasoning: String?,
    val alternatives: List<AlternativeFinding>,
    val wouldHelp: String?,
    val rawModelOutput: String,
    val parseError: String?,
    val modelId: String,
    val promptVersion: String,
    val imagingMethod: String,
    val analyzedAt: Long,
    /** File name of the saved diagnosis record (Documents/LeafDoc/diagnoses). */
    val recordFileName: String?,
    /** Structured visual symptoms (prompt v2+; null for older results). */
    val visualFeatures: VisualFeatures? = null,
    /** Areas the model points to as evidence (prompt v2+). */
    val symptomRegions: List<SymptomRegion> = emptyList(),
    /** Size of the (upright) image the model saw; boxes are relative to it. */
    val sentImageWidth: Int? = null,
    val sentImageHeight: Int? = null,
    /** Lightbox images: what the backlight correction did before upload (null for phone-only). */
    val inputNormalization: String? = null
)

data class AlternativeFinding(
    val category: String,
    val why: String?
)

/** What the model reports seeing, in fixed fields so runs can be compared. */
data class VisualFeatures(
    val leafColor: String?,
    val chlorosisPattern: String?,
    val chlorosisLocation: String?,
    val lesions: String?,
    val lesionDescription: String?,
    val necrosis: String?,
    /** The model's visual estimate of the share of visible leaf tissue with symptoms. */
    val affectedAreaPercent: Int?
)

/**
 * One area the model marked. [box] is Gemini's box_2d convention:
 * [ymin, xmin, ymax, xmax], each 0–1000 relative to the image sent.
 */
data class SymptomRegion(
    val label: String,
    val box: List<Int>
)

/** Human-readable labels for the contract's fixed values. */
object DiagnosisLabels {
    const val INSUFFICIENT_EVIDENCE = "insufficient_evidence"
    const val UNPARSEABLE = "unparseable_response"

    fun category(value: String): String = when (value) {
        "healthy" -> "Healthy"
        "nitrogen_deficiency" -> "Nitrogen deficiency"
        "other_nutrient_deficiency" -> "Other nutrient deficiency"
        "water_stress" -> "Water stress"
        "herbicide_injury" -> "Herbicide injury"
        "disease" -> "Disease"
        INSUFFICIENT_EVIDENCE -> "Insufficient evidence"
        UNPARSEABLE -> "Unreadable model response"
        else -> value
    }

    fun nitrogen(value: String): String = when (value) {
        "adequate" -> "Adequate"
        "mild_deficiency" -> "Mild deficiency"
        "severe_deficiency" -> "Severe deficiency"
        "cannot_determine" -> "Cannot determine"
        else -> value
    }

    fun confidence(value: String): String = when (value) {
        "low" -> "Low"
        "medium" -> "Medium"
        "high" -> "High"
        else -> value
    }

    fun chlorosisPattern(value: String): String = when (value) {
        "none" -> "None"
        "uniform_pale" -> "Uniformly pale / yellow-green"
        "v_shaped_from_tip_along_midrib" -> "V-shaped from tip along midrib"
        "interveinal_striping" -> "Striping between veins"
        "marginal_from_tip" -> "Along margins from tip"
        "patchy" -> "Patchy"
        "not_visible" -> "Not visible in frame"
        "other" -> "Other"
        else -> value.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }

    fun presence(value: String): String = when (value) {
        "none" -> "None"
        "present" -> "Present"
        "unclear" -> "Unclear"
        else -> value.replaceFirstChar { it.uppercase() }
    }

    fun imageQuality(value: String): String = when (value) {
        "good" -> "Good"
        "limited" -> "Limited"
        "unusable" -> "Unusable"
        else -> value
    }
}
