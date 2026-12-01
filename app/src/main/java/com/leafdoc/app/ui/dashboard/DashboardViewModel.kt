package com.leafdoc.app.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.leafdoc.app.data.model.DiagnosisStatus
import com.leafdoc.app.data.model.LeafSession
import com.leafdoc.app.data.repository.DiagnosisRepository
import com.leafdoc.app.data.repository.ImageRepository
import com.leafdoc.app.data.repository.LeafSessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import java.util.Calendar
import javax.inject.Inject

/**
 * Aggregate overview of all captured sessions — derived entirely from data already in the
 * database. Starts as `null` (loading) so the UI never flashes a row of zeros.
 */
@HiltViewModel
class DashboardViewModel @Inject constructor(
    sessionRepository: LeafSessionRepository,
    private val imageRepository: ImageRepository,
    private val diagnosisRepository: DiagnosisRepository
) : ViewModel() {

    // Walking the storage tree is comparatively slow: do it once per screen visit, not on
    // every row change (a single AI analysis writes the sessions table several times).
    private val storageBytes = flow { emit(imageRepository.getStorageUsage().totalBytes) }
        .flowOn(Dispatchers.IO)

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    val stats: StateFlow<DashboardStats?> = combine(
        sessionRepository.getAllSessions()
            .debounce(250)
            .mapLatest { computeStats(it) }
            .flowOn(Dispatchers.Default),
        storageBytes
    ) { s, bytes -> s.copy(storageBytes = bytes) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun computeStats(sessions: List<LeafSession>): DashboardStats {
        val startOfToday = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        var healthy = 0
        var issues = 0
        sessions.filter { it.diagnosisStatus == DiagnosisStatus.COMPLETED }.forEach { s ->
            val d = diagnosisRepository.parseSavedDiagnosis(s.id, s.diagnosisResult)
            if (d != null) {
                if (d.isHealthy) healthy++ else issues++
            }
        }

        return DashboardStats(
            totalSessions = sessions.size,
            capturedToday = sessions.count { it.createdAt >= startOfToday },
            totalFrames = sessions.sumOf { it.segmentCount },
            diagnosed = sessions.count { it.diagnosisStatus == DiagnosisStatus.COMPLETED },
            pendingDiagnosis = sessions.count { it.diagnosisStatus == DiagnosisStatus.PENDING },
            failedDiagnosis = sessions.count { it.diagnosisStatus == DiagnosisStatus.FAILED },
            healthy = healthy,
            issues = issues,
            uniqueFields = sessions.map { it.fieldId }.filter { it.isNotBlank() }.distinct().size
        )
    }
}

data class DashboardStats(
    val totalSessions: Int = 0,
    val capturedToday: Int = 0,
    val totalFrames: Int = 0,
    val diagnosed: Int = 0,
    val pendingDiagnosis: Int = 0,
    val failedDiagnosis: Int = 0,
    val healthy: Int = 0,
    val issues: Int = 0,
    val uniqueFields: Int = 0,
    val storageBytes: Long = 0L
)
