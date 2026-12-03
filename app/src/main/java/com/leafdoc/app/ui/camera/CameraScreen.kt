package com.leafdoc.app.ui.camera

import android.Manifest
import android.graphics.Bitmap
import android.view.ViewGroup
import androidx.camera.view.PreviewView
import androidx.compose.animation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.google.accompanist.permissions.isGranted
import com.leafdoc.app.ui.components.EmptyState
import com.leafdoc.app.ui.components.rememberLeafHaptics
import com.leafdoc.app.ui.theme.CameraDarkTheme
import com.leafdoc.app.ui.theme.CameraScrim
import com.leafdoc.app.ui.theme.CameraScrimStrong
import com.leafdoc.app.ui.theme.LeafAccent
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import com.leafdoc.app.camera.CameraCapabilities
import com.leafdoc.app.camera.CapturedImage
import com.leafdoc.app.camera.CameraState
import com.leafdoc.app.camera.CaptureInProgressException
import com.leafdoc.app.camera.LensInfo
import com.leafdoc.app.camera.ProCameraController
import com.leafdoc.app.data.model.*
import kotlinx.coroutines.launch

/**
 * The camera is always presented on a dark surface (regardless of system light/dark mode),
 * with light status/nav bar icons.
 */
@Composable
fun CameraScreen(
    onNavigateToGallery: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToResults: (String) -> Unit,
) {
    CameraDarkTheme {
        CameraScreenContent(
            onNavigateToGallery = onNavigateToGallery,
            onNavigateToSettings = onNavigateToSettings,
            onNavigateToResults = onNavigateToResults
        )
    }
}

/** Keeps showing the last non-null value while an exit animation runs. */
@Composable
private fun <T : Any> rememberLastNonNull(value: T?): T? {
    var last by remember { mutableStateOf(value) }
    if (value != null) last = value
    return last
}

