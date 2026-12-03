package com.leafdoc.app.ui.gallery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.leafdoc.app.data.local.SessionWithCover
import com.leafdoc.app.data.model.DiagnosisStatus
import com.leafdoc.app.data.model.LeafSession
import com.leafdoc.app.data.repository.ImageRepository
import com.leafdoc.app.data.repository.LeafSessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class GalleryViewModel @Inject constructor(
    private val sessionRepository: LeafSessionRepository,
    private val imageRepository: ImageRepository,
    private val batchDiagnoser: com.leafdoc.app.data.repository.BatchDiagnoser
) : ViewModel() {

    /** Batch "Diagnose all" progress (runs on the app scope, survives leaving the screen). */
    val batch = batchDiagnoser.state

    /** Runs still missing; null until counted. Shown in the confirm dialog. */
    private val _batchPending = MutableStateFlow<Int?>(null)
    val batchPending: StateFlow<Int?> = _batchPending.asStateFlow()

    fun countBatch() {
        _batchPending.value = null
        viewModelScope.launch { _batchPending.value = batchDiagnoser.pendingCount() }
    }

    fun startBatch() = batchDiagnoser.start()
    fun stopBatch() = batchDiagnoser.stop()
    fun clearBatchMessage() = batchDiagnoser.clearMessage()

    private val _filter = MutableStateFlow(GalleryFilter.ALL)
    val filter: StateFlow<GalleryFilter> = _filter.asStateFlow()

    /**
     * Sessions plus their cover image (stitched panorama, else first frame's proxy) from a single
     * observable Room query. Starts as [GalleryState.Loading] so the UI shows a skeleton rather
     * than flashing "No sessions yet" before the first DB emission.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<GalleryState> = _filter.flatMapLatest { filter ->
        when (filter) {
            GalleryFilter.ALL -> sessionRepository.getAllSessionsWithCover()
            GalleryFilter.COMPLETED -> sessionRepository.getCompletedSessionsWithCover()
            GalleryFilter.PENDING_DIAGNOSIS -> sessionRepository.getSessionsWithCoverByStatus(DiagnosisStatus.PENDING)
            GalleryFilter.DIAGNOSED -> sessionRepository.getSessionsWithCoverByStatus(DiagnosisStatus.COMPLETED)
        }
    }
        .map<List<SessionWithCover>, GalleryState> { GalleryState.Content(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GalleryState.Loading)

    private val currentSessions: List<LeafSession>
        get() = (state.value as? GalleryState.Content)?.items?.map { it.session }.orEmpty()

    private val _selectedSessions = MutableStateFlow<Set<String>>(emptySet())
    val selectedSessions: StateFlow<Set<String>> = _selectedSessions.asStateFlow()

    val isSelectionMode: StateFlow<Boolean> = _selectedSessions.map { it.isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _uiState = MutableStateFlow(GalleryUiState())
    val uiState: StateFlow<GalleryUiState> = _uiState.asStateFlow()

    fun setFilter(filter: GalleryFilter) {
        _filter.value = filter
    }

    fun toggleSessionSelection(sessionId: String) {
        _selectedSessions.update { selected ->
            if (sessionId in selected) {
                selected - sessionId
            } else {
                selected + sessionId
            }
        }
    }

    fun selectAll() {
        viewModelScope.launch {
            _selectedSessions.value = currentSessions.map { it.id }.toSet()
        }
    }

    fun clearSelection() {
        _selectedSessions.value = emptySet()
    }

    fun deleteSelectedSessions() {
        viewModelScope.launch {
            _uiState.update { it.copy(isDeleting = true) }

            try {
                _selectedSessions.value.forEach { sessionId ->
                    // Files before the row — avoids orphaning files if interrupted mid-delete.
                    imageRepository.deleteSessionImages(sessionId)
                    sessionRepository.deleteSession(sessionId)
                }
                _selectedSessions.value = emptySet()
                _uiState.update { it.copy(
                    isDeleting = false,
                    message = "Sessions deleted"
                )}
            } catch (e: Exception) {
                _uiState.update { it.copy(
                    isDeleting = false,
                    error = "Failed to delete: ${e.message}"
                )}
            }
        }
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            try {
                // Files before the row — avoids orphaning files if interrupted mid-delete.
                imageRepository.deleteSessionImages(sessionId)
                sessionRepository.deleteSession(sessionId)
                _uiState.update { it.copy(message = "Session deleted") }
            } catch (e: Exception) {
                _uiState.update { it.copy(error = "Failed to delete: ${e.message}") }
            }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }
}

sealed interface GalleryState {
    data object Loading : GalleryState
    data class Content(val items: List<SessionWithCover>) : GalleryState
}

data class GalleryUiState(
    val isDeleting: Boolean = false,
    val message: String? = null,
    val error: String? = null
)

enum class GalleryFilter(val displayName: String) {
    ALL("All"),
    COMPLETED("Completed"),
    PENDING_DIAGNOSIS("Pending"),
    DIAGNOSED("Diagnosed")
}
