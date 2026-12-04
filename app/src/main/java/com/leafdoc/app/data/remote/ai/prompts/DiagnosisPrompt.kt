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
 * v2 adds fixed visual-feature fields (so runs can be compared field by field) and asks the
 * model to mark the areas its answer is based on with boxes, which the app draws on the image.
 *
 * v3 drops the gray-card note (no card is used) and tells the model that the bare backlight
 * panel left visible in lightbox images as a calibration reference is not leaf tissue.
 *
 * v4 renames the methods in the image description ("LeafDoc lightbox" / "phone alone"). From v4
 * on, lightbox images are color-corrected against the bare backlight before upload when the
 * strip is usable (see BacklightNormalizer; each record says whether it was applied).
 *
 * v5: samples are pieces cut from a leaf, so the model is told that straight cut edges, and
 * browning or drying right along them, come from sampling and are not symptoms.
 *
 * v6: the v5 pilot showed the model reading the light/dark parallel stripes of a backlit leaf
 * (vein structure seen by transmitted light) as interveinal chlorosis, with large and unstable
 * affected-area estimates in lightbox images. The model is now told that this striping is normal
 * leaf structure and that only color differences beyond it count as symptoms.
 *
 * Bump [VERSION] whenever the text changes, so every saved result names the prompt it used.
 */
object DiagnosisPrompt {

    const val VERSION = "leafdoc-eval-v6"
    const val MAX_REGIONS = 8

    fun build(method: ImagingMethod): String = """
You are helping a plant-science student evaluate a phone-based corn leaf imaging prototype. Look at the attached RGB photo of a piece cut from ONE corn (Zea mays) leaf, report what you see, then give a cautious assessment.

HOW THE IMAGE WAS TAKEN
- ${method.promptDescription}
- The sample is a piece cut from the leaf blade, not the whole leaf or plant. Patterns that depend on the leaf tip, the leaf's position on the plant, or the whole plant may not be visible.
- Straight, clean edges across the piece are cuts made to take the sample, not symptoms. A thin band of browning, darkening or drying right along a cut edge is handling damage: do not count it as a symptom, in the affected-area estimate or in the marked boxes. Judge the tissue away from the cut edges.
- In backlit images, part of the bare, uncovered backlight panel may show around the piece as a bright, featureless area. It is the light source, not leaf tissue: leave it out of every color judgment, the affected-area estimate and the marked boxes, and do not read it as bleached or dead tissue.
- In backlit images, light shines through the leaf, so the parallel veins and the tissue between them show as regular alternating darker and lighter stripes along the whole blade. This striping is normal corn leaf structure seen by transmitted light, not interveinal chlorosis: do not report it as a chlorosis pattern, do not count it in the affected-area estimate and do not mark it with boxes. Count yellowing only where tissue is clearly paler or yellower than the same kind of stripe elsewhere on the piece.
- This is an ordinary RGB phone camera, not a spectral instrument. Nothing in this image measures nitrogen or chlorophyll directly.

STEP 1 - OBSERVE (before any assessment)
Describe only what is visible: the overall color and how uniform it is; any yellowing or paleness and its pattern (uniform, stripes between the veins, along the midrib, along the margins, from the tip); the midrib and veins; any spots, lesions, pustules, streaks or dead tissue (size, shape, color, borders, distribution); and anything that limits what can be seen (blur, glare, over- or under-exposure, shadows, only part of the leaf).
Also fill in the "visual_features" fields from what you see. "affected_area_percent" is your visual estimate of the share of the visible leaf tissue (not the backlight panel or background) that shows any symptom; use 0 when there is none.

STEP 2 - MARK THE EVIDENCE
Mark the areas of the image that your observations and assessment are based on: each symptom area (yellowing, lesions, dead tissue), and any area where glare, blur or shadow limits what you can see. Use up to ${MAX_REGIONS} boxes, each with a short label (for example "chlorosis along midrib", "tan lesion", "glare"). Give each box as "box_2d": [ymin, xmin, ymax, xmax], with every value an integer from 0 to 1000 relative to the full image (0,0 is the top-left corner). Draw boxes only around things that are actually visible. If the visible leaf has no symptom and nothing limits the view, return an empty list.

STEP 3 - ASSESS
Choose exactly one category:
- "healthy": no visible symptom.
- "nitrogen_deficiency": an overall pale or yellow-green blade, or yellowing that starts at the tip and runs down the midrib in a V shape on older leaves.
- "other_nutrient_deficiency": for example stripes of yellowing between the veins (magnesium, sulfur, zinc) or yellowing and dying margins starting at the tip (potassium).
- "water_stress": a rolled or dull gray-green leaf without lesions.
- "herbicide_injury": bleached white or yellow tissue, abnormal banding or malformation not explained by the categories above.
- "disease": lesions, pustules or spots consistent with a fungal or bacterial disease (for example Gray Leaf Spot, Northern Corn Leaf Blight, Common Rust, Southern Rust, Tar Spot, Goss's Wilt).
- "insufficient_evidence": the image does not allow a responsible choice between categories.

RULES
- Your assessment must follow from your Step 1 observations and the areas you marked in Step 2. If you observed no lesions, do not choose "disease".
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
  "visual_features": {
    "leaf_color": "string: overall color and how uniform it is",
    "chlorosis_pattern": "none" | "uniform_pale" | "v_shaped_from_tip_along_midrib" | "interveinal_striping" | "marginal_from_tip" | "patchy" | "not_visible" | "other",
    "chlorosis_location": "string: where on the visible blade, or null if none",
    "lesions": "none" | "present" | "unclear",
    "lesion_description": "string: shape, size, color, borders, distribution; or null if none",
    "necrosis": "none" | "present" | "unclear",
    "affected_area_percent": integer from 0 to 100
  },
  "symptom_regions": [ { "label": "string", "box_2d": [ymin, xmin, ymax, xmax] } ],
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