@OptIn(ExperimentalPermissionsApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun CameraScreenContent(
    onNavigateToGallery: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToResults: (String) -> Unit,
    viewModel: CameraViewModel = hiltViewModel()
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val cameraSettings by viewModel.cameraSettings.collectAsStateWithLifecycle()

    // Capture review + details
    val pendingCapture by viewModel.pendingCapture.collectAsStateWithLifecycle()
    val pendingReviewPath by viewModel.pendingReviewPath.collectAsStateWithLifecycle()
    val farmerId by viewModel.farmerId.collectAsStateWithLifecycle()
    val fieldId by viewModel.fieldId.collectAsStateWithLifecycle()
    val treatment by viewModel.treatment.collectAsStateWithLifecycle()
    val leafNumber by viewModel.leafNumber.collectAsStateWithLifecycle()
    val imagingMethod by viewModel.imagingMethod.collectAsStateWithLifecycle()

    // User-managed pick lists for capture metadata
    val farmerIdOptions by viewModel.farmerIdOptions.collectAsStateWithLifecycle()
    val fieldIdOptions by viewModel.fieldIdOptions.collectAsStateWithLifecycle()
    val treatmentOptions by viewModel.treatmentOptions.collectAsStateWithLifecycle()
    val fieldLabels by viewModel.fieldLabels.collectAsStateWithLifecycle()

    // Focus UI state
    var showFocusPanel by remember { mutableStateOf(false) }
    var focusTapPoint by remember { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }

    var cameraController by remember { mutableStateOf<ProCameraController?>(null) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    var previewWidth by remember { mutableStateOf(0) }
    var previewHeight by remember { mutableStateOf(0) }
    var showProControls by remember { mutableStateOf(false) }
    var detailsExpanded by remember { mutableStateOf(false) }

    val cameraCapabilities by cameraController?.cameraCapabilities?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) }
    val cameraState by cameraController?.cameraState?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(CameraState.Idle) }
    val currentLens by cameraController?.currentLens?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) }
    val selectedResolution by cameraController?.selectedResolution?.collectAsStateWithLifecycle() ?: remember { mutableStateOf<android.util.Size?>(null) }
    val rawEnabled by cameraController?.rawEnabled?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(false) }
    val afLocked by cameraController?.afLocked?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(false) }
    val zoomRatio by cameraController?.zoomRatio?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(1f) }
    val zoomRange by cameraController?.zoomRange?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(1f to 1f) }

    // Camera only: the evaluation build collects no location.
    val permissions = rememberMultiplePermissionsState(
        permissions = listOf(Manifest.permission.CAMERA)
    )

    val cameraPermissionGranted = permissions.permissions
        .firstOrNull { it.permission == Manifest.permission.CAMERA }?.status?.isGranted == true

    val vibrateOnCapture by viewModel.vibrateOnCapture.collectAsStateWithLifecycle()
    val haptics = rememberLeafHaptics(enabled = vibrateOnCapture)
    val shutterFlash = remember { Animatable(0f) }

    // System Back closes open panels, then the capture review, before leaving the app.
    val anyPanelOpen = showProControls || showFocusPanel || detailsExpanded
    BackHandler(enabled = anyPanelOpen || pendingCapture != null) {
        when {
            anyPanelOpen -> {
                showProControls = false; showFocusPanel = false; detailsExpanded = false
            }
            else -> viewModel.retake()
        }
    }

    // Auto-dismiss transient status messages and errors (no Scaffold here, so we show
    // lightweight overlays and clear them after a short delay).
    LaunchedEffect(uiState.message) {
        if (uiState.message != null) {
            kotlinx.coroutines.delay(3000)
            viewModel.clearMessage()
        }
    }
    LaunchedEffect(uiState.error) {
        if (uiState.error != null) {
            kotlinx.coroutines.delay(4000)
            viewModel.clearError()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (cameraPermissionGranted) {
            // Camera Preview
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        // FIT_CENTER shows the entire captured frame (letterboxed top/bottom),
                        // so the preview matches the final image aspect ratio (WYSIWYG).
                        scaleType = PreviewView.ScaleType.FIT_CENTER
                        // COMPATIBLE (TextureView) composites correctly through navigation
                        // transitions. The default SurfaceView mode can leave a black screen
                        // when navigating to/from the camera on some devices.
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        previewView = this

                        // Track preview dimensions
                        addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
                            previewWidth = right - left
                            previewHeight = bottom - top
                        }

                        // Initialize camera
                        val controller = ProCameraController(ctx)
                        cameraController = controller

                        scope.launch {
                            controller.initialize(lifecycleOwner, this@apply, cameraSettings)
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { offset ->
                                previewView?.let { view ->
                                    cameraController?.focusOnPoint(offset.x, offset.y, view)
                                    focusTapPoint = offset
                                }
                            },
                            onDoubleTap = {
                                showProControls = !showProControls
                            }
                        )
                    }
            )

            // Grid Overlay
            if (cameraSettings.gridOverlay != GridOverlayType.NONE) {
                GridOverlay(
                    gridType = cameraSettings.gridOverlay,
                    // Sensor sizes are landscape; the preview is portrait. Default 3:4.
                    contentAspect = selectedResolution
                        ?.let { minOf(it.width, it.height).toFloat() / maxOf(it.width, it.height) }
                        ?: (3f / 4f),
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Top bar: Settings only. Everything else lives in the camera-controls panel behind
            // the bottom-right button.
            TopBar(
                onSettingsClick = onNavigateToSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(16.dp)
            )

            // Capture details (method / treatment / leaf / farmer / field): a compact chip that
            // expands into the editable fields.
            if (pendingCapture == null) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 20.dp, start = 72.dp, end = 72.dp)
                ) {
                    CaptureDetailsChip(
                        method = imagingMethod,
                        treatment = treatment,
                        leafNumber = leafNumber,
                        expanded = detailsExpanded,
                        onClick = { detailsExpanded = !detailsExpanded }
                    )
                }
                AnimatedVisibility(
                    visible = detailsExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 72.dp, start = 12.dp, end = 12.dp)
                ) {
                    SimpleMetadataBar(
                        method = imagingMethod,
                        farmerId = farmerId,
                        fieldId = fieldId,
                        treatment = treatment,
                        leafNumber = leafNumber,
                        farmerOptions = farmerIdOptions,
                        fieldOptions = fieldIdOptions,
                        treatmentOptions = treatmentOptions,
                        labels = fieldLabels,
                        onMethodChange = { viewModel.setImagingMethod(it) },
                        onFarmerIdChange = { viewModel.setFarmerId(it) },
                        onFieldIdChange = { viewModel.setFieldId(it) },
                        onTreatmentChange = { viewModel.setTreatment(it) },
                        onLeafNumberChange = { viewModel.setLeafNumber(it) },
                        onDone = { detailsExpanded = false }
                    )
                }
            }

            // Histogram — collected inside its own composable so frame-rate histogram updates
            // recompose only this box, not the whole camera screen.
            if (cameraSettings.showHistogram) {
                cameraController?.let { controller ->
                    HistogramOverlay(
                        controller = controller,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding()
                            .padding(top = 124.dp, end = 16.dp)
                            .size(120.dp, 60.dp)
                    )
                }
            }

            // Pro Controls Panel - compact bottom strip design
            AnimatedVisibility(
                visible = showProControls,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 116.dp) // Above the capture button
            ) {
              Column {
                // Camera options that used to crowd the top bar.
                CameraOptionsRow(
                    lensSizes = currentLens?.stillSizes ?: emptyList(),
                    selectedResolution = selectedResolution,
                    onResolutionSelected = { size -> cameraController?.selectResolution(size) },
                    focusActive = cameraSettings.focusMode != FocusMode.CONTINUOUS || afLocked,
                    onFocusClick = { showProControls = false; showFocusPanel = true }
                )
                ProControlsPanel(
                    settings = cameraSettings,
                    capabilities = cameraCapabilities,
                    onIsoChange = { viewModel.updateIso(it) },
                    onShutterChange = { viewModel.updateShutterSpeed(it) },
                    onFocusChange = { viewModel.updateFocusDistance(it) },
                    onWhiteBalanceChange = { viewModel.updateWhiteBalance(it) },
                    onExposureCompensationChange = { viewModel.updateExposureCompensation(it) },
                    onFlashChange = { viewModel.updateFlashMode(it) },
                    onClose = { showProControls = false }
                )
              }
            }

            // Bottom Controls
            BottomControls(
                isProcessing = uiState.isProcessing,
                cameraState = cameraState,
                showExtras = !showProControls && !showFocusPanel && pendingCapture == null,
                zoomRatio = zoomRatio,
                zoomRange = zoomRange,
                onZoomSelected = { z -> cameraController?.setZoom(z) },
                lastSavedSessionId = uiState.lastSavedSessionId,
                onOpenLastSaved = { id -> onNavigateToResults(id) },
                onGalleryClick = onNavigateToGallery,
                onCapture = {
                    // Ignore taps while a capture is already running — overlapping captures
                    // collide on the camera device and black out the preview.
                    if (cameraState != CameraState.Capturing) {
                        detailsExpanded = false
                        scope.launch {
                            shutterFlash.snapTo(0.55f)
                            shutterFlash.animateTo(0f, tween(220))
                        }
                        scope.launch {
                            try {
                                cameraController?.captureImage()?.let { image ->
                                    haptics.confirm()
                                    viewModel.onCaptured(image)
                                }
                            } catch (e: CaptureInProgressException) {
                                // Debounce race — a capture was already in flight. Silently ignore.
                            } catch (e: Exception) {
                                haptics.reject()
                                viewModel.reportCaptureError(e.message ?: "Capture failed")
                            }
                        }
                    }
                },
                onToggleControls = {
                    showFocusPanel = false
                    showProControls = !showProControls
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp)
            )

            // Tap-to-focus ring
            focusTapPoint?.let { pt ->
                val ringHalfPx = with(androidx.compose.ui.platform.LocalDensity.current) { 36.dp.toPx() }
                val ringScale = remember(pt) { Animatable(1.35f) }
                val ringAlpha = remember(pt) { Animatable(1f) }
                Box(
                    modifier = Modifier
                        .offset {
                            androidx.compose.ui.unit.IntOffset(
                                (pt.x - ringHalfPx).toInt(),
                                (pt.y - ringHalfPx).toInt()
                            )
                        }
                        .size(72.dp)
                        .graphicsLayer {
                            scaleX = ringScale.value
                            scaleY = ringScale.value
                            alpha = ringAlpha.value
                        }
                        .border(2.dp, LeafAccent, CircleShape)
                )
                LaunchedEffect(pt) {
                    ringScale.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 400f))
                    kotlinx.coroutines.delay(450)
                    ringAlpha.animateTo(0f, tween(250))
                    focusTapPoint = null
                }
            }

            // Focus options panel
            if (showFocusPanel) {
                FocusPanel(
                    focusMode = cameraSettings.focusMode,
                    focusDistance = cameraSettings.focusDistance,
                    maxFocusDistance = cameraCapabilities?.minFocusDistance ?: 0f,
                    afLocked = afLocked,
                    onFocusModeChange = { viewModel.updateFocusMode(it) },
                    onFocusDistanceChange = { viewModel.updateFocusDistance(it) },
                    onAfLockToggle = { cameraController?.setAfLocked(!afLocked) },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 150.dp, start = 12.dp, end = 12.dp)
                )
            }

            // Status Message — top-anchored; in Simple mode it sits below the metadata bar so it
            // never collides with the focus panel / controls at the bottom.
            val lastMessage = rememberLastNonNull(uiState.message)
            AnimatedVisibility(
                visible = uiState.message != null && uiState.error == null,
                enter = slideInVertically { -it / 2 } + fadeIn(),
                exit = slideOutVertically { -it / 2 } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = if (detailsExpanded) 300.dp else 72.dp, start = 16.dp, end = 16.dp)
            ) {
                StatusMessage(message = lastMessage.orEmpty())
            }

            // Error banner, shown over the preview and auto-dismissed.
            val lastError = rememberLastNonNull(uiState.error)
            AnimatedVisibility(
                visible = uiState.error != null,
                enter = slideInVertically { -it / 2 } + fadeIn(),
                exit = slideOutVertically { -it / 2 } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = if (detailsExpanded) 300.dp else 72.dp, start = 16.dp, end = 16.dp)
            ) {
                StatusMessage(
                    message = lastError.orEmpty(),
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    icon = Icons.Default.ErrorOutline
                )
            }

            // Shutter flash (visual capture confirmation)
            if (shutterFlash.value > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = shutterFlash.value }
                        .background(Color.White)
                )
            }

            // Capture review (Retake / Save)
            if (pendingCapture != null) {
                SimpleReviewOverlay(
                    reviewPath = pendingReviewPath,
                    leafNumber = leafNumber,
                    isProcessing = uiState.isProcessing,
                    onRetake = { viewModel.retake() },
                    onExport = { viewModel.saveCapture() },
                    modifier = Modifier.fillMaxSize()
                )
            }

        } else {
            // Permission Request
            PermissionRequest(
                onRequestPermissions = { permissions.launchMultiplePermissionRequest() }
            )
        }
    }

    // Apply camera settings when they change
    LaunchedEffect(cameraSettings) {
        cameraController?.applySettings(cameraSettings)
    }

    DisposableEffect(Unit) {
        onDispose {
            cameraController?.release()
        }
    }
}

