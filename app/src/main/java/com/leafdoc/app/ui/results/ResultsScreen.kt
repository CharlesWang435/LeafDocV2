package com.leafdoc.app.ui.results

import android.content.Intent
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.leafdoc.app.data.model.*
import com.leafdoc.app.ui.camera.ManualAlignmentScreen
import com.leafdoc.app.ui.components.ClickableZoomableImage
import com.leafdoc.app.ui.components.DiagnosisStatusChip
import com.leafdoc.app.ui.components.StatusChip
import com.leafdoc.app.ui.components.shimmer
import com.leafdoc.app.ui.theme.NumericStyle
import com.leafdoc.app.ui.theme.statusColors
import java.text.SimpleDateFormat
import java.util.*

/** True if Coil can render this file directly. TIFF/DNG can't be shown, so we use a JPEG proxy. */
private fun isDisplayable(path: String?): Boolean {
    if (path == null) return false
    val p = path.lowercase()
    return p.endsWith(".jpg") || p.endsWith(".jpeg") || p.endsWith(".png") || p.endsWith(".webp")
}

/** A renderable path for a segment: the image itself, or its JPEG thumbnail if not displayable. */
private fun com.leafdoc.app.data.model.LeafSegment.displayPath(): String? =
    if (isDisplayable(imagePath)) imagePath else (thumbnailPath ?: imagePath)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultsScreen(
    onNavigateBack: () -> Unit,
    viewModel: ResultsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val session by viewModel.session.collectAsStateWithLifecycle()
    val segments by viewModel.segments.collectAsStateWithLifecycle()
    val diagnosis by viewModel.diagnosis.collectAsStateWithLifecycle()
    val exportSettings by viewModel.exportSettings.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    // Alignment editing state
    val showAlignmentScreen by viewModel.showAlignmentScreen.collectAsStateWithLifecycle()
    val alignmentPaths by viewModel.alignmentPaths.collectAsStateWithLifecycle()
    val overlapPercentage by viewModel.overlapPercentage.collectAsStateWithLifecycle()

    var showExportDialog by remember { mutableStateOf(false) }
    var showDeleteConfirmation by remember { mutableStateOf(false) }
    var showReanalyzeDialog by remember { mutableStateOf(false) }
    var showDetailsSheet by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    // Analysis runs on the app scope, so the DB status is the source of truth: coming back to
    // this screen mid-analysis still shows progress.
    val isAnalyzing = uiState.isAnalyzing || session?.diagnosisStatus.let {
        it == DiagnosisStatus.UPLOADING || it == DiagnosisStatus.PROCESSING
    }

    LaunchedEffect(uiState.sessionDeleted) {
        if (uiState.sessionDeleted) onNavigateBack()
    }

    LaunchedEffect(uiState.shareUri) {
        uiState.shareUri?.let { uri ->
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share Leaf Image"))
            viewModel.clearShareUri()
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            LargeTopAppBar(
                scrollBehavior = scrollBehavior,
                title = {
                    Text(
                        text = session?.let { "Leaf #${it.leafNumber}" } ?: "Leaf analysis",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showExportDialog = true },
                        enabled = session != null && !uiState.isExporting
                    ) {
                        Icon(Icons.Default.Download, contentDescription = "Export")
                    }
                    var menuOpen by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "More options")
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Share") },
                                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                                onClick = { menuOpen = false; viewModel.shareImage() }
                            )
                            DropdownMenuItem(
                                text = { Text("Session details") },
                                leadingIcon = { Icon(Icons.Default.Info, contentDescription = null) },
                                onClick = { menuOpen = false; showDetailsSheet = true }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Delete session", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = {
                                    Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                },
                                onClick = { menuOpen = false; showDeleteConfirmation = true }
                            )
                        }
                    }
                }
            )
        }
    ) { paddingValues ->
        val current = session
        if (current == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1.4f)
                        .clip(MaterialTheme.shapes.large)
                        .shimmer()
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .clip(MaterialTheme.shapes.large)
                        .shimmer()
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Export progress (export is started from the top bar).
                if (uiState.isExporting) {
                    val progress = uiState.exportProgress
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress.first.toFloat() / progress.second },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }

                // Hero image — falls back to the first frame (its displayable proxy) when
                // there's no stitched image.
                val mainImagePath = current.stitchedImagePath ?: segments.firstOrNull()?.displayPath()
                // LeafStudio calibration of the first frame, if any; its usable (PASS/WARN)
                // calibrated image can replace the hero via the card's switch.
                val calibrated = segments.firstOrNull { it.calibrationStatus != null }
                val calibratedUsable = calibrated?.calibratedImagePath != null &&
                    (calibrated.calibrationStatus == "PASS" || calibrated.calibrationStatus == "WARN")
                var showCalibrated by rememberSaveable(calibrated?.id) { mutableStateOf(true) }
                val heroPath = if (calibratedUsable && showCalibrated && current.stitchedImagePath == null) {
                    calibrated.calibratedImagePath
                } else mainImagePath
                ImagePreviewCard(
                    imagePath = heroPath,
                    segmentCount = current.segmentCount,
                    isStitched = current.stitchedImagePath != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1.4f)
                )

                // One-line context; the full details are in ⋮ → Session details.
                SessionSummaryLine(session = current, onClick = { showDetailsSheet = true })

                if (calibrated != null) {
                    CalibrationCard(
                        segment = calibrated,
                        showCalibrated = showCalibrated,
                        canShowCalibrated = calibratedUsable && current.stitchedImagePath == null,
                        onShowCalibratedChange = { showCalibrated = it },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                DiagnosisCard(
                    session = current,
                    diagnosis = diagnosis,
                    isAnalyzing = isAnalyzing,
                    canAnalyze = mainImagePath != null,
                    onAnalyze = { viewModel.analyzeDiagnosis() },
                    onReanalyze = { showReanalyzeDialog = true },
                    modifier = Modifier.fillMaxWidth()
                )

                if (segments.size > 1) {
                    IndividualFramesCard(
                        segments = segments,
                        isAnalyzing = isAnalyzing,
                        onDiagnoseFrame = { path -> viewModel.analyzeDiagnosis(path) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    EditAlignmentCard(
                        segmentCount = segments.size,
                        isStitched = current.stitchedImagePath != null,
                        isLoading = uiState.isLoading,
                        onEditAlignment = { viewModel.prepareForAlignment() },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (showExportDialog && session != null) {
        ExportDialog(
            session = session!!,
            segments = segments,
            currentSettings = exportSettings,
            onDismiss = { showExportDialog = false },
            onExport = { mode, format ->
                viewModel.exportWithMode(mode, format)
                showExportDialog = false
            }
        )
    }

    LaunchedEffect(uiState.shareUris) {
        val uris = uiState.shareUris
        if (uris != null && uris.isNotEmpty()) {
            val shareIntent = Intent().apply {
                if (uris.size == 1) {
                    action = Intent.ACTION_SEND
                    putExtra(Intent.EXTRA_STREAM, uris[0])
                } else {
                    action = Intent.ACTION_SEND_MULTIPLE
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                }
                type = "image/*"
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Share images"))
            viewModel.clearShareUris()
        }
    }

    if (showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmation = false },
            icon = { Icon(Icons.Default.DeleteForever, contentDescription = null) },
            title = { Text("Delete this session?") },
            text = { Text("Its images and diagnosis are removed from the app. Files already exported to your gallery are kept.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteSession()
                        showDeleteConfirmation = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmation = false }) { Text("Cancel") }
            }
        )
    }

    if (showReanalyzeDialog) {
        ReanalyzeDialog(
            availableProviders = viewModel.availableProviders,
            availablePrompts = viewModel.availablePrompts,
            onDismiss = { showReanalyzeDialog = false },
            onReanalyze = { provider, promptId ->
                viewModel.reanalyzeDiagnosis(provider, promptId)
                showReanalyzeDialog = false
            }
        )
    }

    if (showAlignmentScreen && alignmentPaths.isNotEmpty()) {
        ManualAlignmentScreen(
            segmentPaths = alignmentPaths,
            overlapPercent = overlapPercentage / 100f,
            onAutoAlign = { viewModel.getAutoAlignOffsets() },
            onGeneratePreview = { offsets -> viewModel.generatePreview(offsets) },
            onConfirm = { offsets -> viewModel.confirmAlignment(offsets) },
            onDismiss = { viewModel.cancelAlignment() }
        )
    }

    LaunchedEffect(uiState.error) {
        uiState.error?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearError()
        }
    }
    LaunchedEffect(uiState.message) {
        uiState.message?.let {
            // After a bulk export, offer Share right in the snackbar.
            val offerShare = uiState.exportedUris.isNotEmpty() && it.startsWith("Exported")
            val result = snackbarHostState.showSnackbar(
                message = it,
                actionLabel = if (offerShare) "Share" else null,
                duration = if (offerShare) SnackbarDuration.Long else SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) viewModel.shareMultipleImages()
            viewModel.clearMessage()
        }
    }

    if (showDetailsSheet && session != null) {
        ModalBottomSheet(onDismissRequest = { showDetailsSheet = false }) {
            SessionInfoCard(
                session = session!!,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp)
            )
        }
    }
}

@Composable
private fun SessionSummaryLine(session: LeafSession, onClick: () -> Unit) {
    val dateFormat = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
    val parts = listOf(dateFormat.format(Date(session.createdAt)), session.farmerId, session.fieldId, session.treatment)
        .filter { it.isNotBlank() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 4.dp)
    ) {
        Text(
            text = parts.joinToString("  ·  "),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Icon(
            Icons.Default.ChevronRight,
            contentDescription = "Session details",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun ImagePreviewCard(
    imagePath: String?,
    segmentCount: Int,
    isStitched: Boolean,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (imagePath != null) {
                ClickableZoomableImage(
                    imagePath = imagePath,
                    contentDescription = if (isStitched) "Stitched leaf image - tap to zoom" else "Captured frame - tap to zoom",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        Icons.Default.HideImage,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("Image not available", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusChip(
                    label = "$segmentCount ${if (segmentCount == 1) "frame" else "frames"}",
                    icon = Icons.Default.Layers,
                    containerColor = Color.Black.copy(alpha = 0.55f),
                    contentColor = Color.White
                )
                if (isStitched) {
                    StatusChip(
                        label = "Stitched",
                        icon = Icons.Default.Panorama,
                        containerColor = Color.Black.copy(alpha = 0.55f),
                        contentColor = Color.White
                    )
                }
            }
            Icon(
                Icons.Default.ZoomIn,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.8f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp)
                    .size(22.dp)
            )
        }
    }
}

@Composable
private fun SectionHeader(title: String, icon: ImageVector, trailing: @Composable () -> Unit = {}) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** LeafStudio transmittance calibration QC and measurements for one frame. */
@Composable
private fun CalibrationCard(
    segment: LeafSegment,
    showCalibrated: Boolean,
    canShowCalibrated: Boolean,
    onShowCalibratedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            SectionHeader("LeafStudio calibration", Icons.Default.Tune) {
                com.leafdoc.app.ui.components.CalibrationStatusChip(status = segment.calibrationStatus)
            }
            if (canShowCalibrated) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Show calibrated image",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = showCalibrated, onCheckedChange = onShowCalibratedChange)
                }
            }
            val tR = segment.transmittanceR; val tG = segment.transmittanceG; val tB = segment.transmittanceB
            if (tR != null && tG != null && tB != null) {
                InfoRow(Icons.Default.Opacity, "Leaf transmittance R / G / B", "%.3f / %.3f / %.3f".format(tR, tG, tB))
            }
            segment.leafAreaMm2?.let { InfoRow(Icons.Default.Straighten, "Leaf area", "%.0f mm²".format(it)) }
            val len = segment.leafLengthMm; val wid = segment.leafWidthMm
            if (len != null && wid != null) {
                InfoRow(Icons.Default.Straighten, "Leaf length × width", "%.1f × %.1f mm".format(len, wid))
            }
            segment.mmPerPx?.let { InfoRow(Icons.Default.Straighten, "Scale", "%.4f mm/px".format(it)) }
            val notes = segment.calibrationNotes?.split("; ")?.filter { it.isNotBlank() }.orEmpty()
            if (notes.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                notes.forEach { note ->
                    Text(
                        "• ${note.replaceFirstChar { it.uppercase() }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SessionInfoCard(
    session: LeafSession,
    modifier: Modifier = Modifier
) {
    val dateFormat = remember { SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.getDefault()) }

    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            SectionHeader("Session details", Icons.Default.Info)
            Spacer(modifier = Modifier.height(8.dp))
            InfoRow(Icons.Default.Eco, "Leaf", "#${session.leafNumber}")
            InfoRow(Icons.Default.Schedule, "Captured", dateFormat.format(Date(session.createdAt)))
            if (session.farmerId.isNotEmpty()) InfoRow(Icons.Default.Person, "Farmer", session.farmerId)
            if (session.fieldId.isNotEmpty()) InfoRow(Icons.Default.Grass, "Field", session.fieldId)
            if (session.treatment.isNotEmpty()) InfoRow(Icons.Default.Science, "Treatment", session.treatment)
            if (session.latitude != null && session.longitude != null) {
                InfoRow(
                    Icons.Default.Place,
                    "Location",
                    "${"%.5f".format(session.latitude)}, ${"%.5f".format(session.longitude)}"
                )
            }
        }
    }
}

@Composable
private fun InfoRow(icon: ImageVector, label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyLarge.merge(NumericStyle), fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun DiagnosisCard(
    session: LeafSession,
    diagnosis: DiagnosisDisplay?,
    isAnalyzing: Boolean,
    canAnalyze: Boolean,
    onAnalyze: () -> Unit,
    onReanalyze: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(16.dp).animateContentSize()) {
            SectionHeader("AI diagnosis", Icons.Default.AutoAwesome) {
                DiagnosisStatusChip(status = session.diagnosisStatus)
            }
            Spacer(modifier = Modifier.height(16.dp))

            when {
                isAnalyzing -> AnalyzingPlaceholder(session.diagnosisStatus)

                diagnosis != null -> {
                    DiagnosisContent(diagnosis)
                    Spacer(modifier = Modifier.height(16.dp))
                    OutlinedButton(
                        onClick = onReanalyze,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Re-analyze with another model")
                    }
                }

                else -> {
                    val failed = session.diagnosisStatus == DiagnosisStatus.FAILED
                    if (failed) {
                        Surface(
                            color = MaterialTheme.statusColors.issueContainer,
                            contentColor = MaterialTheme.statusColors.onIssueContainer,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.ErrorOutline, contentDescription = null)
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    session.diagnosisResult?.takeIf { it.isNotBlank() && !it.trimStart().startsWith("{") }
                                        ?: "The last analysis didn't finish.",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    } else {
                        Text(
                            text = "Send the image to the cloud AI for disease detection and a health assessment." +
                                if (session.stitchedImagePath == null && session.segmentCount > 1)
                                    " Tip: pick a representative frame below to analyze it specifically."
                                else "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                    Button(
                        onClick = onAnalyze,
                        enabled = canAnalyze,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                    ) {
                        Icon(if (failed) Icons.Default.Refresh else Icons.Default.AutoAwesome, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (failed) "Retry analysis" else "Analyze with AI")
                    }
                }
            }
        }
    }
}

@Composable
private fun AnalyzingPlaceholder(status: DiagnosisStatus) {
    Column(
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(12.dp))
            Text(
                when (status) {
                    DiagnosisStatus.UPLOADING -> "Preparing and uploading image…"
                    else -> "AI is examining the leaf…"
                },
                style = MaterialTheme.typography.bodyLarge
            )
        }
        Text(
            "You can leave this screen. The result is saved when it's ready.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        listOf(1f, 0.85f, 0.6f).forEach { w ->
            Box(
                Modifier
                    .fillMaxWidth(w)
                    .height(14.dp)
                    .clip(MaterialTheme.shapes.extraSmall)
                    .shimmer()
            )
        }
    }
}

