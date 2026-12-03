package com.leafdoc.app.data.model

/**
 * How a capture was taken. Recorded on every session and stated truthfully in the diagnosis
 * prompt, so a phone-only photo is never described to the model as a lightbox capture.
 *
 * The enum names and short codes (CLAMP / HANDHELD) are kept from earlier builds because they
 * are stored in the database and used in file names; only the displayed names changed.
 */
enum class ImagingMethod(
    val displayName: String,
    val shortCode: String,
    /** Sentence(s) the diagnosis prompt uses to describe how the image was taken. */
    val promptDescription: String
) {
    LEAFDOC_CLAMP(
        displayName = "LeafDoc lightbox",
        shortCode = "CLAMP",
        promptDescription = "Taken in the LeafDoc lightbox: the leaf piece lies flat on a diffused " +
            "LED-backlit window inside a closed box, and the phone, fixed on the lid, photographs light " +
            "transmitted through the blade at a fixed distance and angle. Veins and the midrib show as " +
            "lines in the transmitted light."
    ),
    HANDHELD(
        displayName = "Phone only",
        shortCode = "HANDHELD",
        promptDescription = "Taken with the phone alone, held by hand under whatever ambient light was " +
            "present, with the leaf piece lying on a surface, no lightbox and no backlight. Lighting, angle and background were not controlled."
    );

    companion object {
        fun fromName(name: String?): ImagingMethod =
            entries.firstOrNull { it.name == name } ?: LEAFDOC_CLAMP
    }
}
