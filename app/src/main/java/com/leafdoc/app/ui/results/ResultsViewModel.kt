package com.leafdoc.app.ui.results

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.leafdoc.app.data.model.*
import com.leafdoc.app.data.repository.DiagnosisRepository
import com.leafdoc.app.data.repository.ImageRepository
import com.leafdoc.app.data.repository.LeafSessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * One saved capture and its diagnosis. Every run uses the same fixed model and prompt; running
 * again on the same image is how model repeatability is measured, and each run's record is saved.
 */
@HiltViewModel
class ResultsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val sessionRepository: LeafSessionRepository,
    private val imageRepository: ImageRepository,
    private val diagnosisRepository: DiagnosisRepository,
    preferencesManager: com.leafdoc.app.data.preferences.UserPreferencesManager
) : ViewModel() {

    val fieldLabels = preferencesManager.fieldLabels
        .stateIn(viewModelScope, SharingStarted.Lazily, com.leafdoc.app.data.preferences.FieldLabels.Defaults)

    private val sessionId: String = savedStateHandle.get<String>("sessionId") ?: ""

    val session: StateFlow<LeafSession?> = sessionRepository.getSessionByIdFlow(sessionId)
        .stateIn(viewModelScope, SharingStarted.Lazily, null)

    val segments = sessionRepository.getSegmentsBySession(sessionId)
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /** The stored diagnosis, re-read whenever the session row changes. */
    val diagnosis: StateFlow<DiagnosisDisplay?> = session
        .map { sess ->
            if (sess != null && sess.diagnosisStatus == DiagnosisStatus.COMPLETED) {
                diagnosisRepository.parseSavedDiagnosis(sess.diagnosisResult)
            } else null
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, null)

    /**
     * Mean color (ARGB) of the photo inside each marked area, in the order of
     * [DiagnosisDisplay.symptomRegions]. Measured from the image on the phone, not reported by the model.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val regionColors: StateFlow<List<Int>> = combine(diagnosis, segments) { d, segs -> d to segs.firstOrNull() }
        .mapLatest { (d, seg) ->
            if (d == null || seg == null || d.symptomRegions.isEmpty()) emptyList()
            else withContext(Dispatchers.IO) {
                val path = seg.imagePath.takeIf { p ->
                    p.lowercase().let { it.endsWith(".jpg") || it.endsWith(".jpeg") || it.endsWith(".png") }
                } ?: seg.thumbnailPath ?: seg.imagePath
                RegionColorSampler.meanColors(path, d.symptomRegions.map { it.box })
            }
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val _uiState = MutableStateFlow(ResultsUiState())
    val uiState: StateFlow<ResultsUiState> = _uiState.asStateFlow()

    val modelId: String get() = diagnosisRepository.modelId
    val isAiConfigured: Boolean get() = diagnosisRepository.isConfigured

    /** A BitmapFactory-decodable path for the capture (its JPEG proxy if the master isn't). */
    private fun imagePath(): String? = segments.value.firstOrNull()?.let { seg ->
        val p = seg.imagePath.lowercase()
        val ok = p.endsWith(".jpg") || p.endsWith(".jpeg") || p.endsWith(".png") || p.endsWith(".webp")
        if (ok) seg.imagePath else seg.thumbnailPath
    }

    fun analyze() {
        viewModelScope.launch {
            session.value ?: return@launch
            val path = imagePath() ?: run {
                _uiState.update { it.copy(error = "Image not available") }
                return@launch
            }
            _uiState.update { it.copy(isAnalyzing = true, error = null) }
            diagnosisRepository.analyzeLeaf(sessionId, path).fold(
                onSuccess = { result ->
                    _uiState.update { it.copy(
                        isAnalyzing = false,
                        message = "Diagnosis saved" + (result.recordFileName?.let { n -> " · $n" } ?: "")
                    )}
                },
                onFailure = { error ->
                    _uiState.update { it.copy(isAnalyzing = false, error = "Diagnosis failed: ${error.message}") }
                }
            )
        }
    }

    fun shareImage() {
        viewModelScope.launch {
            val path = imagePath() ?: return@launch
            try {
                _uiState.update { it.copy(shareUri = imageRepository.getImageUri(path)) }
            } catch (e: Exception) {
                _uiState.update { it.copy(error = "Failed to share: ${e.message}") }
            }
        }
    }

    fun deleteSession() {
        viewModelScope.launch {
            try {
                // Files before the row — avoids orphaning files if interrupted mid-delete.
                imageRepository.deleteSessionImages(sessionId)
                sessionRepository.deleteSession(sessionId)
                _uiState.update { it.copy(sessionDeleted = true) }
            } catch (e: Exception) {
                _uiState.update { it.copy(error = "Failed to delete: ${e.message}") }
            }
        }
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }
    fun clearError() = _uiState.update { it.copy(error = null) }
    fun clearShareUri() = _uiState.update { it.copy(shareUri = null) }
}

data class ResultsUiState(
    val isAnalyzing: Boolean = false,
    val shareUri: Uri? = null,
    val sessionDeleted: Boolean = false,
    val message: String? = null,
    val error: String? = null
)
