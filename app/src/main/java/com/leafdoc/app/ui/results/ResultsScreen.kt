package com.leafdoc.app.ui.results

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.leafdoc.app.data.model.*
import com.leafdoc.app.ui.components.ClickableZoomableImage
import com.leafdoc.app.ui.components.DiagnosisStatusChip
import com.leafdoc.app.ui.components.StatusChip
import com.leafdoc.app.ui.components.shimmer
import com.leafdoc.app.ui.theme.statusColors
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultsScreen(
    onNavigateBack: () -> Unit,
    viewModel: ResultsViewModel = hiltViewModel()
) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    val segments by viewModel.segments.collectAsStateWithLifecycle()
    val diagnosis by viewModel.diagnosis.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showMenu by remember { mutableStateOf(false) }
    var showDetails by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showMarks by rememberSaveable { mutableStateOf(true) }

    LaunchedEffect(uiState.sessionDeleted) { if (uiState.sessionDeleted) onNavigateBack() }
    LaunchedEffect(uiState.message) {
        uiState.message?.let { snackbarHostState.showSnackbar(it); viewModel.clearMessage() }
    }
    LaunchedEffect(uiState.error) {
        uiState.error?.let { snackbarHostState.showSnackbar(it); viewModel.clearError() }
    }
    LaunchedEffect(uiState.shareUri) {
        uiState.shareUri?.let { uri ->
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share image"))
            viewModel.clearShareUri()
        }
    }

    val sess = session
    // Analysis survives leaving the screen, so "analyzing" comes from the stored status too.
    val analyzing = uiState.isAnalyzing || sess?.diagnosisStatus == DiagnosisStatus.UPLOADING ||
        sess?.diagnosisStatus == DiagnosisStatus.PROCESSING

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(sess?.let { "Leaf ${it.leafNumber}" } ?: "Capture") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "More")
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Share image") },
                                leadingIcon = { Icon(Icons.Default.Share, null) },
                                onClick = { showMenu = false; viewModel.shareImage() }
                            )
                            DropdownMenuItem(
                                text = { Text("Capture details") },
                                leadingIcon = { Icon(Icons.Default.Info, null) },
                                onClick = { showMenu = false; showDetails = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Delete") },
                                leadingIcon = { Icon(Icons.Default.Delete, null) },
                                onClick = { showMenu = false; showDeleteDialog = true }
                            )
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            val segment = segments.firstOrNull()
            if (segment == null) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(4f / 3f)
                        .shimmer()
                )
            } else {
                val shown = diagnosis.takeIf { !analyzing }
                val regions = shown?.symptomRegions.orEmpty()
                AnnotatedCapture(
                    imagePath = segment.displayPath(),
                    segment = segment,
                    diagnosis = shown,
                    showMarks = showMarks && regions.isNotEmpty()
                )
                if (regions.isNotEmpty()) {
                    FilterChip(
                        selected = showMarks,
                        onClick = { showMarks = !showMarks },
                        label = { Text("Show marked areas (${regions.size})") },
                        leadingIcon = { Icon(Icons.Default.CropFree, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    )
                }
            }

            sess?.let { SummaryLine(it) }

            if (!viewModel.isAiConfigured) {
                NoticeCard(
                    "AI diagnosis is not configured in this build (no Gemini API key). Captures still save normally."
                )
            }

            sess?.let { DiagnosisStatusChip(status = it.diagnosisStatus) }

            when {
                analyzing -> AnalyzingPlaceholder()
                diagnosis != null -> DiagnosisCard(diagnosis!!)
                sess?.diagnosisStatus == DiagnosisStatus.COMPLETED -> NoticeCard(
                    "This capture has a diagnosis in an older format that this build cannot show. Run it again to get a new one."
                )
            }

            Button(
                onClick = { viewModel.analyze() },
                enabled = !analyzing && viewModel.isAiConfigured && segment != null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (diagnosis != null) "Run diagnosis again" else "Diagnose")
            }
            Text(
                "Model ${viewModel.modelId} · prompt ${com.leafdoc.app.data.remote.ai.prompts.DiagnosisPrompt.VERSION}. " +
                    "Only the image and the prompt are sent; every run is saved to Documents/LeafDoc/diagnoses.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showDetails && sess != null) {
        ModalBottomSheet(onDismissRequest = { showDetails = false }) {
            CaptureDetails(sess, segments.firstOrNull())
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete capture?") },
            text = { Text("The image and diagnosis are removed from the app. Copies already exported to Pictures and Documents stay.") },
            confirmButton = {
                TextButton(onClick = { showDeleteDialog = false; viewModel.deleteSession() }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") }
            }
        )
    }
}

/** Box colors: magenta with a dark outline reads on green, yellow and brown leaf tissue. */
private val MarkColor = Color(0xFFFF2D95)
private val MarkOutline = Color(0xCC000000)

/**
 * The capture, with the model's marked areas drawn on top. The container takes the aspect ratio
 * of the upright image the model saw, so the image fills it exactly and the 0–1000 box
 * coordinates map straight onto the container.
 */
@Composable
private fun AnnotatedCapture(
    imagePath: String,
    segment: LeafSegment,
    diagnosis: DiagnosisDisplay?,
    showMarks: Boolean
) {
    val sentW = diagnosis?.sentImageWidth ?: 0
    val sentH = diagnosis?.sentImageHeight ?: 0
    val aspect = when {
        sentW > 0 && sentH > 0 -> sentW.toFloat() / sentH
        segment.width > 0 && segment.height > 0 -> segment.width.toFloat() / segment.height
        else -> 4f / 3f
    }
    val textMeasurer = rememberTextMeasurer()
    val badgeStyle = TextStyle(color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)

    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(aspect)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
    ) {
        ClickableZoomableImage(
            imagePath = imagePath,
            contentDescription = "Captured leaf",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit
        )
        if (showMarks && diagnosis != null) {
            Canvas(Modifier.matchParentSize()) {
                diagnosis.symptomRegions.forEachIndexed { i, r ->
                    val top = r.box[0] / 1000f * size.height
                    val left = r.box[1] / 1000f * size.width
                    val bottom = r.box[2] / 1000f * size.height
                    val right = r.box[3] / 1000f * size.width
                    val tl = Offset(left, top)
                    val sz = Size(right - left, bottom - top)
                    drawRect(MarkOutline, tl, sz, style = Stroke(width = 4.dp.toPx()))
                    drawRect(MarkColor, tl, sz, style = Stroke(width = 2.dp.toPx()))

                    val label = textMeasurer.measure("${i + 1}", badgeStyle)
                    val pad = 4.dp.toPx()
                    val bw = label.size.width + pad * 2
                    val bh = label.size.height.toFloat()
                    val bx = left.coerceIn(0f, (size.width - bw).coerceAtLeast(0f))
                    val by = top.coerceIn(0f, (size.height - bh).coerceAtLeast(0f))
                    drawRect(MarkColor, Offset(bx, by), Size(bw, bh))
                    drawText(label, topLeft = Offset(bx + pad, by))
                }
            }
        }
    }
}

