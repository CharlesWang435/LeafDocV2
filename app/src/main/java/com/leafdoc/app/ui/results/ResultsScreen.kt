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
    val regionColors by viewModel.regionColors.collectAsStateWithLifecycle()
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

    val fieldLabels by viewModel.fieldLabels.collectAsStateWithLifecycle()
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
                    "AI diagnosis is not configured in this build (no OpenAI API key). Captures still save normally."
                )
            }

            sess?.let { DiagnosisStatusChip(status = it.diagnosisStatus) }

            when {
                analyzing -> AnalyzingPlaceholder()
                diagnosis != null -> DiagnosisCard(diagnosis!!, regionColors)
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
            CaptureDetails(sess, segments.firstOrNull(), fieldLabels)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiagnosisCard(d: DiagnosisDisplay, regionColors: List<Int>) {
    val c = MaterialTheme.statusColors
    val (container, content, icon) = when (d.category) {
        "healthy" -> Triple(c.healthyContainer, c.onHealthyContainer, Icons.Default.CheckCircle)
        DiagnosisLabels.INSUFFICIENT_EVIDENCE -> Triple(c.pendingContainer, c.onPendingContainer, Icons.Default.HelpOutline)
        DiagnosisLabels.UNPARSEABLE -> Triple(c.issueContainer, c.onIssueContainer, Icons.Default.ErrorOutline)
        "disease" -> Triple(c.issueContainer, c.onIssueContainer, Icons.Default.Coronavirus)
        else -> Triple(c.warningContainer, c.onWarningContainer, Icons.Default.Warning)
    }
    var showDetails by remember(d.analyzedAt) { mutableStateOf(d.parseError != null) }

    ElevatedCard(Modifier.fillMaxWidth()) {
        // ---- Headline: category on its own color ----
        Surface(color = container, contentColor = content, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(36.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("AI assessment", style = MaterialTheme.typography.labelMedium)
                    Text(DiagnosisLabels.category(d.category), style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold)
                    d.specificCondition?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (d.parseError != null) {
                Text("The model's reply could not be read as the expected JSON (${d.parseError}). " +
                    "The reply is shown verbatim under Details.", style = MaterialTheme.typography.bodyMedium)
            } else {
                NitrogenScale(d.nitrogenStatus)
                ConfidenceMeter(d.confidence)
                d.visualFeatures?.affectedAreaPercent?.let { AffectedAreaBar(it) }

                // Quick-read chips
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    QualityChip(d.imageQuality)
                    d.visualFeatures?.chlorosisPattern?.let {
                        FactChip("Yellowing", DiagnosisLabels.chlorosisPattern(it), if (it == "none") Tone.Good else Tone.Warn)
                    }
                    d.visualFeatures?.lesions?.let {
                        FactChip("Lesions", DiagnosisLabels.presence(it), presenceTone(it))
                    }
                    d.visualFeatures?.necrosis?.let {
                        FactChip("Dead tissue", DiagnosisLabels.presence(it), presenceTone(it))
                    }
                }

                if (d.symptomRegions.isNotEmpty()) MarkedAreasLegend(d.symptomRegions, regionColors)

                if (d.alternatives.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Also considered", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            d.alternatives.forEach { alt ->
                                SuggestionChip(onClick = {}, label = { Text(DiagnosisLabels.category(alt.category)) })
                            }
                        }
                    }
                }
            }

            // ---- Everything long goes behind "Show details" ----
            HorizontalDivider()
            TextButton(onClick = { showDetails = !showDetails }, contentPadding = PaddingValues(0.dp)) {
                Icon(if (showDetails) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text(if (showDetails) "Hide details" else "Show details: observations, reasoning, raw output")
            }
            AnimatedVisibility(showDetails) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    d.observations?.takeIf { it.isNotBlank() }?.let { BodyBlock("Observations", it) }
                    d.reasoning?.takeIf { it.isNotBlank() }?.let { BodyBlock("Reasoning", it) }
                    d.visualFeatures?.let { f ->
                        f.leafColor?.let { BodyBlock("Leaf color", it) }
                        f.chlorosisLocation?.let { BodyBlock("Where the yellowing is", it) }
                        f.lesionDescription?.let { BodyBlock("Lesions", it) }
                    }
                    d.imageQualityNotes?.takeIf { it.isNotBlank() }?.let { BodyBlock("Image quality notes", it) }
                    if (d.alternatives.any { !it.why.isNullOrBlank() }) {
                        BodyBlock("Why the alternatives", d.alternatives.joinToString("\n") { alt ->
                            "• " + DiagnosisLabels.category(alt.category) + (alt.why?.takeIf { it.isNotBlank() }?.let { ": $it" } ?: "")
                        })
                    }
                    d.wouldHelp?.takeIf { it.isNotBlank() }?.let { BodyBlock("What would help", it) }
                    d.inputNormalization?.let { BodyBlock("Backlight correction", it) }
                    Text(
                        "${d.modelId} · ${d.promptVersion} · ${ImagingMethod.fromName(d.imagingMethod).displayName} · " +
                            dateFormat.format(Date(d.analyzedAt)) + (d.recordFileName?.let { "\nRecord: $it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("Raw model output", style = MaterialTheme.typography.labelLarge)
                    SelectionContainer {
                        Text(
                            d.rawModelOutput.ifBlank { "(empty reply)" },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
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
}

private enum class Tone { Good, Warn, Bad, Neutral }

@Composable
private fun toneColors(t: Tone): Pair<Color, Color> {
    val c = MaterialTheme.statusColors
    return when (t) {
        Tone.Good -> c.healthyContainer to c.onHealthyContainer
        Tone.Warn -> c.warningContainer to c.onWarningContainer
        Tone.Bad -> c.issueContainer to c.onIssueContainer
        Tone.Neutral -> c.pendingContainer to c.onPendingContainer
    }
}

private fun presenceTone(v: String) = when (v) {
    "none" -> Tone.Good
    "present" -> Tone.Bad
    else -> Tone.Neutral
}

/** Adequate → Mild → Severe as a three-step scale; the model's answer is the filled step. */
@Composable
private fun NitrogenScale(status: String) {
    val c = MaterialTheme.statusColors
    val steps = listOf(
        Triple("adequate", "Adequate", c.healthy),
        Triple("mild_deficiency", "Mild", c.warning),
        Triple("severe_deficiency", "Severe", c.issue)
    )
    val unknown = steps.none { it.first == status }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Nitrogen status (visual)", style = MaterialTheme.typography.labelLarge)
            Text(DiagnosisLabels.nitrogen(status), style = MaterialTheme.typography.labelLarge,
                color = if (unknown) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            steps.forEach { (key, label, color) ->
                val selected = key == status
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(if (selected) 14.dp else 8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(
                                when {
                                    selected -> color
                                    unknown -> MaterialTheme.colorScheme.surfaceContainerHighest
                                    else -> color.copy(alpha = 0.22f)
                                }
                            )
                    )
                    Text(label, style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (unknown) {
            Text("The model could not judge nitrogen from this image.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Low / medium / high as 1–3 filled bars. A coarse label, not a probability. */
@Composable
private fun ConfidenceMeter(confidence: String) {
    val filled = when (confidence) { "low" -> 1; "medium" -> 2; "high" -> 3; else -> 0 }
    val color = MaterialTheme.statusColors.info
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Confidence", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
            (1..3).forEach { i ->
                Box(
                    Modifier
                        .width(10.dp)
                        .height((6 + i * 5).dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (i <= filled) color else MaterialTheme.colorScheme.surfaceContainerHighest)
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(DiagnosisLabels.confidence(confidence).ifBlank { "-" }, style = MaterialTheme.typography.labelLarge)
    }
}

/** The model's visual estimate of the share of visible leaf tissue with symptoms. */
@Composable
private fun AffectedAreaBar(percent: Int) {
    val c = MaterialTheme.statusColors
    val color = when {
        percent < 10 -> c.healthy
        percent < 35 -> c.warning
        else -> c.issue
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Affected leaf area (model's estimate)", style = MaterialTheme.typography.labelLarge)
            Text("$percent%", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(percent.coerceIn(0, 100) / 100f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(5.dp))
                    .background(color)
            )
        }
    }
}

@Composable
private fun QualityChip(quality: String) {
    val tone = when (quality) { "good" -> Tone.Good; "limited" -> Tone.Warn; "unusable" -> Tone.Bad; else -> Tone.Neutral }
    FactChip("Image", DiagnosisLabels.imageQuality(quality).ifBlank { "-" }, tone)
}

@Composable
private fun FactChip(label: String, value: String, tone: Tone) {
    val (bg, fg) = toneColors(tone)
    Surface(color = bg, contentColor = fg, shape = RoundedCornerShape(8.dp)) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text(value, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Numbered like the boxes on the photo, each with the photo's mean color inside that box. */
@Composable
private fun MarkedAreasLegend(regions: List<SymptomRegion>, colors: List<Int>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Marked areas", style = MaterialTheme.typography.labelLarge)
        regions.forEachIndexed { i, r ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(22.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MarkColor),
                    contentAlignment = Alignment.Center
                ) {
                    Text("${i + 1}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(8.dp))
                colors.getOrNull(i)?.let { argb ->
                    Box(
                        Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(argb))
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Text(r.label.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (colors.isNotEmpty()) {
            Text("Color swatch = the photo's average color inside each box.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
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
private fun CaptureDetails(
    session: LeafSession,
    segment: LeafSegment?,
    labels: com.leafdoc.app.data.preferences.FieldLabels
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Capture details", style = MaterialTheme.typography.titleMedium)
        LabeledRow("Imaging method", ImagingMethod.fromName(session.imagingMethod).displayName)
        LabeledRow(labels.treatment, session.treatment.ifBlank { "—" })
        LabeledRow("Leaf", session.leafNumber.toString())
        LabeledRow(labels.field, session.fieldId.ifBlank { "—" })
        LabeledRow(labels.farmer, session.farmerId.ifBlank { "—" })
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
