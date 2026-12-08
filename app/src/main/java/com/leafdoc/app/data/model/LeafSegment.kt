package com.leafdoc.app.data.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * Represents a single captured segment of a leaf before stitching.
 */
@Entity(
    tableName = "leaf_segments",
    foreignKeys = [
        ForeignKey(
            entity = LeafSession::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId")]
)
data class LeafSegment(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val sessionId: String,
    val segmentIndex: Int,
    val imagePath: String,
    val thumbnailPath: String? = null,
    val capturedAt: Long = System.currentTimeMillis(),
    val width: Int = 0,
    val height: Int = 0,
    val iso: Int? = null,
    val shutterSpeed: Long? = null,  // in nanoseconds
    val aperture: Float? = null,
    val focalLength: Float? = null,
    val whiteBalance: Int? = null,
    val exposureCompensation: Float? = null,
    val focusDistance: Float? = null,
    val frameLabel: String? = null,  // e.g., "Frame 3" or null for single-frame sessions
    val overlapPercentage: Float = 0f,  // Calculated overlap with previous segment

    // LeafStudio transmittance calibration (schema v4). All null = not calibrated.
    /** Calibrated sRGB display JPEG (diffuser-white background), cropped to the lit window. */
    val calibratedImagePath: String? = null,
    /** PASS / WARN / FAIL / ERROR (see calibration.CalibrationStatus). */
    val calibrationStatus: String? = null,
    /** QC notes joined with "; ", as in leafcal's qc_report.csv. */
    val calibrationNotes: String? = null,
    /** Mean leaf transmittance per channel, linear (diffuser = 1.0). */
    val transmittanceR: Float? = null,
    val transmittanceG: Float? = null,
    val transmittanceB: Float? = null,
    /** Image scale of the original capture, from the 145 × 135 mm window. */
    val mmPerPx: Float? = null,
    val leafAreaMm2: Float? = null,
    /** The full QC record as JSON (leafcal qc_report.csv fields). */
    val calibrationQcJson: String? = null,
    /** Leaf length and width in mm: sides of the smallest rotated rectangle around the leaf (schema v5). */
    val leafLengthMm: Float? = null,
    val leafWidthMm: Float? = null
)
