package com.leafdoc.app.ui.camera

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.leafdoc.app.camera.CapturedImage
import com.leafdoc.app.camera.CameraState
import android.graphics.Rect as AndroidRect
import com.leafdoc.app.data.model.*
import com.leafdoc.app.data.preferences.UserPreferencesManager
import com.leafdoc.app.data.repository.ImageRepository
import com.leafdoc.app.data.repository.LeafSessionRepository
import com.leafdoc.app.stitching.MidribAligner
import com.leafdoc.app.stitching.SimpleStitcher
import com.leafdoc.app.stitching.StitchResult
import com.leafdoc.app.util.LocationData
import com.leafdoc.app.util.LocationManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class CameraViewModel @Inject constructor(
    private val sessionRepository: LeafSessionRepository,
    private val imageRepository: ImageRepository,
    private val preferencesManager: UserPreferencesManager,
    private val locationManager: LocationManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(CameraUiState())
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private val _cameraSettings = MutableStateFlow(CameraSettings())
    val cameraSettings: StateFlow<CameraSettings> = _cameraSettings.asStateFlow()

    private val _capturedSegments = MutableStateFlow<List<CapturedSegmentInfo>>(emptyList())
    val capturedSegments: StateFlow<List<CapturedSegmentInfo>> = _capturedSegments.asStateFlow()

    private val _cropRect = MutableStateFlow(CropRect())
    val cropRect: StateFlow<CropRect> = _cropRect.asStateFlow()

    private val simpleStitcher = SimpleStitcher()
    private val midribAligner = MidribAligner()

    private var currentSession: LeafSession? = null
    private var currentLocation: LocationData? = null

    // Manual alignment state
    private val _showManualAlignment = MutableStateFlow(false)
    val showManualAlignment: StateFlow<Boolean> = _showManualAlignment.asStateFlow()

    // Decoded full-res images used ONLY for offset detection / preview / stitching. Never rendered
    // by the UI — the alignment screen renders [alignmentPaths] via Coil — so recycling these in
    // clearAlignmentBitmaps() can't race composition.
    private var alignmentBitmaps: List<Bitmap> = emptyList()

    // Display paths the alignment screen renders (kept index-aligned with alignmentBitmaps).
    private val _alignmentPaths = MutableStateFlow<List<String>>(emptyList())
    val alignmentPaths: StateFlow<List<String>> = _alignmentPaths.asStateFlow()

    val overlapPercentage: StateFlow<Int> = preferencesManager.overlapGuidePercentage
        .stateIn(viewModelScope, SharingStarted.Eagerly, 10)

    val defaultFarmerId: StateFlow<String> = preferencesManager.farmerId
        .stateIn(viewModelScope, SharingStarted.Eagerly, "")

    val defaultFieldId: StateFlow<String> = preferencesManager.fieldId
        .stateIn(viewModelScope, SharingStarted.Eagerly, "")

    // Midrib alignment settings
    val midribAlignmentEnabled: StateFlow<Boolean> = preferencesManager.midribAlignmentEnabled
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val midribSearchTolerance: StateFlow<Int> = preferencesManager.midribSearchTolerance
        .stateIn(viewModelScope, SharingStarted.Eagerly, 50)

    val midribGuideEnabled: StateFlow<Boolean> = preferencesManager.midribGuideEnabled
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _midribGuidePosition = MutableStateFlow(0.5f)
    val midribGuidePosition: StateFlow<Float> = _midribGuidePosition.asStateFlow()

    private val _midribGuideThickness = MutableStateFlow(0.05f)
    val midribGuideThickness: StateFlow<Float> = _midribGuideThickness.asStateFlow()

    private val _midribGuideLocked = MutableStateFlow(false)
    val midribGuideLocked: StateFlow<Boolean> = _midribGuideLocked.asStateFlow()

    private val _cropRectLocked = MutableStateFlow(false)
    val cropRectLocked: StateFlow<Boolean> = _cropRectLocked.asStateFlow()

    private val _cropRectEnabled = MutableStateFlow(true)
    val cropRectEnabled: StateFlow<Boolean> = _cropRectEnabled.asStateFlow()

    // ---- Simple (fast field) capture mode ----
    // Single-image ("Simple") capture is the camera's home state: the shutter is live as soon as
    // the camera opens. Multi-frame sessions are chosen with the mode switch above the shutter
    // and start on the first capture (no start dialog).
    private val _simpleMode = MutableStateFlow(true)
    val simpleMode: StateFlow<Boolean> = _simpleMode.asStateFlow()

    private val _simpleFarmerId = MutableStateFlow("")
    val simpleFarmerId: StateFlow<String> = _simpleFarmerId.asStateFlow()

    private val _simpleFieldId = MutableStateFlow("")
    val simpleFieldId: StateFlow<String> = _simpleFieldId.asStateFlow()

    private val _simpleTreatment = MutableStateFlow("")
    val simpleTreatment: StateFlow<String> = _simpleTreatment.asStateFlow()

    private val _simpleLeafNumber = MutableStateFlow(1)
    val simpleLeafNumber: StateFlow<Int> = _simpleLeafNumber.asStateFlow()

    // User-managed pick lists for capture metadata
    val farmerIdOptions: StateFlow<List<String>> = preferencesManager.farmerIdOptions
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val fieldIdOptions: StateFlow<List<String>> = preferencesManager.fieldIdOptions
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val treatmentOptions: StateFlow<List<String>> = preferencesManager.treatmentOptions
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // The captured image awaiting Retake/Export review in Simple mode. The bitmap is kept ONLY
    // for export; the review overlay renders [pendingReviewPath] via Coil instead of the live
    // bitmap, so recycling it on retake/export can't crash composition.
    private val _pendingCapture = MutableStateFlow<CapturedImage?>(null)
    val pendingCapture: StateFlow<CapturedImage?> = _pendingCapture.asStateFlow()

    // File path the review overlay renders (the on-disk capture, or a temp preview written from
    // an in-memory standard capture). Cleaned up on retake/export/mode-exit.
    private val _pendingReviewPath = MutableStateFlow<String?>(null)
    val pendingReviewPath: StateFlow<String?> = _pendingReviewPath.asStateFlow()
    private var pendingTempPreview: java.io.File? = null

    private val exportSettings: StateFlow<ExportSettings> = preferencesManager.exportSettings
        .stateIn(viewModelScope, SharingStarted.Eagerly, ExportSettings())

    // Preview dimensions for accurate crop mapping
    private var previewWidth: Int = 0
    private var previewHeight: Int = 0

    init {
        loadSettings()
        observeLocation()
        loadMidribSettings()
        // Pre-fill the capture details from Settings → Default Farmer/Field ID.
        viewModelScope.launch {
            val farmer = preferencesManager.farmerId.first()
            val field = preferencesManager.fieldId.first()
            if (_simpleFarmerId.value.isEmpty()) _simpleFarmerId.value = farmer
            if (_simpleFieldId.value.isEmpty()) _simpleFieldId.value = field
        }
    }

    /**
     * Switches between single-image and multi-frame capture. Ignored while a multi-frame
     * session is in progress (finish or discard it first).
     */
    fun setSingleMode(single: Boolean) {
        if (_uiState.value.sessionActive) return
        if (!single) clearPendingReview()
        _simpleMode.value = single
    }

    /**
     * Makes sure a multi-frame session exists before a capture is saved into it, creating one
     * from the current capture details if needed. Returns false if it couldn't be created.
     */
    suspend fun ensureSessionStarted(): Boolean {
        if (currentSession != null && _uiState.value.sessionActive) return true
        return createSessionNow(
            _simpleFarmerId.value, _simpleFieldId.value, _simpleTreatment.value, _simpleLeafNumber.value
        )
    }

    private fun loadSettings() {
        viewModelScope.launch {
            preferencesManager.cameraSettings.collect { settings ->
                _cameraSettings.value = settings
            }
        }
    }

    private fun loadMidribSettings() {
        viewModelScope.launch {
            preferencesManager.midribGuidePosition.collect { position ->
                _midribGuidePosition.value = position
            }
        }
        viewModelScope.launch {
            preferencesManager.midribGuideThickness.collect { thickness ->
                _midribGuideThickness.value = thickness
            }
        }
        viewModelScope.launch {
            preferencesManager.midribGuideLocked.collect { locked ->
                _midribGuideLocked.value = locked
            }
        }
        viewModelScope.launch {
            preferencesManager.cropRectLocked.collect { locked ->
                _cropRectLocked.value = locked
            }
        }
        viewModelScope.launch {
            preferencesManager.cropRectEnabled.collect { enabled ->
                _cropRectEnabled.value = enabled
            }
        }
    }

    private fun observeLocation() = refreshLocation()

    /**
     * (Re)fetch the GPS fix. Called at startup and again once location permission is granted —
     * on first launch the startup call runs before the user has answered the permission prompt.
     */
    fun refreshLocation() {
        viewModelScope.launch {
            try {
                locationManager.getCurrentLocation()?.let { currentLocation = it }
            } catch (e: Exception) {
                // Location not available
            }
        }
    }

    /** Make a last attempt at a GPS fix before a session/capture is saved without one. */
    private suspend fun ensureLocation() {
        if (currentLocation != null) return
        try {
            withTimeoutOrNull(3_000) { locationManager.getCurrentLocation() }?.let { currentLocation = it }
        } catch (e: Exception) {
            // Location not available
        }
    }

    /** Whether to vibrate on capture (Settings → "Vibrate on capture"). */
    val vibrateOnCapture: StateFlow<Boolean> = preferencesManager.vibrateOnCapture
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    fun startNewSession(farmerId: String = "", fieldId: String = "", treatment: String = "", leafNumber: Int = 1) {
        viewModelScope.launch { createSessionNow(farmerId, fieldId, treatment, leafNumber) }
    }

    private suspend fun createSessionNow(farmerId: String, fieldId: String, treatment: String, leafNumber: Int): Boolean {
        run {
            ensureLocation()
            try {
                currentSession = sessionRepository.createSession(
                    farmerId = farmerId,
                    fieldId = fieldId,
                    treatment = treatment,
                    leafNumber = leafNumber,
                    latitude = currentLocation?.latitude,
                    longitude = currentLocation?.longitude,
                    altitude = currentLocation?.altitude,
                    locationAccuracy = currentLocation?.accuracy
                )
                _capturedSegments.value = emptyList()

                _uiState.update { it.copy(
                    sessionActive = true,
                    sessionId = currentSession?.id,
                    segmentCount = 0
                )}
                return true
            } catch (e: Exception) {
                _uiState.update { it.copy(
                    error = "Failed to start session: ${e.message}"
                )}
                return false
            }
        }
    }

    fun onImageCaptured(capturedImage: CapturedImage) {
        viewModelScope.launch {
            val session = currentSession ?: run {
                _uiState.update { it.copy(error = "No active session") }
                return@launch
            }

            _uiState.update { it.copy(isProcessing = true, message = "Saving segment...") }

            var imagePath: String? = null
            var thumbnailPath: String? = null
            var croppedBitmap: Bitmap? = null

            try {
                val segmentIndex = _capturedSegments.value.size
                val segWidth: Int
                val segHeight: Int

                if (capturedImage.filePath != null) {
                    // High-res (full-sensor) capture: the JPEG is already on disk. Move it in
                    // as-is — no decode, no re-encode. Crop is NOT applied at max resolution
                    // (we keep the full-frame max-res image); use a standard size to crop.
                    imagePath = imageRepository.saveSegmentFile(
                        srcPath = capturedImage.filePath,
                        sessionId = session.id,
                        segmentIndex = segmentIndex
                    )
                    // Coil downsamples the full JPEG and honors EXIF orientation, so we reuse it
                    // as its own thumbnail rather than re-encoding a (sideways) thumbnail.
                    thumbnailPath = imagePath
                    segWidth = capturedImage.width
                    segHeight = capturedImage.height

                    // RAW master: save the .dng to the shared gallery for off-device use.
                    capturedImage.dngFilePath?.let { dngPath ->
                        val ts = System.currentTimeMillis()
                        val parts = mutableListOf("LeafDoc")
                        if (session.farmerId.isNotEmpty()) parts.add(session.farmerId.take(20))
                        if (session.fieldId.isNotEmpty()) parts.add(session.fieldId.take(20))
                        parts.add("Leaf${session.leafNumber}")
                        parts.add("seg${segmentIndex + 1}")
                        parts.add(ts.toString())
                        imageRepository.saveRawToGallery(dngPath, "${parts.joinToString("_")}.dng")
                    }
                } else {
                    val sourceBitmap = capturedImage.bitmap
                        ?: throw Exception("Captured image has no bitmap")

                    // Crop the captured image according to the crop rectangle (if enabled).
                    // Full-size bitmap work runs off the main thread so the shutter never hitches.
                    val cropEnabled = _cropRectEnabled.value
                    val rect = _cropRect.value
                    croppedBitmap = withContext(Dispatchers.Default) {
                        if (cropEnabled) {
                            cropBitmap(sourceBitmap, rect)
                        } else {
                            sourceBitmap.copy(sourceBitmap.config ?: Bitmap.Config.ARGB_8888, false)
                        }
                    }

                    // Save in the user-selected capture format
                    val captureFormat = _cameraSettings.value.captureFormat
                    imagePath = imageRepository.saveSegmentImage(
                        bitmap = croppedBitmap,
                        sessionId = session.id,
                        segmentIndex = segmentIndex,
                        format = captureFormat
                    )

                    // Displayable JPEG thumbnail straight from the bitmap so PNG/TIFF segments
                    // (which Coil can't render) still show in the gallery and results.
                    thumbnailPath = imageRepository.createThumbnailFromBitmap(
                        bitmap = croppedBitmap,
                        sessionId = session.id,
                        segmentIndex = segmentIndex
                    )
                    segWidth = croppedBitmap.width
                    segHeight = croppedBitmap.height
                }

                // Use fixed overlap percentage from settings (no auto-calculation)
                val overlap = overlapPercentage.value / 100f

                // Determine if this is a multi-frame session (more than 1 segment expected)
                // User typically captures multiple frames, so default to true
                val isMultiFrame = _capturedSegments.value.size > 0 || segmentIndex > 0

                // Add segment to database
                val segment = sessionRepository.addSegment(
                    sessionId = session.id,
                    imagePath = imagePath,
                    thumbnailPath = thumbnailPath,
                    width = segWidth,
                    height = segHeight,
                    iso = capturedImage.iso,
                    shutterSpeed = capturedImage.shutterSpeed,
                    focusDistance = capturedImage.focusDistance,
                    whiteBalance = capturedImage.whiteBalance.temperature,
                    exposureCompensation = capturedImage.exposureCompensation,
                    overlapPercentage = overlap,
                    isMultiFrameSession = isMultiFrame
                )

                // Update captured segments list
                val segmentInfo = CapturedSegmentInfo(
                    id = segment.id,
                    index = segmentIndex,
                    imagePath = imagePath,
                    thumbnailPath = thumbnailPath,
                    timestamp = capturedImage.timestamp
                )
                _capturedSegments.update { it + segmentInfo }

                _uiState.update { it.copy(
                    isProcessing = false,
                    segmentCount = _capturedSegments.value.size,
                    message = "Segment ${segmentIndex + 1} saved. Slide leaf and capture next.",
                    lastCapturedThumbnail = thumbnailPath
                )}

            } catch (e: Exception) {
                // Clean up orphaned files on failure
                imagePath?.let { path ->
                    try { imageRepository.deleteImage(path) } catch (_: Exception) {}
                }
                thumbnailPath?.let { path ->
                    try { imageRepository.deleteImage(path) } catch (_: Exception) {}
                }

                _uiState.update { it.copy(
                    isProcessing = false,
                    error = "Failed to save segment: ${e.message}"
                )}
            } finally {
                croppedBitmap?.recycle()
                // Recycle the original full-resolution capture once consumed (it is distinct from
                // croppedBitmap, which is a crop/copy) to avoid leaking large bitmaps across captures.
                capturedImage.bitmap?.let { if (!it.isRecycled) it.recycle() }
            }
        }
    }

    /**
     * Crops a bitmap according to the given crop rectangle.
     *
     * The crop rectangle is defined as fractions (0-1) of the whole PreviewView. The preview
     * uses FIT_CENTER scaling: the entire captured image is visible, centered, with letterbox
     * bars on one axis. So we:
     * 1. Work out the band of the view the image occupies (and the bar size on each side)
     * 2. Map each crop edge from view-fraction to image-fraction by removing that offset/scale
     *
     * This depends on the PreviewView staying FIT_CENTER and on the crop overlay having the
     * same bounds as the preview — don't pad/inset either one.
     */
    private fun cropBitmap(source: Bitmap, cropRect: CropRect): Bitmap {
        val imageWidth = source.width.toFloat()
        val imageHeight = source.height.toFloat()
        val imageAspect = imageWidth / imageHeight

        val viewAspect = if (previewWidth > 0 && previewHeight > 0) {
            previewWidth.toFloat() / previewHeight.toFloat()
        } else {
            imageAspect // Fallback: assume no letterboxing
        }

        // With FIT_CENTER the WHOLE image is shown, centered, with letterbox bars. The crop
        // rect fractions are relative to the full PreviewView (including bars), so map each
        // axis from view-fraction → image-fraction by removing the bar offset/scale.
        val (leftF, rightF, topF, bottomF) = if (imageAspect > viewAspect) {
            // Bars on top/bottom: image fills width, occupies a centered vertical band.
            val bandFrac = viewAspect / imageAspect          // fraction of view height covered by image
            val barFrac = (1f - bandFrac) / 2f
            CropFractions(
                left = cropRect.left,
                right = cropRect.right,
                top = ((cropRect.top - barFrac) / bandFrac),
                bottom = ((cropRect.bottom - barFrac) / bandFrac)
            )
        } else {
            // Bars on left/right: image fills height, occupies a centered horizontal band.
            val bandFrac = imageAspect / viewAspect          // fraction of view width covered by image
            val barFrac = (1f - bandFrac) / 2f
            CropFractions(
                left = ((cropRect.left - barFrac) / bandFrac),
                right = ((cropRect.right - barFrac) / bandFrac),
                top = cropRect.top,
                bottom = cropRect.bottom
            )
        }

        val left = (leftF.coerceIn(0f, 1f) * imageWidth).toInt().coerceIn(0, source.width - 1)
        val top = (topF.coerceIn(0f, 1f) * imageHeight).toInt().coerceIn(0, source.height - 1)
        val right = (rightF.coerceIn(0f, 1f) * imageWidth).toInt().coerceIn(left + 1, source.width)
        val bottom = (bottomF.coerceIn(0f, 1f) * imageHeight).toInt().coerceIn(top + 1, source.height)

        return Bitmap.createBitmap(source, left, top, right - left, bottom - top)
    }

    private data class CropFractions(
        val left: Float,
        val right: Float,
        val top: Float,
        val bottom: Float
    )

    /**
     * Called when user taps "Finish Session".
     * If multiple segments: loads images and shows manual alignment screen.
     * If single segment: directly completes the session (no alignment needed).
     */
    fun finishSession() {
        viewModelScope.launch {
            val session = currentSession ?: return@launch
            val segments = _capturedSegments.value

            if (segments.isEmpty()) {
                _uiState.update { it.copy(error = "No segments captured") }
                return@launch
            }

            // Skip alignment screen if only one segment
            if (segments.size == 1) {
                finishWithSingleSegment(session, segments.first())
                return@launch
            }

            _uiState.update { it.copy(
                isProcessing = true,
                message = "Loading images for alignment..."
            )}

            try {
                // Load each segment's full-res bitmap for stitching, keeping its display path
                // index-aligned (drop any segment whose bitmap fails to decode so counts match).
                val loaded = segments.mapNotNull { segment ->
                    imageRepository.loadBitmap(segment.imagePath)?.let { bmp ->
                        bmp to (segment.thumbnailPath ?: segment.imagePath)
                    }
                }

                if (loaded.isEmpty()) {
                    throw Exception("Failed to load segment images")
                }

                // Bitmaps stay internal for stitching; paths drive the UI.
                alignmentBitmaps = loaded.map { it.first }
                _alignmentPaths.value = loaded.map { it.second }

                _uiState.update { it.copy(
                    isProcessing = false,
                    message = null
                )}

                // Show manual alignment screen
                _showManualAlignment.value = true

            } catch (e: Exception) {
                _uiState.update { it.copy(
                    isProcessing = false,
                    error = "Failed to load images: ${e.message}"
                )}
            }
        }
    }

    /**
     * Completes the session keeping only the individual full-resolution segments,
     * without stitching them into a panorama. This is the default "Save frames" path —
     * stitching becomes an optional step the user can run later from the results screen.
     */
    fun finishSessionFramesOnly() {
        viewModelScope.launch {
            val session = currentSession ?: return@launch
            val segments = _capturedSegments.value

            if (segments.isEmpty()) {
                _uiState.update { it.copy(error = "No segments captured") }
                return@launch
            }

            _uiState.update { it.copy(isProcessing = true, message = "Saving frames...") }

            try {
                sessionRepository.completeSessionWithoutStitch(session.id)

                _uiState.update { it.copy(
                    isProcessing = false,
                    sessionActive = false,
                    sessionComplete = true,
                    stitchedImagePath = null,
                    message = "${segments.size} frame${if (segments.size != 1) "s" else ""} saved!"
                )}
            } catch (e: Exception) {
                _uiState.update { it.copy(
                    isProcessing = false,
                    error = "Failed to save frames: ${e.message}"
                )}
            }
        }
    }

    // ==================== Simple (fast field) Mode ====================

    /** Enters Simple mode: one image per leaf, edit metadata inline, review, export, repeat. */
    fun startSimpleMode(farmerId: String, fieldId: String, treatment: String, leafNumber: Int) {
        _simpleFarmerId.value = farmerId
        _simpleFieldId.value = fieldId
        _simpleTreatment.value = treatment
        _simpleLeafNumber.value = leafNumber.coerceAtLeast(1)
        clearPendingReview()
        _simpleMode.value = true
        _uiState.update { it.copy(message = "Simple mode — set details, then capture") }
    }

    fun setSimpleFarmerId(value: String) { _simpleFarmerId.value = value }
    fun setSimpleFieldId(value: String) { _simpleFieldId.value = value }
    fun setSimpleTreatment(value: String) { _simpleTreatment.value = value }
    fun setSimpleLeafNumber(value: Int) { _simpleLeafNumber.value = value.coerceAtLeast(1) }

    /** Holds a freshly captured image for Retake/Export review. */
    fun onSimpleCaptured(image: CapturedImage) {
        _pendingCapture.value = image
        viewModelScope.launch {
            // Resolve a file path for the review overlay: the on-disk capture if we have one,
            // otherwise a temp preview written from the in-memory bitmap.
            pendingTempPreview?.delete()
            pendingTempPreview = null
            val path = when {
                image.filePath != null -> image.filePath
                image.bitmap != null -> imageRepository.saveReviewPreview(image.bitmap)
                    .also { pendingTempPreview = java.io.File(it) }
                else -> null
            }
            _pendingReviewPath.value = path
        }
    }

    /** Discards the pending capture and returns to the live camera. */
    fun retakeSimple() {
        clearPendingReview()
    }

    /** Releases the pending capture's bitmap + temp preview and resets review state. */
    private fun clearPendingReview() {
        pendingTempPreview?.delete()
        pendingTempPreview = null
        _pendingReviewPath.value = null
        // Safe to recycle: the overlay renders the file path above, never this bitmap.
        _pendingCapture.value?.bitmap?.let { if (!it.isRecycled) it.recycle() }
        _pendingCapture.value = null
    }

    /** Commits the pending capture: saves a single-image session AND exports it to Photos. */
    fun exportSimpleCapture() {
        viewModelScope.launch {
            val image = _pendingCapture.value ?: return@launch
            _uiState.update { it.copy(isProcessing = true, message = "Saving & exporting...") }
            ensureLocation()
            try {
                val farmerId = _simpleFarmerId.value
                val fieldId = _simpleFieldId.value
                val treatment = _simpleTreatment.value
                val leaf = _simpleLeafNumber.value

                // 1. Single-image session (kept in the app gallery)
                val session = sessionRepository.createSession(
                    farmerId = farmerId,
                    fieldId = fieldId,
                    treatment = treatment,
                    leafNumber = leaf,
                    latitude = currentLocation?.latitude,
                    longitude = currentLocation?.longitude,
                    altitude = currentLocation?.altitude,
                    locationAccuracy = currentLocation?.accuracy
                )

                // 2. Save the image as the session's single segment
                val imagePath: String
                val thumbPath: String
                val w: Int
                val h: Int
                if (image.filePath != null) {
                    imagePath = imageRepository.saveSegmentFile(image.filePath, session.id, 0)
                    thumbPath = imagePath
                    w = image.width; h = image.height
                    image.dngFilePath?.let { dng ->
                        imageRepository.saveRawToGallery(dng, simpleFileName(farmerId, fieldId, treatment, leaf, "dng"))
                    }
                } else {
                    val bmp = image.bitmap ?: throw Exception("No image data")
                    val format = _cameraSettings.value.captureFormat
                    imagePath = imageRepository.saveSegmentImage(bmp, session.id, 0, format = format)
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

                // 3. Export the image to Photos
                val settings = exportSettings.value
                imageRepository.exportImage(
                    imagePath,
                    settings,
                    simpleFileName(farmerId, fieldId, treatment, leaf, settings.format.extension)
                )

                // 4. Clear pending (recycles the bitmap + deletes the temp preview), ready for next leaf
                clearPendingReview()

                _uiState.update { it.copy(
                    isProcessing = false,
                    message = "Leaf $leaf saved & exported. Set details for the next."
                )}
            } catch (e: Exception) {
                _uiState.update { it.copy(isProcessing = false, error = "Export failed: ${e.message}") }
            }
        }
    }

    /** Exits Simple mode entirely. */
    fun exitSimpleMode() {
        retakeSimple()
        _simpleMode.value = false
        _uiState.update { it.copy(message = null) }
    }

    private fun simpleFileName(farmer: String, field: String, treatment: String, leaf: Int, ext: String): String {
        val parts = mutableListOf("LeafDoc")
        if (farmer.isNotEmpty()) parts.add(farmer.take(20))
        if (field.isNotEmpty()) parts.add(field.take(20))
        if (treatment.isNotEmpty()) parts.add(treatment.take(20))
        parts.add("Leaf$leaf")
        parts.add(System.currentTimeMillis().toString())
        return "${parts.joinToString("_")}.$ext"
    }

    /**
     * Completes session with a single segment (no stitching/alignment needed).
     */
    private suspend fun finishWithSingleSegment(session: LeafSession, segment: CapturedSegmentInfo) {
        _uiState.update { it.copy(
            isProcessing = true,
            isStitching = true,
            message = "Saving image..."
        )}

        try {
            // Clear frame labels for single-segment sessions (user preference)
            clearFrameLabelsForSingleSegment(session.id)

            // Load the single segment
            val bitmap = imageRepository.loadBitmap(segment.imagePath)
                ?: throw Exception("Failed to load segment image")

            // Save as stitched image (even though it's just one segment)
            val stitchedPath = imageRepository.saveStitchedImage(
                bitmap = bitmap,
                sessionId = session.id
            )

            bitmap.recycle()

            // Complete session
            sessionRepository.completeSession(session.id, stitchedPath)

            _uiState.update { it.copy(
                isProcessing = false,
                isStitching = false,
                sessionActive = false,
                sessionComplete = true,
                stitchedImagePath = stitchedPath,
                message = "Leaf image saved successfully!"
            )}
        } catch (e: Exception) {
            _uiState.update { it.copy(
                isProcessing = false,
                isStitching = false,
                error = "Failed to save image: ${e.message}"
            )}
        }
    }

    /**
     * Clears frame labels for single-segment sessions (user preference).
     */
    private suspend fun clearFrameLabelsForSingleSegment(sessionId: String) {
        val segments = sessionRepository.getSegmentsBySessionSync(sessionId)
        if (segments.size == 1) {
            // Update the single segment to have null frameLabel
            sessionRepository.updateSegment(segments[0].copy(frameLabel = null))
        }
    }

    /**
     * Gets auto-detected Y offsets using midrib alignment.
     * Called from alignment screen when user taps "Auto Align".
     */
    suspend fun getAutoAlignOffsets(): List<Int> {
        val bitmaps = alignmentBitmaps
        if (bitmaps.isEmpty()) return emptyList()

        val searchTolerance = midribSearchTolerance.value / 100f
        return midribAligner.detectOffsets(bitmaps, searchTolerance)
    }

    /**
     * Generates a preview bitmap with the given manual offsets.
     * Called from alignment screen for live preview updates.
     */
    suspend fun generatePreview(offsets: List<Int>): Bitmap? {
        val bitmaps = alignmentBitmaps
        if (bitmaps.isEmpty()) return null

        val overlapPercent = overlapPercentage.value / 100f
        return simpleStitcher.createPreview(
            images = bitmaps,
            offsets = offsets,
            overlapPercent = overlapPercent,
            scale = 0.3f
        )
    }

    /**
     * Called when user confirms alignment with their manual offsets.
     * Performs final stitching and completes the session.
     */
    fun confirmAlignment(offsets: List<Int>) {
        viewModelScope.launch {
            val session = currentSession ?: return@launch
            val bitmaps = alignmentBitmaps

            if (bitmaps.isEmpty()) {
                _uiState.update { it.copy(error = "No images to stitch") }
                return@launch
            }

            // Hide alignment screen
            _showManualAlignment.value = false

            _uiState.update { it.copy(
                isProcessing = true,
                isStitching = true,
                message = "Stitching ${bitmaps.size} segments..."
            )}

            try {
                // Stitch images with manual offsets
                val overlapPercent = overlapPercentage.value / 100f
                val stitchResult = simpleStitcher.stitchImages(
                    images = bitmaps,
                    overlapPercent = overlapPercent,
                    alignMidrib = false, // Manual offsets override auto-alignment
                    manualOffsets = offsets
                )

                // Clear alignment bitmaps (recycle them)
                clearAlignmentBitmaps()

                when (stitchResult) {
                    is StitchResult.Success -> {
                        // Save stitched image
                        val stitchedPath = imageRepository.saveStitchedImage(
                            bitmap = stitchResult.bitmap,
                            sessionId = session.id
                        )

                        // Complete session
                        sessionRepository.completeSession(session.id, stitchedPath)

                        _uiState.update { it.copy(
                            isProcessing = false,
                            isStitching = false,
                            sessionActive = false,
                            sessionComplete = true,
                            stitchedImagePath = stitchedPath,
                            message = "Leaf image created successfully!"
                        )}

                        stitchResult.bitmap.recycle()
                    }
                    is StitchResult.Error -> {
                        _uiState.update { it.copy(
                            isProcessing = false,
                            isStitching = false,
                            error = "Stitching failed: ${stitchResult.message}"
                        )}
                    }
                    is StitchResult.Progress -> {
                        // Handle progress updates if needed
                    }
                }
            } catch (e: Exception) {
                clearAlignmentBitmaps()
                _uiState.update { it.copy(
                    isProcessing = false,
                    isStitching = false,
                    error = "Failed to complete session: ${e.message}"
                )}
            }
        }
    }

    /**
     * Cancels the alignment process and returns to capture mode.
     */
    fun cancelAlignment() {
        _showManualAlignment.value = false
        clearAlignmentBitmaps()
    }

    /**
     * Clears and recycles alignment bitmaps to free memory.
     */
    private fun clearAlignmentBitmaps() {
        alignmentBitmaps.forEach { bitmap ->
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
        alignmentBitmaps = emptyList()
        _alignmentPaths.value = emptyList()
    }

    fun cancelSession() {
        viewModelScope.launch {
            currentSession?.let { session ->
                // Files first, then the row: if this is interrupted, the row still points at
                // the (now-gone) files and the gallery falls back gracefully. The reverse order
                // would orphan the files forever — the deleted row was their only record.
                imageRepository.deleteSessionImages(session.id)
                sessionRepository.deleteSession(session.id)
            }

            currentSession = null
            _capturedSegments.value = emptyList()

            _uiState.update { it.copy(
                sessionActive = false,
                segmentCount = 0,
                message = null
            )}
        }
    }

    fun deleteLastSegment() {
        viewModelScope.launch {
            val segments = _capturedSegments.value
            if (segments.isEmpty()) return@launch

            val lastSegment = segments.last()

            try {
                sessionRepository.deleteSegment(lastSegment.id)
                imageRepository.deleteImage(lastSegment.imagePath)
                lastSegment.thumbnailPath?.let { imageRepository.deleteImage(it) }

                _capturedSegments.update { it.dropLast(1) }

                _uiState.update { it.copy(
                    segmentCount = _capturedSegments.value.size,
                    message = "Segment deleted"
                )}
            } catch (e: Exception) {
                _uiState.update { it.copy(error = "Failed to delete segment") }
            }
        }
    }

    fun updateCameraSettings(settings: CameraSettings) {
        viewModelScope.launch {
            _cameraSettings.value = settings
            preferencesManager.updateCameraSettings(settings)
        }
    }

    fun updateIso(iso: Int) {
        updateCameraSettings(_cameraSettings.value.copy(iso = iso))
    }

    fun updateShutterSpeed(shutterSpeed: Long) {
        updateCameraSettings(_cameraSettings.value.copy(shutterSpeed = shutterSpeed))
    }

    fun updateFocusDistance(distance: Float) {
        updateCameraSettings(_cameraSettings.value.copy(focusDistance = distance, focusMode = FocusMode.MANUAL))
    }

    fun updateFocusMode(mode: FocusMode) {
        updateCameraSettings(_cameraSettings.value.copy(focusMode = mode))
    }

    fun updateWhiteBalance(mode: WhiteBalanceMode) {
        updateCameraSettings(_cameraSettings.value.copy(whiteBalance = mode))
    }

    fun updateExposureCompensation(ev: Float) {
        updateCameraSettings(_cameraSettings.value.copy(exposureCompensation = ev))
    }

    fun updateFlashMode(mode: FlashMode) {
        updateCameraSettings(_cameraSettings.value.copy(flashMode = mode))
    }

    fun updateGridOverlay(type: GridOverlayType) {
        updateCameraSettings(_cameraSettings.value.copy(gridOverlay = type))
    }

    fun toggleHistogram() {
        updateCameraSettings(_cameraSettings.value.copy(
            showHistogram = !_cameraSettings.value.showHistogram
        ))
    }

    fun toggleFocusPeaking() {
        updateCameraSettings(_cameraSettings.value.copy(
            showFocusPeaking = !_cameraSettings.value.showFocusPeaking
        ))
    }

    fun toggleZebras() {
        updateCameraSettings(_cameraSettings.value.copy(
            showZebras = !_cameraSettings.value.showZebras
        ))
    }

    fun reportCaptureError(message: String) {
        _uiState.update { it.copy(isProcessing = false, error = "Capture failed: $message") }
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }

    fun resetForNewCapture() {
        _capturedSegments.value = emptyList()
        currentSession = null
        _uiState.update { it.copy(
            sessionActive = false,
            sessionId = null,
            sessionComplete = false,
            stitchedImagePath = null,
            lastCapturedThumbnail = null,
            segmentCount = 0,
            message = null
        )}
    }

    fun updateCropRect(cropRect: CropRect) {
        _cropRect.value = cropRect
    }

    fun updatePreviewDimensions(width: Int, height: Int) {
        previewWidth = width
        previewHeight = height
    }

    fun updateMidribGuidePosition(position: Float) {
        _midribGuidePosition.value = position.coerceIn(0f, 1f)
        viewModelScope.launch {
            preferencesManager.updateMidribGuidePosition(position)
        }
    }

    fun updateMidribGuideThickness(thickness: Float) {
        _midribGuideThickness.value = thickness.coerceIn(0.02f, 0.15f)
        viewModelScope.launch {
            preferencesManager.updateMidribGuideThickness(thickness)
        }
    }

    fun toggleMidribGuideLocked() {
        val newLocked = !_midribGuideLocked.value
        _midribGuideLocked.value = newLocked
        viewModelScope.launch {
            preferencesManager.updateMidribGuideLocked(newLocked)
        }
    }

    fun toggleCropRectLocked() {
        val newLocked = !_cropRectLocked.value
        _cropRectLocked.value = newLocked
        viewModelScope.launch {
            preferencesManager.updateCropRectLocked(newLocked)
        }
    }

    fun toggleCropRectEnabled() {
        val newEnabled = !_cropRectEnabled.value
        _cropRectEnabled.value = newEnabled
        viewModelScope.launch {
            preferencesManager.updateCropRectEnabled(newEnabled)
        }
    }

    fun toggleMidribGuideEnabled() {
        viewModelScope.launch {
            val current = midribGuideEnabled.value
            preferencesManager.updateMidribGuideEnabled(!current)
        }
    }

    fun toggleMidribAlignment() {
        viewModelScope.launch {
            val current = midribAlignmentEnabled.value
            preferencesManager.updateMidribAlignmentEnabled(!current)
        }
    }
}

data class CameraUiState(
    val sessionActive: Boolean = false,
    val sessionId: String? = null,
    val segmentCount: Int = 0,
    val isProcessing: Boolean = false,
    val isStitching: Boolean = false,
    val sessionComplete: Boolean = false,
    val stitchedImagePath: String? = null,
    val lastCapturedThumbnail: String? = null,
    val message: String? = null,
    val error: String? = null
)

data class CapturedSegmentInfo(
    val id: String,
    val index: Int,
    val imagePath: String,
    val thumbnailPath: String?,
    val timestamp: Long
)

/** Capture workflow chosen at session start. */
enum class SessionType {
    /** Fast field flow: one image per leaf, edit metadata inline, review, export, repeat. */
    SIMPLE,
    /** Full flow: capture multiple frames, optional stitch + AI diagnosis. */
    DETAILED
}