@Composable
private fun DiagnosisContent(diagnosis: DiagnosisDisplay) {
    val status = MaterialTheme.statusColors
    HealthScoreIndicator(score = diagnosis.healthScore, isHealthy = diagnosis.isHealthy)

    Spacer(modifier = Modifier.height(16.dp))
    Text("Primary finding", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(
        text = diagnosis.primaryDiagnosis ?: "Unknown",
        style = MaterialTheme.typography.titleLarge
    )
    Spacer(modifier = Modifier.height(8.dp))
    val confidence by animateFloatAsState(diagnosis.confidence / 100f, tween(800), label = "confidence")
    LinearProgressIndicator(
        progress = { confidence },
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(CircleShape),
        color = if (diagnosis.isHealthy) status.healthy else status.issue,
        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        drawStopIndicator = {}
    )
    Spacer(modifier = Modifier.height(4.dp))
    Text(
        text = "${diagnosis.confidence}% confidence",
        style = MaterialTheme.typography.labelMedium.merge(NumericStyle),
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    val diseases = diagnosis.diseases.filter { it.probability > 0 }.take(4)
    if (diseases.isNotEmpty()) {
        Spacer(modifier = Modifier.height(16.dp))
        Text("Possible conditions", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.height(6.dp))
        diseases.forEach { DiseaseRow(it) }
    }

    if (!diagnosis.leafDescription.isNullOrBlank()) {
        Spacer(modifier = Modifier.height(16.dp))
        Text("What the AI sees", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.height(6.dp))
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = MaterialTheme.shapes.medium
        ) {
            Text(
                text = diagnosis.leafDescription,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(12.dp)
            )
        }
    }

    if (diagnosis.suggestions.isNotEmpty()) {
        Spacer(modifier = Modifier.height(16.dp))
        Text("Recommendations", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.height(6.dp))
        diagnosis.suggestions.forEach { suggestion ->
            Row(
                modifier = Modifier.padding(vertical = 4.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    Icons.Default.CheckCircleOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp).padding(top = 2.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(text = suggestion, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun DiseaseRow(disease: DiseaseInfo) {
    val status = MaterialTheme.statusColors
    val (container, content) = when (disease.severity) {
        DiseaseSeverity.LOW -> status.pendingContainer to status.onPendingContainer
        DiseaseSeverity.MODERATE -> status.warningContainer to status.onWarningContainer
        DiseaseSeverity.HIGH, DiseaseSeverity.SEVERE -> status.issueContainer to status.onIssueContainer
    }
    Column(Modifier.padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                disease.commonName?.takeIf { it.isNotBlank() } ?: disease.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            StatusChip(
                label = disease.severity.name.lowercase().replaceFirstChar { it.uppercase() },
                containerColor = container,
                contentColor = content
            )
            Spacer(Modifier.width(8.dp))
            Text("${disease.probability}%", style = MaterialTheme.typography.labelLarge.merge(NumericStyle))
        }
        Spacer(Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { disease.probability / 100f },
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(CircleShape),
            color = content.copy(alpha = 0.8f),
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            drawStopIndicator = {}
        )
    }
}

@Composable
private fun HealthScoreIndicator(
    score: Int,
    isHealthy: Boolean
) {
    val status = MaterialTheme.statusColors
    val accent = if (isHealthy) status.healthy else status.issue
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val sweep by animateFloatAsState(
        targetValue = (score.coerceIn(0, 100) / 100f) * 270f,
        animationSpec = tween(900),
        label = "healthArc"
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(88.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 10.dp.toPx()
                val inset = stroke / 2
                val arcSize = Size(size.width - stroke, size.height - stroke)
                drawArc(
                    color = track, startAngle = 135f, sweepAngle = 270f, useCenter = false,
                    topLeft = Offset(inset, inset), size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round)
                )
                drawArc(
                    color = accent, startAngle = 135f, sweepAngle = sweep, useCenter = false,
                    topLeft = Offset(inset, inset), size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round)
                )
            }
            Text(
                text = "$score",
                style = MaterialTheme.typography.headlineMedium.merge(NumericStyle),
                color = accent
            )
        }

        Spacer(modifier = Modifier.width(16.dp))

        Column {
            Text(
                text = if (isHealthy) "Looks healthy" else "Issues detected",
                style = MaterialTheme.typography.titleLarge,
                color = accent
            )
            Text(
                text = "Estimated health score (0–100)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun IndividualFramesCard(
    segments: List<LeafSegment>,
    isAnalyzing: Boolean,
    onDiagnoseFrame: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(vertical = 16.dp)) {
            Box(Modifier.padding(horizontal = 16.dp)) {
                SectionHeader("Frames", Icons.Default.ViewCarousel) {
                    Text(
                        "${segments.size}",
                        style = MaterialTheme.typography.labelLarge.merge(NumericStyle),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                text = "Tap to zoom, or diagnose a single frame",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 48.dp, end = 16.dp, top = 2.dp)
            )

            Spacer(modifier = Modifier.height(12.dp))

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(horizontal = 16.dp)
            ) {
                itemsIndexed(segments, key = { _, segment -> segment.id }) { index, segment ->
                    Column(
                        modifier = Modifier.width(128.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(128.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        ) {
                            // ClickableZoomableImage gives zoom support (JPEG proxy for TIFF)
                            ClickableZoomableImage(
                                imagePath = segment.displayPath() ?: segment.imagePath,
                                contentDescription = "Frame ${index + 1}",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                            StatusChip(
                                label = segment.frameLabel ?: "Frame ${index + 1}",
                                containerColor = Color.Black.copy(alpha = 0.6f),
                                contentColor = Color.White,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(6.dp)
                            )
                        }

                        FilledTonalButton(
                            onClick = { onDiagnoseFrame(segment.displayPath() ?: segment.imagePath) },
                            enabled = !isAnalyzing,
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .heightIn(min = 40.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp)
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Diagnose", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportDialog(
    session: LeafSession,
    segments: List<LeafSegment>,
    currentSettings: ExportSettings,
    onDismiss: () -> Unit,
    onExport: (ExportMode, ImageFormat) -> Unit
) {
    var selectedFormat by remember { mutableStateOf(currentSettings.format) }
    // Default to individual frames when this session was never stitched.
    var selectedMode by remember {
        mutableStateOf(
            if (session.stitchedImagePath == null) ExportMode.FRAMES_ONLY else currentSettings.exportMode
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export Images") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Export Mode Section
                Text("Export Mode", style = MaterialTheme.typography.titleSmall)

                ExportMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = (mode == selectedMode),
                                onClick = { selectedMode = mode }
                            )
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = (mode == selectedMode),
                            onClick = { selectedMode = mode }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(mode.displayName)
                    }
                }

                // Frame count info
                if (segments.isNotEmpty()) {
                    Text(
                        text = "This session has ${segments.size} captured frame${if (segments.size != 1) "s" else ""}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider()

                // Format Section
                Text("Format", style = MaterialTheme.typography.titleSmall)

                ImageFormat.entries.forEach { format ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = (format == selectedFormat),
                                onClick = { selectedFormat = format }
                            )
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = (format == selectedFormat),
                            onClick = { selectedFormat = format }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(text = "${format.displayName} (.${format.extension})")
                            Text(
                                text = when (format) {
                                    ImageFormat.JPEG -> "Smaller file size, adjustable quality"
                                    ImageFormat.PNG -> "Lossless, larger file size"
                                    ImageFormat.TIFF -> "Best for scientific analysis"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onExport(selectedMode, selectedFormat) }) {
                Text("Export")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun EditAlignmentCard(
    segmentCount: Int,
    isStitched: Boolean,
    isLoading: Boolean,
    onEditAlignment: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isStitched) "Edit Alignment" else "Stitch Frames",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Text(
                    text = if (isStitched)
                        "Adjust Y position of $segmentCount segments"
                    else
                        "Combine $segmentCount frames into one panorama",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Button(
                onClick = onEditAlignment,
                enabled = !isLoading,
                shape = RoundedCornerShape(12.dp)
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(
                        imageVector = if (isStitched) Icons.Default.Tune else Icons.Default.Layers,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = if (isLoading) "Loading..." else if (isStitched) "Adjust" else "Stitch")
            }
        }
    }
}

@Composable
private fun ReanalyzeDialog(
    availableProviders: List<Pair<AiProviderType, Boolean>>,
    availablePrompts: List<PromptTemplateInfo>,
    onDismiss: () -> Unit,
    onReanalyze: (AiProviderType, String) -> Unit
) {
    var selectedProvider by remember { mutableStateOf(availableProviders.firstOrNull { it.second }?.first ?: AiProviderType.GEMINI) }
    var selectedPromptId by remember { mutableStateOf(availablePrompts.firstOrNull()?.id ?: "standard_analysis") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reanalyze with AI") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                // AI Model Selection
                Text(
                    text = "Select AI Model",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))

                availableProviders.forEach { (provider, isConfigured) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedProvider == provider,
                            onClick = { if (isConfigured) selectedProvider = provider },
                            enabled = isConfigured
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = provider.displayName,
                                    color = if (isConfigured)
                                        MaterialTheme.colorScheme.onSurface
                                    else
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                )
                                if (!isConfigured) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        color = MaterialTheme.colorScheme.errorContainer,
                                        shape = RoundedCornerShape(4.dp)
                                    ) {
                                        Text(
                                            text = "Not configured",
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = provider.description,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                    alpha = if (isConfigured) 1f else 0.5f
                                )
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(16.dp))

                // Prompt Template Selection
                Text(
                    text = "Select Analysis Type",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))

                availablePrompts.forEach { prompt ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedPromptId == prompt.id,
                            onClick = { selectedPromptId = prompt.id }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(text = prompt.displayName)
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    color = when (prompt.detailLevel) {
                                        DetailLevel.BASIC -> MaterialTheme.colorScheme.tertiaryContainer
                                        DetailLevel.MODERATE -> MaterialTheme.colorScheme.secondaryContainer
                                        DetailLevel.COMPREHENSIVE -> MaterialTheme.colorScheme.primaryContainer
                                    },
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        text = when (prompt.estimatedDuration) {
                                            PromptDuration.QUICK -> "~5s"
                                            PromptDuration.STANDARD -> "~15s"
                                            PromptDuration.DETAILED -> "~30s"
                                        },
                                        fontSize = 10.sp,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = prompt.description,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onReanalyze(selectedProvider, selectedPromptId) },
                enabled = availableProviders.any { it.first == selectedProvider && it.second }
            ) {
                Icon(
                    Icons.Default.Science,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Analyze")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