/** A path BitmapFactory/Coil can decode (the JPEG proxy for TIFF/DNG masters). */
private fun LeafSegment.displayPath(): String {
    val p = imagePath.lowercase()
    val ok = p.endsWith(".jpg") || p.endsWith(".jpeg") || p.endsWith(".png") || p.endsWith(".webp")
    return if (ok) imagePath else (thumbnailPath ?: imagePath)
}

private val dateFormat get() = SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault())

@Composable
private fun SummaryLine(session: LeafSession) {
    val method = ImagingMethod.fromName(session.imagingMethod).displayName
    val parts = listOf(method, session.treatment, session.fieldId, session.farmerId)
        .filter { it.isNotBlank() } + dateFormat.format(Date(session.createdAt))
    Text(
        parts.joinToString("  ·  "),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun NoticeCard(text: String) {
    val c = MaterialTheme.statusColors
    Surface(color = c.warningContainer, contentColor = c.onWarningContainer, shape = RoundedCornerShape(12.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Info, contentDescription = null)
            Spacer(Modifier.width(12.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun AnalyzingPlaceholder() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(12.dp))
            Text("Analyzing… you can leave this screen; the result is saved when it arrives.",
                style = MaterialTheme.typography.bodyMedium)
        }
        repeat(3) {
            Box(Modifier.fillMaxWidth().height(18.dp).shimmer())
        }
    }
}

@Composable
private fun DiagnosisCard(d: DiagnosisDisplay) {
    val c = MaterialTheme.statusColors
    val (container, content) = when (d.category) {
        "healthy" -> c.healthyContainer to c.onHealthyContainer
        DiagnosisLabels.INSUFFICIENT_EVIDENCE -> c.pendingContainer to c.onPendingContainer
        DiagnosisLabels.UNPARSEABLE -> c.issueContainer to c.onIssueContainer
        else -> c.warningContainer to c.onWarningContainer
    }
    var showRaw by remember(d.analyzedAt) { mutableStateOf(d.parseError != null) }

    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Assessment", style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            StatusChip(label = DiagnosisLabels.category(d.category), containerColor = container, contentColor = content)
            d.specificCondition?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }

            if (d.parseError != null) {
                Text("The model's reply could not be read as the expected JSON (${d.parseError}). " +
                    "The reply is shown verbatim below.", style = MaterialTheme.typography.bodyMedium)
            } else {
                LabeledRow("Nitrogen (visual)", DiagnosisLabels.nitrogen(d.nitrogenStatus))
                LabeledRow("Confidence", DiagnosisLabels.confidence(d.confidence))
                LabeledRow("Image quality", DiagnosisLabels.imageQuality(d.imageQuality))
                d.imageQualityNotes?.takeIf { it.isNotBlank() }?.let { BodyBlock(null, it) }
                d.visualFeatures?.let { f ->
                    HorizontalDivider()
                    Text("Visual features", style = MaterialTheme.typography.labelLarge)
                    f.leafColor?.let { LabeledRow("Leaf color", it) }
                    f.chlorosisPattern?.let { LabeledRow("Yellowing pattern", DiagnosisLabels.chlorosisPattern(it)) }
                    f.chlorosisLocation?.let { LabeledRow("Where", it) }
                    f.lesions?.let { LabeledRow("Lesions", DiagnosisLabels.presence(it)) }
                    f.lesionDescription?.let { BodyBlock(null, it) }
                    f.necrosis?.let { LabeledRow("Dead tissue", DiagnosisLabels.presence(it)) }
                    f.affectedAreaPercent?.let { LabeledRow("Affected area (visual estimate)", "~$it%") }
                }
                if (d.symptomRegions.isNotEmpty()) {
                    BodyBlock("Marked areas", d.symptomRegions.mapIndexed { i, r -> "${i + 1}. ${r.label}" }
                        .joinToString("\n"))
                }
                d.observations?.takeIf { it.isNotBlank() }?.let { BodyBlock("Observations", it) }
                d.reasoning?.takeIf { it.isNotBlank() }?.let { BodyBlock("Reasoning", it) }
                if (d.alternatives.isNotEmpty()) {
                    BodyBlock("Alternatives considered", d.alternatives.joinToString("\n") { alt ->
                        "• " + DiagnosisLabels.category(alt.category) + (alt.why?.takeIf { it.isNotBlank() }?.let { ": $it" } ?: "")
                    })
                }
                d.wouldHelp?.takeIf { it.isNotBlank() }?.let { BodyBlock("Would help", it) }
            }

            HorizontalDivider()
            Text(
                "${d.modelId} · ${d.promptVersion} · ${ImagingMethod.fromName(d.imagingMethod).displayName} · " +
                    dateFormat.format(Date(d.analyzedAt)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            d.recordFileName?.let {
                Text("Record: $it", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = { showRaw = !showRaw }, contentPadding = PaddingValues(0.dp)) {
                Icon(if (showRaw) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text(if (showRaw) "Hide raw model output" else "Show raw model output")
            }
            AnimatedVisibility(showRaw) {
                SelectionContainer {
                    Text(
                        d.rawModelOutput.ifBlank { "(empty reply)" },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(8.dp))
                            .padding(8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LabeledRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun BodyBlock(title: String?, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        title?.let { Text(it, style = MaterialTheme.typography.labelLarge) }
        Text(body, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun CaptureDetails(session: LeafSession, segment: LeafSegment?) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Capture details", style = MaterialTheme.typography.titleMedium)
        LabeledRow("Imaging method", ImagingMethod.fromName(session.imagingMethod).displayName)
        LabeledRow("Treatment", session.treatment.ifBlank { "—" })
        LabeledRow("Leaf", session.leafNumber.toString())
        LabeledRow("Field ID", session.fieldId.ifBlank { "—" })
        LabeledRow("Farmer ID", session.farmerId.ifBlank { "—" })
        LabeledRow("Captured", dateFormat.format(Date(session.createdAt)))
        segment?.let { s ->
            if (s.width > 0) LabeledRow("Resolution", "${s.width} × ${s.height}")
            s.iso?.let { LabeledRow("ISO", it.toString()) }
            s.shutterSpeed?.let { ns ->
                val sec = ns / 1_000_000_000.0
                LabeledRow("Shutter", if (sec >= 1) "%.1f s".format(sec) else "1/${(1 / sec).toInt()} s")
            }
        }
        LabeledRow("Location", "Not collected")
        LabeledRow("Session ID", session.id.take(8))
    }
}
