package com.leafdoc.app.data.repository

import androidx.room.withTransaction
import com.leafdoc.app.data.local.LeafDocDatabase
import com.leafdoc.app.data.local.LeafSegmentDao
import com.leafdoc.app.data.local.LeafSessionDao
import com.leafdoc.app.data.local.SessionWithCover
import com.leafdoc.app.data.model.DiagnosisStatus
import com.leafdoc.app.data.model.LeafSegment
import com.leafdoc.app.data.model.LeafSession
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LeafSessionRepository @Inject constructor(
    private val database: LeafDocDatabase,
    private val sessionDao: LeafSessionDao,
    private val segmentDao: LeafSegmentDao
) {
    // Session operations
    fun getAllSessions(): Flow<List<LeafSession>> = sessionDao.getAllSessions()

    fun getSessionByIdFlow(sessionId: String): Flow<LeafSession?> =
        sessionDao.getSessionByIdFlow(sessionId)

    suspend fun getSessionById(sessionId: String): LeafSession? =
        sessionDao.getSessionById(sessionId)

    suspend fun getActiveSession(): LeafSession? = sessionDao.getActiveSession()

    fun getCompletedSessions(): Flow<List<LeafSession>> = sessionDao.getCompletedSessions()

    fun getSessionsByDiagnosisStatus(status: DiagnosisStatus): Flow<List<LeafSession>> =
        sessionDao.getSessionsByDiagnosisStatus(status)

    fun getAllSessionsWithCover(): Flow<List<SessionWithCover>> =
        sessionDao.getAllSessionsWithCover()

    fun getCompletedSessionsWithCover(): Flow<List<SessionWithCover>> =
        sessionDao.getCompletedSessionsWithCover()

    fun getSessionsWithCoverByStatus(status: DiagnosisStatus): Flow<List<SessionWithCover>> =
        sessionDao.getSessionsWithCoverByStatus(status)

    suspend fun updateDiagnosisStatus(sessionId: String, status: DiagnosisStatus) {
        sessionDao.updateDiagnosisStatus(sessionId, status)
    }

    suspend fun resetInterruptedDiagnoses() = sessionDao.resetInterruptedDiagnoses()

    suspend fun createSession(
        farmerId: String = "",
        fieldId: String = "",
        treatment: String = "",
        leafNumber: Int = 1,
        latitude: Double? = null,
        longitude: Double? = null,
        altitude: Double? = null,
        locationAccuracy: Float? = null
    ): LeafSession {
        val session = LeafSession(
            farmerId = farmerId,
            fieldId = fieldId,
            treatment = treatment,
            leafNumber = leafNumber,
            latitude = latitude,
            longitude = longitude,
            altitude = altitude,
            locationAccuracy = locationAccuracy
        )
        sessionDao.insertSession(session)
        return session
    }

    suspend fun updateSession(session: LeafSession) {
        sessionDao.updateSession(session.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteSession(sessionId: String) {
        sessionDao.deleteSessionById(sessionId)
    }

    suspend fun completeSession(sessionId: String, stitchedImagePath: String) {
        sessionDao.completeSession(sessionId, stitchedImagePath)
    }

    /** Completes a session without stitching — keeps only the individual segments. */
    suspend fun completeSessionWithoutStitch(sessionId: String) {
        sessionDao.markComplete(sessionId)
    }

    suspend fun updateDiagnosis(
        sessionId: String,
        status: DiagnosisStatus,
        result: String? = null,
        confidence: Float? = null
    ) {
        sessionDao.updateDiagnosis(sessionId, status, result, confidence)
    }

    // Segment operations
    fun getSegmentsBySession(sessionId: String): Flow<List<LeafSegment>> =
        segmentDao.getSegmentsBySession(sessionId)

    suspend fun getSegmentsBySessionSync(sessionId: String): List<LeafSegment> =
        segmentDao.getSegmentsBySessionSync(sessionId)

    suspend fun getSegmentImagePaths(sessionId: String): List<String> =
        segmentDao.getSegmentImagePaths(sessionId)

    suspend fun getLastSegment(sessionId: String): LeafSegment? =
        segmentDao.getLastSegment(sessionId)

    suspend fun getSegmentCount(sessionId: String): Int =
        segmentDao.getSegmentCount(sessionId)

    suspend fun addSegment(
        sessionId: String,
        imagePath: String,
        thumbnailPath: String? = null,
        width: Int = 0,
        height: Int = 0,
        iso: Int? = null,
        shutterSpeed: Long? = null,
        aperture: Float? = null,
        focalLength: Float? = null,
        whiteBalance: Int? = null,
        exposureCompensation: Float? = null,
        focusDistance: Float? = null,
        overlapPercentage: Float = 0f,
        isMultiFrameSession: Boolean = true
    ): LeafSegment {
        // Index read, segment insert, and the denormalized count bump must be atomic —
        // process death between them permanently desyncs segmentCount (it's never recomputed).
        return database.withTransaction {
            val nextIndex = (segmentDao.getMaxSegmentIndex(sessionId) ?: -1) + 1

            // Generate frame label only for multi-frame sessions (user preference)
            val frameLabel = if (isMultiFrameSession) {
                "Frame ${nextIndex + 1}"
            } else {
                null
            }

            val segment = LeafSegment(
                sessionId = sessionId,
                segmentIndex = nextIndex,
                imagePath = imagePath,
                thumbnailPath = thumbnailPath,
                width = width,
                height = height,
                iso = iso,
                shutterSpeed = shutterSpeed,
                aperture = aperture,
                focalLength = focalLength,
                whiteBalance = whiteBalance,
                exposureCompensation = exposureCompensation,
                focusDistance = focusDistance,
                frameLabel = frameLabel,
                overlapPercentage = overlapPercentage
            )

            segmentDao.insertSegment(segment)
            sessionDao.incrementSegmentCount(sessionId)

            segment
        }
    }

    suspend fun updateSegment(segment: LeafSegment) {
        segmentDao.updateSegment(segment)
    }

    suspend fun deleteSegment(segmentId: String) {
        segmentDao.deleteSegmentById(segmentId)
    }

    suspend fun deleteAllSegments(sessionId: String) {
        segmentDao.deleteSegmentsBySession(sessionId)
    }

    // Statistics
    suspend fun getTotalSessionCount(): Int = sessionDao.getTotalSessionCount()

    suspend fun getAnalyzedSessionCount(): Int = sessionDao.getAnalyzedSessionCount()
}