@Composable
private fun TopBar(
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onSettingsClick,
            modifier = Modifier
                .size(40.dp)
                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
        ) {
            Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = "Settings",
                tint = Color.White
            )
        }
    }
}

/** One-line summary of the capture details; tap to edit. */
@Composable
private fun CaptureDetailsChip(
    method: ImagingMethod,
    treatment: String,
    leafNumber: Int,
    expanded: Boolean,
    onClick: () -> Unit
) {
    val summary = listOf(method.displayName, treatment).filter { it.isNotBlank() }
        .plus("Leaf $leafNumber")
        .joinToString("  ·  ")
    Surface(
        onClick = onClick,
        color = Color.Black.copy(alpha = 0.55f),
        contentColor = Color.White,
        shape = CircleShape
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = summary,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.Edit,
                contentDescription = if (expanded) "Close details" else "Edit capture details",
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/** LeafDoc clamp / Handheld segmented switch (recorded on the capture and stated to the model). */
@Composable
private fun ImagingMethodSwitch(
    method: ImagingMethod,
    onChange: (ImagingMethod) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color.White.copy(alpha = 0.08f),
        shape = CircleShape,
        modifier = modifier
    ) {
        Row(modifier = Modifier.padding(4.dp)) {
            ImagingMethod.entries.forEach { value ->
                val selected = method == value
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(if (selected) Color.White.copy(alpha = 0.18f) else Color.Transparent)
                        .clickable(enabled = !selected) { onChange(value) }
                        .semantics { role = Role.Tab }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = value.displayName,
                        color = if (selected) LeafAccent else Color.White,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

/** Resolution / focus tools, shown above the pro controls strip. */
@Composable
private fun CameraOptionsRow(
    lensSizes: List<android.util.Size>,
    selectedResolution: android.util.Size?,
    onResolutionSelected: (android.util.Size?) -> Unit,
    focusActive: Boolean,
    onFocusClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Color.Black.copy(alpha = 0.85f),
        shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (lensSizes.size > 1) {
                ResolutionSelector(
                    sizes = lensSizes,
                    selected = selectedResolution,
                    onSelected = onResolutionSelected
                )
            }
            CompactControlButton(
                icon = Icons.Default.CenterFocusStrong,
                label = "Focus",
                value = "Focus",
                isSelected = focusActive,
                onClick = onFocusClick
            )
        }
    }
}

@Composable
private fun BottomControls(
    isProcessing: Boolean,
    cameraState: CameraState,
    showExtras: Boolean,
    zoomRatio: Float,
    zoomRange: Pair<Float, Float>,
    onZoomSelected: (Float) -> Unit,
    lastSavedSessionId: String?,
    onOpenLastSaved: (String) -> Unit,
    onGalleryClick: () -> Unit,
    onCapture: () -> Unit,
    onToggleControls: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (showExtras) {
            // Zoom/lens selector — on modern phones the ultra-wide/main/tele lenses are fused
            // behind one logical camera and selected by zoom ratio.
            if (zoomRange.second > zoomRange.first) {
                ZoomSelector(
                    zoomRatio = zoomRatio,
                    zoomRange = zoomRange,
                    onZoomSelected = onZoomSelected
                )
                Spacer(Modifier.height(10.dp))
            }
            // Shortcut from the capture just saved to its Results screen (where diagnosis runs).
            if (lastSavedSessionId != null) {
                Surface(
                    onClick = { onOpenLastSaved(lastSavedSessionId) },
                    color = Color.Black.copy(alpha = 0.5f),
                    contentColor = Color.White,
                    shape = CircleShape
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = LeafAccent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Open last capture to diagnose", style = MaterialTheme.typography.labelLarge)
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onGalleryClick,
                modifier = Modifier
                    .size(48.dp)
                    .background(Color.Black.copy(alpha = 0.5f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Default.PhotoLibrary,
                    contentDescription = "Gallery",
                    tint = Color.White
                )
            }

            CaptureButton(
                enabled = !isProcessing && cameraState == CameraState.Ready,
                sessionActive = true,
                isCapturing = cameraState == CameraState.Capturing,
                onCapture = onCapture,
                modifier = Modifier.size(80.dp)
            )

            IconButton(
                onClick = onToggleControls,
                modifier = Modifier
                    .size(48.dp)
                    .background(Color.Black.copy(alpha = 0.5f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = "Camera controls",
                    tint = Color.White
                )
            }
        }
    }
}

@Composable
private fun CaptureButton(
    enabled: Boolean,
    sessionActive: Boolean,
    isCapturing: Boolean,
    onCapture: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Classic shutter: white ring, leaf-green disc that springs inward while pressed.
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val discScale by animateFloatAsState(
        targetValue = if (pressed) 0.82f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 600f),
        label = "shutterPress"
    )
    Box(
        modifier = modifier
            .border(4.dp, Color.White, CircleShape)
            .padding(7.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onCapture
            )
            .semantics {
                role = Role.Button
                contentDescription = "Capture"
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = discScale
                    scaleY = discScale
                }
                .clip(CircleShape)
                .background(if (enabled || isCapturing) LeafAccent else LeafAccent.copy(alpha = 0.4f)),
            contentAlignment = Alignment.Center
        ) {
            if (isCapturing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(34.dp),
                    color = Color.White,
                    strokeWidth = 3.dp
                )
            }
        }
    }
}

@Composable
private fun SimpleMetadataBar(
    method: ImagingMethod,
    farmerId: String,
    fieldId: String,
    treatment: String,
    leafNumber: Int,
    farmerOptions: List<String>,
    fieldOptions: List<String>,
    treatmentOptions: List<String>,
    labels: com.leafdoc.app.data.preferences.FieldLabels,
    onMethodChange: (ImagingMethod) -> Unit,
    onFarmerIdChange: (String) -> Unit,
    onFieldIdChange: (String) -> Unit,
    onTreatmentChange: (String) -> Unit,
    onLeafNumberChange: (Int) -> Unit,
    onDone: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = Color.White,
        unfocusedBorderColor = Color.White.copy(alpha = 0.5f),
        focusedLabelColor = Color.White,
        unfocusedLabelColor = Color.White.copy(alpha = 0.7f),
        cursorColor = Color.White,
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White
    )
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Color.Black.copy(alpha = 0.7f),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ImagingMethodSwitch(method = method, onChange = onMethodChange, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OptionComboField(
                    value = farmerId, onValueChange = onFarmerIdChange, label = labels.farmer,
                    options = farmerOptions, colors = fieldColors, modifier = Modifier.weight(1f)
                )
                OptionComboField(
                    value = fieldId, onValueChange = onFieldIdChange, label = labels.field,
                    options = fieldOptions, colors = fieldColors, modifier = Modifier.weight(1f)
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OptionComboField(
                    value = treatment, onValueChange = onTreatmentChange, label = labels.treatment,
                    options = treatmentOptions, colors = fieldColors, modifier = Modifier.weight(1f)
                )
                // Leaf number stepper
                IconButton(onClick = { onLeafNumberChange(leafNumber - 1) }) {
                    Icon(Icons.Default.Remove, contentDescription = "Decrease leaf", tint = Color.White)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Leaf", color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp)
                    Text("$leafNumber", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
                IconButton(onClick = { onLeafNumberChange(leafNumber + 1) }) {
                    Icon(Icons.Default.Add, contentDescription = "Increase leaf", tint = Color.White)
                }
            }
            if (onDone != null) {
                TextButton(
                    onClick = onDone,
                    colors = ButtonDefaults.textButtonColors(contentColor = LeafAccent),
                    modifier = Modifier.align(Alignment.End)
                ) { Text("Done") }
            }
        }
    }
}

@Composable
private fun SimpleReviewOverlay(
    reviewPath: String?,
    leafNumber: Int,
    isProcessing: Boolean,
    onRetake: () -> Unit,
    onExport: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        // Render the on-disk capture/preview via Coil — never a ViewModel-owned bitmap, so the
        // VM can recycle the live capture on retake/export without crashing composition.
        if (reviewPath != null) {
            AsyncImage(
                model = reviewPath,
                contentDescription = "Captured leaf",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit
            )
        }

        Surface(
            color = Color.Black.copy(alpha = 0.6f),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 16.dp)
        ) {
            Text(
                text = "Leaf $leafNumber — review",
                color = Color.White,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 32.dp)
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            OutlinedButton(
                onClick = onRetake,
                enabled = !isProcessing,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Retake")
            }
            Button(onClick = onExport, enabled = !isProcessing) {
                if (isProcessing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Saving...")
                } else {
                    Icon(Icons.Default.Check, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Save")
                }
            }
        }
    }
}

@Composable
private fun FocusPanel(
    focusMode: FocusMode,
    focusDistance: Float,
    maxFocusDistance: Float,
    afLocked: Boolean,
    onFocusModeChange: (FocusMode) -> Unit,
    onFocusDistanceChange: (Float) -> Unit,
    onAfLockToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Color.Black.copy(alpha = 0.8f),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Focus", color = Color.White, fontWeight = FontWeight.Bold)
                FilterChip(
                    selected = afLocked,
                    onClick = onAfLockToggle,
                    label = { Text("AF Lock") },
                    leadingIcon = {
                        Icon(
                            if (afLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FocusMode.entries.forEach { mode ->
                    FilterChip(
                        selected = focusMode == mode,
                        onClick = { onFocusModeChange(mode) },
                        label = { Text(mode.displayName) }
                    )
                }
            }
            if (focusMode == FocusMode.MANUAL && maxFocusDistance > 0f) {
                Text(
                    "Far  ←  focus distance  →  Near",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 11.sp
                )
                Slider(
                    value = (if (focusDistance >= 0f) focusDistance else 0f).coerceIn(0f, maxFocusDistance),
                    onValueChange = onFocusDistanceChange,
                    valueRange = 0f..maxFocusDistance
                )
            }
        }
    }
}

@Composable
private fun GridOverlay(
    gridType: GridOverlayType,
    contentAspect: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val strokeWidth = 1.dp.toPx()
        val color = Color.White.copy(alpha = 0.5f)

        // The preview is FIT_CENTER (letterboxed), so draw the grid over the picture only,
        // not across the black bars.
        val viewAspect = size.width / size.height
        val (cw, ch) = if (contentAspect > viewAspect) {
            size.width to size.width / contentAspect
        } else {
            size.height * contentAspect to size.height
        }
        translate((size.width - cw) / 2f, (size.height - ch) / 2f) {
            drawGrid(gridType, androidx.compose.ui.geometry.Size(cw, ch), color, strokeWidth)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGrid(
    gridType: GridOverlayType,
    size: androidx.compose.ui.geometry.Size,
    color: Color,
    strokeWidth: Float
) {
    run {
        when (gridType) {
            GridOverlayType.THIRDS -> {
                // Vertical lines
                drawLine(color, Offset(size.width / 3, 0f), Offset(size.width / 3, size.height), strokeWidth)
                drawLine(color, Offset(2 * size.width / 3, 0f), Offset(2 * size.width / 3, size.height), strokeWidth)
                // Horizontal lines
                drawLine(color, Offset(0f, size.height / 3), Offset(size.width, size.height / 3), strokeWidth)
                drawLine(color, Offset(0f, 2 * size.height / 3), Offset(size.width, 2 * size.height / 3), strokeWidth)
            }
            GridOverlayType.CENTER -> {
                // Center cross
                drawLine(color, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), strokeWidth)
                drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth)
            }
            GridOverlayType.GRID_4X4 -> {
                for (i in 1..3) {
                    drawLine(color, Offset(i * size.width / 4, 0f), Offset(i * size.width / 4, size.height), strokeWidth)
                    drawLine(color, Offset(0f, i * size.height / 4), Offset(size.width, i * size.height / 4), strokeWidth)
                }
            }
            GridOverlayType.GOLDEN -> {
                val phi = 1.618f
                val x1 = size.width / (1 + phi)
                val x2 = size.width - x1
                val y1 = size.height / (1 + phi)
                val y2 = size.height - y1
                drawLine(color, Offset(x1, 0f), Offset(x1, size.height), strokeWidth)
                drawLine(color, Offset(x2, 0f), Offset(x2, size.height), strokeWidth)
                drawLine(color, Offset(0f, y1), Offset(size.width, y1), strokeWidth)
                drawLine(color, Offset(0f, y2), Offset(size.width, y2), strokeWidth)
            }
            GridOverlayType.NONE -> {}
        }
    }
}

@Composable
private fun HistogramOverlay(
    controller: ProCameraController,
    modifier: Modifier = Modifier
) {
    val data by controller.histogramData.collectAsStateWithLifecycle()
    data?.let { HistogramView(data = it, modifier = modifier) }
}

private val HistogramFill = Color.White.copy(alpha = 0.8f)

@Composable
private fun HistogramView(
    data: IntArray,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = CameraScrim,
        shape = RoundedCornerShape(12.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
            if (data.isEmpty()) return@Canvas
            val maxValue = (data.maxOrNull() ?: 1).coerceAtLeast(1).toFloat()
            val step = size.width / (data.size - 1).coerceAtLeast(1)
            // One filled path instead of 256 separate line draws per frame.
            val path = Path().apply {
                moveTo(0f, size.height)
                for (i in data.indices) {
                    lineTo(i * step, size.height - (data[i] / maxValue) * size.height)
                }
                lineTo(size.width, size.height)
                close()
            }
            drawPath(path, HistogramFill)
        }
    }
}

@Composable
private fun StatusMessage(
    message: String,
    modifier: Modifier = Modifier,
    color: Color = CameraScrimStrong,
    contentColor: Color = Color.White,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    Surface(
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = color,
        contentColor = contentColor,
        shape = CircleShape
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text = message, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun PermissionRequest(
    onRequestPermissions: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        EmptyState(
            icon = Icons.Default.CameraAlt,
            title = "Allow camera access",
            body = "LeafDoc needs the camera to photograph leaves. Location is optional and is used to tag each capture with GPS coordinates.",
            actionLabel = "Continue",
            onAction = onRequestPermissions
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OptionComboField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    options: List<String>,
    modifier: Modifier = Modifier,
    colors: androidx.compose.material3.TextFieldColors = OutlinedTextFieldDefaults.colors()
) {
    var expanded by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    ExposedDropdownMenuBox(
        expanded = expanded && options.isNotEmpty(),
        onExpandedChange = { if (options.isNotEmpty()) expanded = it },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label, fontSize = 11.sp) },
            singleLine = true,
            // "Done" dismisses the keyboard and clears focus so the cursor stops blinking.
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            trailingIcon = {
                if (options.isNotEmpty()) ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
            },
            colors = colors,
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryEditable)
                .fillMaxWidth()
        )
        if (options.isNotEmpty()) {
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { opt ->
                    DropdownMenuItem(
                        text = { Text(opt) },
                        onClick = { onValueChange(opt); expanded = false }
                    )
                }
            }
        }
    }
}

