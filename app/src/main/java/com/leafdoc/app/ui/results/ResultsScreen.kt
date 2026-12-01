package com.leafdoc.app.ui.results

import android.content.Intent
import androidx.compose.animation.*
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.leafdoc.app.data.model.*
import com.leafdoc.app.ui.camera.ManualAlignmentScreen
import com.leafdoc.app.ui.components.ClickableZoomableImage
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
    val snackbarHostState = remember { SnackbarHostState() }

    // Handle session deletion
    LaunchedEffect(uiState.sessionDeleted) {
        if (uiState.sessionDeleted) {
            onNavigateBack()
        }
    }

    // Handle share intent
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
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Leaf Analysis") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.shareImage() }) {
                        Icon(Icons.Default.Share, contentDescription = "Share")
                    }
                    IconButton(onClick = { showDeleteConfirmation = true }) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Delete",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            )
        }
    ) { paddingValues ->
        if (session == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .verticalScroll(rememberScrollState())
            ) {
                // Image Preview — falls back to the first frame (its displayable proxy) when
                // there's no stitched image.
                val mainImagePath = session!!.stitchedImagePath ?: segments.firstOrNull()?.displayPath()
                ImagePreviewCard(
                    imagePath = mainImagePath,
                    segmentCount = session!!.segmentCount,
                    isStitched = session!!.stitchedImagePath != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1.5f)
                        .padding(16.dp)
                )

                // Individual Frames Section (only show if multiple segments) - MOVED HERE
                if (segments.size > 1) {
                    IndividualFramesCard(
                        segments = segments,
                        isAnalyzing = uiState.isAnalyzing,
                        onDiagnoseFrame = { path -> viewModel.analyzeDiagnosis(path) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    )

                    Spacer(modifier = Modifier.height(16.dp))
                }

                // Stitch / Edit Alignment Card (only show if multiple segments)
                if (segments.size > 1) {
                    EditAlignmentCard(
                        segmentCount = segments.size,
                        isStitched = session!!.stitchedImagePath != null,
                        isLoading = uiState.isLoading,
                        onEditAlignment = { viewModel.prepareForAlignment() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    )

                    Spacer(modifier = Modifier.height(16.dp))
                }

                // Session Info
                SessionInfoCard(
                    session = session!!,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Diagnosis Section
                DiagnosisCard(
                    session = session!!,
                    diagnosis = diagnosis,
                    isAnalyzing = uiState.isAnalyzing,
                    canAnalyze = mainImagePath != null,
                    onAnalyze = { viewModel.analyzeDiagnosis() },
                    onReanalyze = { showReanalyzeDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Export Section
                ExportCard(
                    session = session!!,
                    segments = segments,
                    settings = exportSettings,
                    uiState = uiState,
                    onExportClick = { showExportDialog = true },
                    onShareClick = { viewModel.shareMultipleImages() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                )

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // Export Dialog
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

    // Share Intent for multiple images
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

    // Delete Confirmation
    if (showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmation = false },
            title = { Text("Delete Session") },
            text = { Text("Are you sure you want to delete this leaf session? This action cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteSession()
                        showDeleteConfirmation = false
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmation = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Reanalyze Dialog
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

    // Manual Alignment Screen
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

    // Error/Success Snackbars
    LaunchedEffect(uiState.error) {
        uiState.error?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearError()
        }
    }
    LaunchedEffect(uiState.message) {
        uiState.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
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
        shape = RoundedCornerShape(16.dp)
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
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Default.Image,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Image not available",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Segment count badge
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Layers,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "$segmentCount ${if (segmentCount == 1) "frame" else "frames"}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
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
    val dateFormat = remember { SimpleDateFormat("MMMM dd, yyyy 'at' HH:mm", Locale.getDefault()) }

    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Session Details",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(12.dp))

            InfoRow(label = "Leaf Number", value = "#${session.leafNumber}")
            InfoRow(label = "Captured", value = dateFormat.format(Date(session.createdAt)))

            if (session.farmerId.isNotEmpty()) {
                InfoRow(label = "Farmer ID", value = session.farmerId)
            }
            if (session.fieldId.isNotEmpty()) {
                InfoRow(label = "Field ID", value = session.fieldId)
            }
            if (session.treatment.isNotEmpty()) {
                InfoRow(label = "Treatment", value = session.treatment)
            }

            if (session.latitude != null && session.longitude != null) {
                InfoRow(
                    label = "Location",
                    value = "${"%.6f".format(session.latitude)}, ${"%.6f".format(session.longitude)}"
                )
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp
        )
        Text(
            text = value,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp
        )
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
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "AI Diagnosis",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                when (session.diagnosisStatus) {
                    DiagnosisStatus.COMPLETED -> {
                        Surface(
                            color = Color.Green.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = Color.Green,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Analyzed",
                                    color = Color.Green,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                    DiagnosisStatus.FAILED -> {
                        Surface(
                            color = Color.Red.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "Failed",
                                color = Color.Red,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    else -> {}
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (diagnosis != null) {
                // Health Score
                HealthScoreIndicator(
                    score = diagnosis.healthScore,
                    isHealthy = diagnosis.isHealthy
                )

                // Leaf Description - shown right after health score
                if (!diagnosis.leafDescription.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Leaf Description",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = diagnosis.leafDescription,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Primary diagnosis
                Text(
                    text = "Primary Finding",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = diagnosis.primaryDiagnosis ?: "Unknown",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium
                )

                // Confidence
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { diagnosis.confidence / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = if (diagnosis.isHealthy) Color.Green else MaterialTheme.colorScheme.error,
                )
                Text(
                    text = "${diagnosis.confidence}% confidence",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Suggestions
                if (diagnosis.suggestions.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Recommendations",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    diagnosis.suggestions.forEach { suggestion ->
                        Row(
                            modifier = Modifier.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(text = "•", modifier = Modifier.padding(end = 8.dp))
                            Text(text = suggestion, fontSize = 14.sp)
                        }
                    }
                }

                // Reanalyze button
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(
                    onClick = onReanalyze,
                    enabled = !isAnalyzing,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isAnalyzing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Analyzing...")
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Reanalyze with Different Model")
                    }
                }
            } else if (session.diagnosisStatus == DiagnosisStatus.PENDING) {
                // Analyze button
                Button(
                    onClick = onAnalyze,
                    enabled = !isAnalyzing && canAnalyze,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isAnalyzing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Analyzing...")
                    } else {
                        Icon(Icons.Default.Science, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Analyze with AI")
                    }
                }

                Text(
                    text = "Send the image to our cloud AI for disease detection and health assessment." +
                        if (session.stitchedImagePath == null && session.segmentCount > 1)
                            " Tip: pick a representative frame below to analyze it specifically."
                        else "",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
            } else if (session.diagnosisStatus == DiagnosisStatus.PROCESSING ||
                       session.diagnosisStatus == DiagnosisStatus.UPLOADING) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Text("Processing...")
                }
            } else if (session.diagnosisStatus == DiagnosisStatus.FAILED) {
                Button(
                    onClick = onAnalyze,
                    enabled = !isAnalyzing,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Retry Analysis")
                }
            }
        }
    }
}

@Composable
private fun HealthScoreIndicator(
    score: Int,
    isHealthy: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(
                    if (isHealthy) Color.Green.copy(alpha = 0.2f)
                    else Color.Red.copy(alpha = 0.2f)
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "$score",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = if (isHealthy) Color.Green else Color.Red
            )
        }

        Spacer(modifier = Modifier.width(16.dp))

        Column {
            Text(
                text = if (isHealthy) "Healthy" else "Issues Detected",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (isHealthy) Color.Green else Color.Red
            )
            Text(
                text = "Health Score",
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
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Individual Frames",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "${segments.size} captured frames - tap to zoom, or diagnose one",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                itemsIndexed(segments, key = { _, segment -> segment.id }) { index, segment ->
                    Column(
                        modifier = Modifier.width(120.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(120.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            // Use ClickableZoomableImage for zoom support (JPEG proxy for TIFF)
                            ClickableZoomableImage(
                                imagePath = segment.displayPath() ?: segment.imagePath,
                                contentDescription = "Frame ${index + 1}",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )

                            // Frame label overlay
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(4.dp),
                                shape = RoundedCornerShape(4.dp),
                                color = Color.Black.copy(alpha = 0.7f)
                            ) {
                                Text(
                                    text = segment.frameLabel ?: "Frame ${index + 1}",
                                    fontSize = 10.sp,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }

                            // Zoom hint overlay (subtle)
                            Icon(
                                imageVector = Icons.Default.ZoomIn,
                                contentDescription = null,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(16.dp),
                                tint = Color.White.copy(alpha = 0.6f)
                            )
                        }

                        TextButton(
                            onClick = { onDiagnoseFrame(segment.displayPath() ?: segment.imagePath) },
                            enabled = !isAnalyzing,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) {
                            Icon(
                                Icons.Default.Science,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Diagnose", fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportCard(
    session: LeafSession,
    segments: List<LeafSegment>,
    settings: ExportSettings,
    uiState: ResultsUiState,
    onExportClick: () -> Unit,
    onShareClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Export",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Format",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = settings.format.displayName,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Un-stitched sessions default to exporting individual frames.
            val effectiveMode = if (session.stitchedImagePath == null)
                ExportMode.FRAMES_ONLY else settings.exportMode

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Export Mode",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = effectiveMode.displayName,
                    fontWeight = FontWeight.Medium
                )
            }

            if (effectiveMode != ExportMode.STITCHED_ONLY && segments.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Frames: ${segments.size}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Progress indicator
            if (uiState.isExporting && uiState.exportProgress != null) {
                val (current, total) = uiState.exportProgress
                LinearProgressIndicator(
                    progress = { current.toFloat() / total },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Exporting frame $current of $total...",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Share button for the most recent export (independent of the transient message)
            if (uiState.exportedUris.isNotEmpty()) {
                Button(
                    onClick = onShareClick,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Share, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Share ${uiState.exportedUris.size} Image${if (uiState.exportedUris.size != 1) "s" else ""}")
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            // Export button
            Button(
                onClick = onExportClick,
                enabled = !uiState.isExporting,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (uiState.isExporting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Exporting...")
                } else {
                    Icon(Icons.Default.Download, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Export Images")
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

