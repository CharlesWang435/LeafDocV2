package com.leafdoc.app.data.remote.ai.prompts

import com.leafdoc.app.data.model.ImagingMethod

/**
 * The single, fixed diagnosis prompt used for every evaluation run.
 *
 * Changes from the Milestone 2 prompts, made after the preliminary stakeholder review:
 * - the label set includes nutrient and abiotic causes, not only pathogens;
 * - "insufficient_evidence" is an explicit, acceptable answer;
 * - the model must describe what it sees before it assesses, and the assessment must follow
 *   from that description;
 * - confidence is low / medium / high, not an uncalibrated percentage;
 * - no treatment or management recommendations;
 * - no location or other session metadata is included.
 *
 * Bump [VERSION] whenever the text changes, so every saved result names the prompt it used.
 */
object DiagnosisPrompt {

    const val VERSION = "leafdoc-eval-v1"

    fun build(method: ImagingMethod): String = """
You are helping a plant-science student evaluate a phone-based corn leaf imaging prototype. Look at the attached RGB photo of part of ONE corn (Zea mays) leaf, report what you see, then give a cautious assessment.

HOW THE IMAGE WAS TAKEN
- ${method.promptDescription}
- Only a section of the leaf blade is in the frame, not the whole leaf or plant. Patterns that depend on the leaf tip, the leaf's position on the plant, or the whole plant may not be visible.
- A neutral gray reference card may appear in the frame. Use it only as a color and brightness reference; it is not leaf tissue.
- This is an ordinary RGB phone camera, not a spectral instrument. Nothing in this image measures nitrogen or chlorophyll directly.

STEP 1 - OBSERVE (before any assessment)
Describe only what is visible: the overall color and how uniform it is; any yellowing or paleness and its pattern (uniform, stripes between the veins, along the midrib, along the margins, from the tip); the midrib and veins; any spots, lesions, pustules, streaks or dead tissue (size, shape, color, borders, distribution); and anything that limits what can be seen (blur, glare, over- or under-exposure, shadows, only part of the leaf).

STEP 2 - ASSESS
Choose exactly one category:
- "healthy": no visible symptom.
- "nitrogen_deficiency": an overall pale or yellow-green blade, or yellowing that starts at the tip and runs down the midrib in a V shape on older leaves.
- "other_nutrient_deficiency": for example stripes of yellowing between the veins (magnesium, sulfur, zinc) or yellowing and dying margins starting at the tip (potassium).
- "water_stress": a rolled or dull gray-green leaf without lesions.
- "herbicide_injury": bleached white or yellow tissue, abnormal banding or malformation not explained by the categories above.
- "disease": lesions, pustules or spots consistent with a fungal or bacterial disease (for example Gray Leaf Spot, Northern Corn Leaf Blight, Common Rust, Southern Rust, Tar Spot, Goss's Wilt).
- "insufficient_evidence": the image does not allow a responsible choice between categories.

RULES
- Your assessment must follow from your Step 1 observations. If you observed no lesions, do not choose "disease".
- Choose "insufficient_evidence" when image quality limits what you can see, when the visible symptoms fit more than one category about equally, or when the deciding feature (such as the leaf tip or the leaf's position on the plant) is not in the frame. This is an expected and useful answer, not a failure.
- "confidence" is "low", "medium" or "high", never a percentage. Use "high" only when the visible pattern is distinctive and nothing important is hidden.
- "nitrogen_status" is your visual judgment only ("adequate", "mild_deficiency", "severe_deficiency" or "cannot_determine"). It is not a measurement.
- Do not give treatment, fertilizer, fungicide or other management recommendations.

OUTPUT
Respond with ONLY one JSON object and no other text, in exactly this shape:
{
  "image_quality": "good" | "limited" | "unusable",
  "image_quality_notes": "string",
  "observations": "string: your Step 1 description",
  "category": "healthy" | "nitrogen_deficiency" | "other_nutrient_deficiency" | "water_stress" | "herbicide_injury" | "disease" | "insufficient_evidence",
  "specific_condition": "string, or null if you cannot name one",
  "nitrogen_status": "adequate" | "mild_deficiency" | "severe_deficiency" | "cannot_determine",
  "confidence": "low" | "medium" | "high",
  "reasoning": "string: how your observations support the category",
  "alternatives": [ { "category": "one of the categories above", "why": "string" } ],
  "would_help": "string: what other view or measurement would resolve the uncertainty"
}
""".trim()
}
