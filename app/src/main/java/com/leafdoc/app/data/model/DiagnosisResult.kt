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
    val recordFileName: String?
)

data class AlternativeFinding(
    val category: String,
    val why: String?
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

    fun imageQuality(value: String): String = when (value) {
        "good" -> "Good"
        "limited" -> "Limited"
        "unusable" -> "Unusable"
        else -> value
    }
}
