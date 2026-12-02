package com.leafdoc.app.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * One captured leaf image (a single-segment session) and its diagnosis.
 *
 * The location columns are kept so the database schema matches earlier versions, but the
 * evaluation build never collects location: they are always null.
 */
@Entity(tableName = "leaf_sessions")
data class LeafSession(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val farmerId: String = "",
    val fieldId: String = "",
    val treatment: String = "",
    val leafNumber: Int = 1,
    /** [ImagingMethod] name: how the image was taken (LeafDoc clamp or handheld). */
    val imagingMethod: String = ImagingMethod.LEAFDOC_CLAMP.name,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val latitude: Double? = null,
    val longitude: Double? = null,
    val altitude: Double? = null,
    val locationAccuracy: Float? = null,
    val segmentCount: Int = 0,
    val stitchedImagePath: String? = null,
    val notes: String = "",
    val diagnosisStatus: DiagnosisStatus = DiagnosisStatus.PENDING,
    val diagnosisResult: String? = null,
    val diagnosisConfidence: Float? = null,
    val isComplete: Boolean = false
)

enum class DiagnosisStatus {
    PENDING,
    UPLOADING,
    PROCESSING,
    COMPLETED,
    FAILED
}