/**
 * Compact Pro Controls Panel - Horizontal bottom strip design
 * Inspired by professional camera apps (Lightroom, Halide, ProCam)
 */
@Composable
private fun ProControlsPanel(
    settings: CameraSettings,
    capabilities: CameraCapabilities?,
    onIsoChange: (Int) -> Unit,
    onShutterChange: (Long) -> Unit,
    onFocusChange: (Float) -> Unit,
    onWhiteBalanceChange: (WhiteBalanceMode) -> Unit,
    onExposureCompensationChange: (Float) -> Unit,
    onFlashChange: (FlashMode) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedControl by remember { mutableStateOf<ProControlType?>(null) }

    Column(
        modifier = modifier.fillMaxWidth()
    ) {
        // Expandable detail area (only shows when a control is selected)
        AnimatedVisibility(
            visible = selectedControl != null,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = Color.Black.copy(alpha = 0.9f)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    when (selectedControl) {
                        ProControlType.ISO -> {
                            CompactOptionSelector(
                                title = "ISO",
                                options = CameraSettings.ISO_VALUES.map { CameraSettings.isoToString(it) },
                                selectedIndex = CameraSettings.ISO_VALUES.indexOf(settings.iso).coerceAtLeast(0),
                                onSelect = { onIsoChange(CameraSettings.ISO_VALUES[it]) }
                            )
                        }
                        ProControlType.SHUTTER -> {
                            CompactOptionSelector(
                                title = "Shutter Speed",
                                options = CameraSettings.SHUTTER_SPEEDS.map { CameraSettings.shutterSpeedToString(it) },
                                selectedIndex = CameraSettings.SHUTTER_SPEEDS.indexOf(settings.shutterSpeed).coerceAtLeast(0),
                                onSelect = { onShutterChange(CameraSettings.SHUTTER_SPEEDS[it]) }
                            )
                        }
                        ProControlType.WB -> {
                            CompactOptionSelector(
                                title = "White Balance",
                                options = WhiteBalanceMode.entries.map { it.displayName },
                                selectedIndex = WhiteBalanceMode.entries.indexOf(settings.whiteBalance),
                                onSelect = { onWhiteBalanceChange(WhiteBalanceMode.entries[it]) }
                            )
                        }
                        ProControlType.FLASH -> {
                            CompactOptionSelector(
                                title = "Flash",
                                options = FlashMode.entries.map { it.displayName },
                                selectedIndex = FlashMode.entries.indexOf(settings.flashMode),
                                onSelect = { onFlashChange(FlashMode.entries[it]) }
                            )
                        }
                        ProControlType.EV -> {
                            if (capabilities != null) {
                                CompactSliderControl(
                                    title = "Exposure",
                                    value = settings.exposureCompensation,
                                    valueLabel = "${if (settings.exposureCompensation >= 0) "+" else ""}${"%.1f".format(settings.exposureCompensation)} EV",
                                    range = (capabilities.exposureCompensationRange.lower * capabilities.exposureCompensationStep)..(capabilities.exposureCompensationRange.upper * capabilities.exposureCompensationStep),
                                    onValueChange = onExposureCompensationChange
                                )
                            }
                        }
                        ProControlType.FOCUS -> {
                            if (capabilities != null && capabilities.minFocusDistance > 0) {
                                CompactFocusControl(
                                    isAuto = settings.focusDistance == CameraSettings.FOCUS_AUTO,
                                    focusDistance = settings.focusDistance,
                                    maxFocusDistance = capabilities.minFocusDistance,
                                    hyperfocalDistance = capabilities.hyperfocalDistance,
                                    onFocusChange = onFocusChange
                                )
                            }
                        }
                        null -> {}
                    }
                }
            }
        }

        // Main control strip
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = Color.Black.copy(alpha = 0.85f),
            shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Close button
                CompactControlButton(
                    icon = Icons.Default.Close,
                    label = "",
                    value = "",
                    isSelected = false,
                    onClick = onClose,
                    showValue = false
                )

                // ISO
                CompactControlButton(
                    icon = Icons.Default.Iso,
                    label = "ISO",
                    value = CameraSettings.isoToString(settings.iso),
                    isSelected = selectedControl == ProControlType.ISO,
                    onClick = {
                        selectedControl = if (selectedControl == ProControlType.ISO) null else ProControlType.ISO
                    }
                )

                // Shutter
                CompactControlButton(
                    icon = Icons.Default.ShutterSpeed,
                    label = "SS",
                    value = CameraSettings.shutterSpeedToString(settings.shutterSpeed),
                    isSelected = selectedControl == ProControlType.SHUTTER,
                    onClick = {
                        selectedControl = if (selectedControl == ProControlType.SHUTTER) null else ProControlType.SHUTTER
                    }
                )

                // White Balance
                CompactControlButton(
                    icon = Icons.Default.WbSunny,
                    label = "WB",
                    value = settings.whiteBalance.shortName,
                    isSelected = selectedControl == ProControlType.WB,
                    onClick = {
                        selectedControl = if (selectedControl == ProControlType.WB) null else ProControlType.WB
                    }
                )

                // EV (only in auto mode)
                if (settings.iso == CameraSettings.ISO_AUTO && capabilities != null) {
                    CompactControlButton(
                        icon = Icons.Default.Exposure,
                        label = "EV",
                        value = "${if (settings.exposureCompensation >= 0) "+" else ""}${"%.1f".format(settings.exposureCompensation)}",
                        isSelected = selectedControl == ProControlType.EV,
                        onClick = {
                            selectedControl = if (selectedControl == ProControlType.EV) null else ProControlType.EV
                        }
                    )
                }

                // Focus
                if (capabilities != null && capabilities.minFocusDistance > 0) {
                    CompactControlButton(
                        icon = Icons.Default.CenterFocusWeak,
                        label = "AF",
                        value = if (settings.focusDistance == CameraSettings.FOCUS_AUTO) "A" else "M",
                        isSelected = selectedControl == ProControlType.FOCUS,
                        onClick = {
                            selectedControl = if (selectedControl == ProControlType.FOCUS) null else ProControlType.FOCUS
                        }
                    )
                }

                // Flash
                CompactControlButton(
                    icon = when (settings.flashMode) {
                        FlashMode.OFF -> Icons.Default.FlashOff
                        FlashMode.ON -> Icons.Default.FlashOn
                        FlashMode.AUTO -> Icons.Default.FlashAuto
                        FlashMode.TORCH -> Icons.Default.Highlight
                    },
                    label = "⚡",
                    value = settings.flashMode.shortName,
                    isSelected = selectedControl == ProControlType.FLASH,
                    onClick = {
                        selectedControl = if (selectedControl == ProControlType.FLASH) null else ProControlType.FLASH
                    }
                )
            }
        }
    }
}

