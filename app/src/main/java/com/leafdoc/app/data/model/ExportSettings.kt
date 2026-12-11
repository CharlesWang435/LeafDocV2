package com.leafdoc.app.data.model

/**
 * Settings for exporting stitched leaf images.
 */
data class ExportSettings(
    val format: ImageFormat = ImageFormat.JPEG,
    val quality: Int = 95,  // 0-100 for JPEG
    val includeMetadata: Boolean = true,
    val exportLocation: ExportLocation = ExportLocation.PICTURES_FOLDER,
    val exportMode: ExportMode = ExportMode.STITCHED_ONLY
)

enum class ImageFormat(
    val displayName: String,
    val extension: String,
    val mimeType: String,
    val supportsQuality: Boolean
) {
    JPEG("JPEG", "jpg", "image/jpeg", true),
    PNG("PNG", "png", "image/png", false),
    TIFF("TIFF", "tiff", "image/tiff", false)
}

/** User-facing brand used for the export folder and exported file names. */
const val EXPORT_BRAND = "LeafStudio"

enum class ExportLocation(val displayName: String) {
    PICTURES_FOLDER("Pictures/$EXPORT_BRAND"),
    DOCUMENTS_FOLDER("Documents/$EXPORT_BRAND"),
    DOWNLOADS_FOLDER("Downloads/$EXPORT_BRAND"),
    CUSTOM("Custom Location")
}

enum class ExportMode(val displayName: String) {
    STITCHED_ONLY("Stitched Image Only"),
    FRAMES_ONLY("Individual Frames Only"),
    BOTH("Both Stitched and Frames")
}
