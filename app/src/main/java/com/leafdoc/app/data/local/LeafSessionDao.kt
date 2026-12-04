package com.leafdoc.app.data.local

import androidx.room.*
import com.leafdoc.app.data.model.DiagnosisStatus
import com.leafdoc.app.data.model.LeafSession
import kotlinx.coroutines.flow.Flow

private const val COVER_SQL =
    // A usable LeafStudio-calibrated image (PASS/WARN) is the cover; otherwise the raw frame.
    "COALESCE(s.stitchedImagePath, (SELECT COALESCE(" +
        "CASE WHEN g.calibrationStatus IN ('PASS', 'WARN') THEN g.calibratedImagePath END, " +
        "g.thumbnailPath, g.imagePath) " +
        "FROM leaf_segments g WHERE g.sessionId = s.id ORDER BY g.segmentIndex ASC LIMIT 1))"

/** Query projection (not an entity — no schema change). */
data class SessionWithCover(
    @Embedded val session: LeafSession,
    val coverPath: String?
)

@Dao
interface LeafSessionDao {
    @Query("SELECT * FROM leaf_sessions ORDER BY createdAt DESC")
    fun getAllSessions(): Flow<List<LeafSession>>

    @Query("SELECT * FROM leaf_sessions WHERE id = :sessionId")
    suspend fun getSessionById(sessionId: String): LeafSession?

    @Query("SELECT * FROM leaf_sessions WHERE id = :sessionId")
    fun getSessionByIdFlow(sessionId: String): Flow<LeafSession?>

    @Query("SELECT * FROM leaf_sessions WHERE farmerId = :farmerId ORDER BY createdAt DESC")
    fun getSessionsByFarmer(farmerId: String): Flow<List<LeafSession>>

    @Query("SELECT * FROM leaf_sessions WHERE diagnosisStatus = :status ORDER BY createdAt DESC")
    fun getSessionsByDiagnosisStatus(status: DiagnosisStatus): Flow<List<LeafSession>>

    @Query("SELECT * FROM leaf_sessions WHERE isComplete = 1 ORDER BY createdAt DESC")
    fun getCompletedSessions(): Flow<List<LeafSession>>

    @Query("SELECT * FROM leaf_sessions WHERE isComplete = 0 ORDER BY createdAt DESC LIMIT 1")
    suspend fun getActiveSession(): LeafSession?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: LeafSession)

    @Update
    suspend fun updateSession(session: LeafSession)

    @Delete
    suspend fun deleteSession(session: LeafSession)

    @Query("DELETE FROM leaf_sessions WHERE id = :sessionId")
    suspend fun deleteSessionById(sessionId: String)

    @Query("UPDATE leaf_sessions SET stitchedImagePath = :imagePath, isComplete = 1, updatedAt = :timestamp WHERE id = :sessionId")
    suspend fun completeSession(sessionId: String, imagePath: String, timestamp: Long = System.currentTimeMillis())

    /** Marks a session complete without a stitched image (frames-only session). */
    @Query("UPDATE leaf_sessions SET isComplete = 1, updatedAt = :timestamp WHERE id = :sessionId")
    suspend fun markComplete(sessionId: String, timestamp: Long = System.currentTimeMillis())

    @Query("UPDATE leaf_sessions SET diagnosisStatus = :status, diagnosisResult = :result, diagnosisConfidence = :confidence, updatedAt = :timestamp WHERE id = :sessionId")
    suspend fun updateDiagnosis(
        sessionId: String,
        status: DiagnosisStatus,
        result: String?,
        confidence: Float?,
        timestamp: Long = System.currentTimeMillis()
    )

    @Query("UPDATE leaf_sessions SET segmentCount = segmentCount + 1, updatedAt = :timestamp WHERE id = :sessionId")
    suspend fun incrementSegmentCount(sessionId: String, timestamp: Long = System.currentTimeMillis())

    /**
     * Updates only the status, leaving any earlier diagnosisResult intact — so a re-analysis
     * that fails never wipes a previous successful diagnosis.
     */
    @Query("UPDATE leaf_sessions SET diagnosisStatus = :status, updatedAt = :timestamp WHERE id = :sessionId")
    suspend fun updateDiagnosisStatus(
        sessionId: String,
        status: DiagnosisStatus,
        timestamp: Long = System.currentTimeMillis()
    )

    /**
     * Startup recovery: an analysis interrupted by process death leaves UPLOADING/PROCESSING
     * forever. Reset to COMPLETED when a previous result exists, otherwise to PENDING.
     */
    @Query(
        "UPDATE leaf_sessions SET diagnosisStatus = CASE WHEN diagnosisResult IS NULL " +
            "THEN 'PENDING' ELSE 'COMPLETED' END " +
            "WHERE diagnosisStatus IN ('UPLOADING', 'PROCESSING')"
    )
    suspend fun resetInterruptedDiagnoses()

    // ---- Gallery: sessions with their cover image in ONE observable query (no N+1) ----
    // Cover precedence matches the old per-session lookup: stitched panorama, else the first
    // frame's thumbnail (the JPEG proxy for TIFF/RAW), else the first frame's image.

    @Query("SELECT s.*, $COVER_SQL AS coverPath FROM leaf_sessions s ORDER BY s.createdAt DESC")
    fun getAllSessionsWithCover(): Flow<List<SessionWithCover>>

    @Query("SELECT s.*, $COVER_SQL AS coverPath FROM leaf_sessions s WHERE s.isComplete = 1 ORDER BY s.createdAt DESC")
    fun getCompletedSessionsWithCover(): Flow<List<SessionWithCover>>

    @Query("SELECT s.*, $COVER_SQL AS coverPath FROM leaf_sessions s WHERE s.diagnosisStatus = :status ORDER BY s.createdAt DESC")
    fun getSessionsWithCoverByStatus(status: DiagnosisStatus): Flow<List<SessionWithCover>>

    @Query("SELECT COUNT(*) FROM leaf_sessions")
    suspend fun getTotalSessionCount(): Int

    @Query("SELECT COUNT(*) FROM leaf_sessions WHERE diagnosisStatus = 'COMPLETED'")
    suspend fun getAnalyzedSessionCount(): Int
}