private enum class ProControlType {
    ISO, SHUTTER, WB, EV, FOCUS, FLASH
}

@Composable
private fun CompactControlButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    showValue: Boolean = true
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .background(if (isSelected) Color.White.copy(alpha = 0.2f) else Color.Transparent)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (isSelected) LeafAccent else Color.White,
            modifier = Modifier.size(20.dp)
        )
        if (showValue && value.isNotEmpty()) {
            Text(
                text = value,
                color = if (isSelected) LeafAccent else Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CompactOptionSelector(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    Column {
        Text(
            text = title,
            color = Color.White.copy(alpha = 0.6f),
            fontSize = 11.sp,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(options.size) { index ->
                val isSelected = index == selectedIndex
                Surface(
                    modifier = Modifier.clickable { onSelect(index) },
                    color = if (isSelected) LeafAccent else Color.White.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = options[index],
                        color = if (isSelected) Color.Black else Color.White,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactSliderControl(
    title: String,
    value: Float,
    valueLabel: String,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 11.sp
            )
            Text(
                text = valueLabel,
                color = LeafAccent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.height(32.dp),
            colors = SliderDefaults.colors(
                thumbColor = LeafAccent,
                activeTrackColor = LeafAccent,
                inactiveTrackColor = Color.White.copy(alpha = 0.3f)
            )
        )
    }
}

@Composable
private fun CompactFocusControl(
    isAuto: Boolean,
    focusDistance: Float,
    maxFocusDistance: Float,
    hyperfocalDistance: Float,
    onFocusChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Focus",
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 11.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    modifier = Modifier.clickable { onFocusChange(CameraSettings.FOCUS_AUTO) },
                    color = if (isAuto) LeafAccent else Color.White.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "Auto",
                        color = if (isAuto) Color.Black else Color.White,
                        fontSize = 12.sp,
                        fontWeight = if (isAuto) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Surface(
                    modifier = Modifier.clickable {
                        if (isAuto) onFocusChange(hyperfocalDistance)
                    },
                    color = if (!isAuto) LeafAccent else Color.White.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "Manual",
                        color = if (!isAuto) Color.Black else Color.White,
                        fontSize = 12.sp,
                        fontWeight = if (!isAuto) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }
        if (!isAuto) {
            Slider(
                value = focusDistance,
                onValueChange = onFocusChange,
                valueRange = 0f..maxFocusDistance,
                modifier = Modifier.height(32.dp),
                colors = SliderDefaults.colors(
                    thumbColor = LeafAccent,
                    activeTrackColor = LeafAccent,
                    inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                )
            )
        }
    }
}

// Extension properties for short display names
private val WhiteBalanceMode.shortName: String
    get() = when (this) {
        WhiteBalanceMode.AUTO -> "A"
        WhiteBalanceMode.DAYLIGHT -> "☀"
        WhiteBalanceMode.CLOUDY -> "☁"
        WhiteBalanceMode.TUNGSTEN -> "💡"
        WhiteBalanceMode.FLUORESCENT -> "F"
        WhiteBalanceMode.FLASH -> "⚡"
        WhiteBalanceMode.SHADE -> "🌳"
        WhiteBalanceMode.CUSTOM -> "C"
    }

private val FlashMode.shortName: String
    get() = when (this) {
        FlashMode.OFF -> "Off"
        FlashMode.ON -> "On"
        FlashMode.AUTO -> "A"
        FlashMode.TORCH -> "T"
    }

@Composable
private fun ControlRow(
    label: String,
    value: String,
    options: List<String>,
    onSelect: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 14.sp,
            modifier = Modifier.width(60.dp)
        )

        Box {
            Surface(
                modifier = Modifier.clickable { expanded = true },
                color = Color.White.copy(alpha = 0.1f),
                shape = RoundedCornerShape(8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = value,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Icon(
                        imageVector = Icons.Default.ArrowDropDown,
                        contentDescription = null,
                        tint = Color.White
                    )
                }
            }

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                options.forEachIndexed { index, option ->
                    DropdownMenuItem(
                        text = { Text(option) },
                        onClick = {
                            onSelect(index)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

/**
 * Lens selector dropdown for switching between available camera lenses
 */
@Composable
private fun zoomLabel(z: Float): String =
    if (z % 1f == 0f) "${z.toInt()}×" else "${"%.1f".format(z)}×"

@Composable
private fun ZoomSelector(
    zoomRatio: Float,
    zoomRange: Pair<Float, Float>,
    onZoomSelected: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val (min, max) = zoomRange
    // Standard zoom stops (ultra-wide → tele), clamped to what this camera supports.
    val presets = remember(min, max) {
        (listOf(min, 0.6f, 1f, 2f, 3f, 5f, 10f, max))
            .filter { it in min..max }
            .distinctBy { "%.1f".format(it) }
            .sorted()
    }

    Box(modifier = modifier) {
        IconButton(
            onClick = { expanded = !expanded },
            modifier = Modifier
                .size(40.dp)
                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
        ) {
            Text(
                text = zoomLabel(zoomRatio),
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(Color.Black.copy(alpha = 0.9f))
        ) {
            presets.forEach { z ->
                val isSel = "%.1f".format(z) == "%.1f".format(zoomRatio)
                DropdownMenuItem(
                    text = {
                        Text(
                            text = zoomLabel(z),
                            color = if (isSel) LeafAccent else Color.White,
                            fontSize = 14.sp,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    onClick = { onZoomSelected(z); expanded = false }
                )
            }
        }
    }
}

private fun megapixelLabel(size: android.util.Size): String {
    val mp = (size.width.toLong() * size.height) / 1_000_000.0
    return if (mp >= 1.0) "${"%.0f".format(mp)}MP" else "${size.width}×${size.height}"
}

@Composable
private fun ResolutionSelector(
    sizes: List<android.util.Size>,
    selected: android.util.Size?,
    onSelected: (android.util.Size?) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val maxSize = sizes.firstOrNull() // sizes are sorted largest-first

    Box(modifier = modifier) {
        IconButton(
            onClick = { expanded = !expanded },
            modifier = Modifier
                .size(40.dp)
                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
        ) {
            // When on Auto, show the actual maximum MP rather than just "Max".
            Text(
                text = (selected ?: maxSize)?.let { megapixelLabel(it) } ?: "Max",
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(Color.Black.copy(alpha = 0.9f))
        ) {
            // Auto = largest available (show the real max MP next to it)
            DropdownMenuItem(
                text = {
                    Text(
                        text = maxSize?.let { "Auto (Max) · ${megapixelLabel(it)} · ${it.width}×${it.height}" }
                            ?: "Auto (Max)",
                        color = if (selected == null) LeafAccent else Color.White,
                        fontSize = 14.sp,
                        fontWeight = if (selected == null) FontWeight.Bold else FontWeight.Normal
                    )
                },
                onClick = { onSelected(null); expanded = false }
            )
            sizes.forEach { size ->
                val isSel = selected?.width == size.width && selected?.height == size.height
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "${megapixelLabel(size)}  ·  ${size.width}×${size.height}",
                            color = if (isSel) LeafAccent else Color.White,
                            fontSize = 14.sp,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    onClick = { onSelected(size); expanded = false }
                )
            }
        }
    }
}


