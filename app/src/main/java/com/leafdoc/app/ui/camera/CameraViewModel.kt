package com.leafdoc.app.ui.camera

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.leafdoc.app.camera.CapturedImage
import com.leafdoc.app.data.model.*
import com.leafdoc.app.data.preferences.UserPreferencesManager
import com.leafdoc.app.data.repository.CaptureNaming
import com.leafdoc.app.data.repository.ImageRepository
import com.leafdoc.app.data.repository.LeafSessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/**
 * Single-frame capture: capture one image → review (Retake / Save) → the image is saved as a
 * one-image session, exported to the device gallery, and the camera is ready for the next leaf.
 *
 * The evaluation build captures JPEG only and collects no location.
 */
@HiltViewModel
class CameraViewModel @Inject constructor(
    private val sessionRepository: LeafSessionRepository,
    private val imageRepository: ImageRepository,
    private val preferencesManager: UserPreferencesManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(CameraUiState())
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private val _cameraSettings = MutableStateFlow(CameraSettings())
    val cameraSettings: StateFlow<CameraSettings> = _cameraSettings.asStateFlow()

    // ---- Capture details ----
    private val _farmerId = MutableStateFlow("")
    val farmerId: StateFlow<String> = _farmerId.asStateFlow()

    private val _fieldId = MutableStateFlow("")
    val fieldId: StateFlow<String> = _fieldId.asStateFlow()

    private val _treatment = MutableStateFlow("")
    val treatment: StateFlow<String> = _treatment.asStateFlow()

    private val _leafNumber = MutableStateFlow(1)
    val leafNumber: StateFlow<Int> = _leafNumber.asStateFlow()

    private val _imagingMethod = MutableStateFlow(ImagingMethod.LEAFDOC_CLAMP)
    val imagingMethod: StateFlow<ImagingMethod> = _imagingMethod.asStateFlow()

    // User-managed pick lists for capture metadata
    val farmerIdOptions: StateFlow<List<String>> = preferencesManager.farmerIdOptions
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val fieldIdOptions: StateFlow<List<String>> = preferencesManager.fieldIdOptions
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val treatmentOptions: StateFlow<List<String>> = preferencesManager.treatmentOptions
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val fieldLabels: StateFlow<com.leafdoc.app.data.preferences.FieldLabels> = preferencesManager.fieldLabels
        .stateIn(viewModelScope, SharingStarted.Eagerly, com.leafdoc.app.data.preferences.FieldLabels.Defaults)

    /** Whether to vibrate on capture (Settings → "Vibrate on capture"). */
    val vibrateOnCapture: StateFlow<Boolean> = preferencesManager.vibrateOnCapture
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    // The captured image awaiting Retake/Save review. The bitmap is kept ONLY for saving; the
    // review overlay renders [pendingReviewPath] via Coil, so recycling the bitmap on
    // retake/save can't crash composition.
    private val _pendingCapture = MutableStateFlow<CapturedImage?>(null)
    val pendingCapture: StateFlow<CapturedImage?> = _pendingCapture.asStateFlow()

    private val _pendingReviewPath = MutableStateFlow<String?>(null)
    val pendingReviewPath: StateFlow<String?> = _pendingReviewPath.asStateFlow()
    private var pendingTempPreview: File? = null

    private val exportSettings: StateFlow<ExportSettings> = preferencesManager.exportSettings
        .stateIn(viewModelScope, SharingStarted.Eagerly, ExportSettings())

    init {
        viewModelScope.launch {
            preferencesManager.cameraSettings.collect { _cameraSettings.value = it }
        }
        // Pre-fill the capture details from Settings → Default Farmer/Field ID.
        viewModelScope.launch {
            val farmer = preferencesManager.farmerId.first()
            val field = preferencesManager.fieldId.first()
            if (_farmerId.value.isEmpty()) _farmerId.value = farmer
            if (_fieldId.value.isEmpty()) _fieldId.value = field
        }
    }

    fun setFarmerId(value: String) { _farmerId.value = value }
    fun setFieldId(value: String) { _fieldId.value = value }
    fun setTreatment(value: String) { _treatment.value = value }
    fun setLeafNumber(value: Int) { _leafNumber.value = value.coerceAtLeast(1) }
    fun setImagingMethod(value: ImagingMethod) { _imagingMethod.value = value }

    /** Holds a freshly captured image for Retake/Save review. */
    fun onCaptured(image: CapturedImage) {
        // RAW is not offered in this build; drop any stray DNG temp file.
        image.dngFilePath?.let { File(it).delete() }
        _pendingCapture.value = image
        viewModelScope.launch {
            pendingTempPreview?.delete()
            pendingTempPreview = null
            val path = when {
                image.filePath != null -> image.filePath
                image.bitmap != null -> imageRepository.saveReviewPreview(image.bitmap)
                    .also { pendingTempPreview = File(it) }
                else -> null
            }
            _pendingReviewPath.value = path
        }
    }

    /** Discards the pending capture and returns to the live camera. */
    fun retake() {
        clearPendingReview()
    }

    private fun clearPendingReview() {
        pendingTempPreview?.delete()
        pendingTempPreview = null
        _pendingReviewPath.value = null
        _pendingCapture.value?.bitmap?.let { if (!it.isRecycled) it.recycle() }
        _pendingCapture.value = null
    }

    /** Saves the pending capture as a one-image session AND exports it to the gallery. */
    fun saveCapture() {
        viewModelScope.launch {
            val image = _pendingCapture.value ?: return@launch
            _uiState.update { it.copy(isProcessing = true, message = "Saving…") }
            try {
                val method = _imagingMethod.value
                val leaf = _leafNumber.value
                val session = sessionRepository.createSession(
                    farmerId = _farmerId.value,
                    fieldId = _fieldId.value,
                    treatment = _treatment.value,
                    leafNumber = leaf,
                    imagingMethod = method.name
                )

                val imagePath: String
                val thumbPath: String
                val w: Int
                val h: Int
                if (image.filePath != null) {
                    imagePath = imageRepository.saveSegmentFile(image.filePath, session.id, 0)
                    thumbPath = imagePath
                    w = image.width; h = image.height
                } else {
                    val bmp = image.bitmap ?: throw Exception("No image data")
                    imagePath = imageRepository.saveSegmentImage(bmp, session.id, 0, format = CaptureFormat.JPEG)
                    thumbPath = imageRepository.createThumbnailFromBitmap(bmp, session.id, 0)
                    w = bmp.width; h = bmp.height
                }

                sessionRepository.addSegment(
                    sessionId = session.id,
                    imagePath = imagePath,
                    thumbnailPath = thumbPath,
                    width = w,
                    height = h,
                    iso = image.iso,
                    shutterSpeed = image.shutterSpeed,
                    focusDistance = image.focusDistance,
                    whiteBalance = image.whiteBalance.temperature,
                    exposureCompensation = image.exposureCompensation,
                    isMultiFrameSession = false
                )
                sessionRepository.completeSessionWithoutStitch(session.id)

                // Export to Pictures/LeafDoc with a name that matches the diagnosis records.
                val settings = exportSettings.value.copy(format = ImageFormat.JPEG)
                imageRepository.exportImage(imagePath, settings, CaptureNaming.baseName(session, method) + ".jpg")

                clearPendingReview()
                _uiState.update { it.copy(
                    isProcessing = false,
                    lastSavedSessionId = session.id,
                    message = "Leaf $leaf (${method.displayName}) saved"
                )}
            } catch (e: Exception) {
                _uiState.update { it.copy(isProcessing = false, error = "Save failed: ${e.message}") }
            }
        }
    }

    fun updateCameraSettings(settings: CameraSettings) {
        viewModelScope.launch {
            _cameraSettings.value = settings
            preferencesManager.updateCameraSettings(settings)
        }
    }

    fun updateIso(iso: Int) = updateCameraSettings(_cameraSettings.value.copy(iso = iso))
    fun updateShutterSpeed(shutterSpeed: Long) = updateCameraSettings(_cameraSettings.value.copy(shutterSpeed = shutterSpeed))
    fun updateFocusDistance(distance: Float) =
        updateCameraSettings(_cameraSettings.value.copy(focusDistance = distance, focusMode = FocusMode.MANUAL))
    fun updateFocusMode(mode: FocusMode) = updateCameraSettings(_cameraSettings.value.copy(focusMode = mode))
    fun updateWhiteBalance(mode: WhiteBalanceMode) = updateCameraSettings(_cameraSettings.value.copy(whiteBalance = mode))
    fun updateExposureCompensation(ev: Float) = updateCameraSettings(_cameraSettings.value.copy(exposureCompensation = ev))
    fun updateFlashMode(mode: FlashMode) = updateCameraSettings(_cameraSettings.value.copy(flashMode = mode))

    fun reportCaptureError(message: String) {
        _uiState.update { it.copy(isProcessing = false, error = "Capture failed: $message") }
    }

    fun clearError() = _uiState.update { it.copy(error = null) }
    fun clearMessage() = _uiState.update { it.copy(message = null) }

    override fun onCleared() {
        clearPendingReview()
        super.onCleared()
    }
}

data class CameraUiState(
    val isProcessing: Boolean = false,
    /** The most recently saved capture, so the user can jump straight to its diagnosis. */
    val lastSavedSessionId: String? = null,
    val message: String? = null,
    val error: String? = null
)
