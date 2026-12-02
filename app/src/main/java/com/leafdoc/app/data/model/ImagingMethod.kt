package com.leafdoc.app.data.model

/**
 * How a capture was taken. Recorded on every session and stated truthfully in the diagnosis
 * prompt, so a handheld photo is never described to the model as a clamp capture.
 */
enum class ImagingMethod(
    val displayName: String,
    val shortCode: String,
    /** Sentence(s) the diagnosis prompt uses to describe how the image was taken. */
    val promptDescription: String
) {
    LEAFDOC_CLAMP(
        displayName = "LeafDoc clamp",
        shortCode = "CLAMP",
        promptDescription = "Taken through the LeafDoc clamp: the leaf section is held flat against an " +
            "LED-backlit window and the phone photographs light transmitted through the blade, at a " +
            "fixed distance and angle. Veins and the midrib show as lines in the transmitted light."
    ),
    HANDHELD(
        displayName = "Handheld",
        shortCode = "HANDHELD",
        promptDescription = "Taken handheld under whatever ambient light was present, with no clamp " +
            "and no backlight. Lighting, angle and background were not controlled."
    );

    companion object {
        fun fromName(name: String?): ImagingMethod =
            entries.firstOrNull { it.name == name } ?: LEAFDOC_CLAMP
    }
}
