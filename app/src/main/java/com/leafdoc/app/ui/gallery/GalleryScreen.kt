package com.leafdoc.app.ui.gallery

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.leafdoc.app.data.local.SessionWithCover
import com.leafdoc.app.data.model.LeafSession
import com.leafdoc.app.ui.components.DiagnosisStatusChip
import com.leafdoc.app.ui.components.EmptyState
import com.leafdoc.app.ui.components.rememberLeafHaptics
import com.leafdoc.app.ui.components.shimmer
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(
    onNavigateBack: () -> Unit,
    onNavigateToSession: (String) -> Unit,
    viewModel: GalleryViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val selectedSessions by viewModel.selectedSessions.collectAsStateWithLifecycle()
    val isSelectionMode by viewModel.isSelectionMode.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val batch by viewModel.batch.collectAsStateWithLifecycle()
    val batchPending by viewModel.batchPending.collectAsStateWithLifecycle()
    var showBatchConfirm by remember { mutableStateOf(false) }
    var showDeleteConfirmation by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val haptics = rememberLeafHaptics()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    // System back leaves selection mode first, instead of leaving the screen.
    BackHandler(enabled = isSelectionMode) { viewModel.clearSelection() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                scrollBehavior = scrollBehavior,
                colors = if (isSelectionMode) {
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        scrolledContainerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                } else {
                    TopAppBarDefaults.topAppBarColors()
                },
                title = {
                    Text(if (isSelectionMode) "${selectedSessions.size} selected" else "Gallery")
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (isSelectionMode) viewModel.clearSelection() else onNavigateBack()
                    }) {
                        Icon(
                            imageVector = if (isSelectionMode) Icons.Default.Close else Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = if (isSelectionMode) "Clear selection" else "Back"
                        )
                    }
                },
                actions = {
                    if (isSelectionMode) {
                        IconButton(onClick = { viewModel.selectAll() }) {
                            Icon(Icons.Default.SelectAll, contentDescription = "Select all")
                        }
                        IconButton(onClick = { showDeleteConfirmation = true }) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Delete",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    } else if (!batch.running) {
                        TextButton(onClick = { viewModel.countBatch(); showBatchConfirm = true }) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Diagnose all")
                        }
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            if (batch.running) {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Diagnosing ${minOf(batch.done + 1, batch.total)} of ${batch.total}" +
                                    (if (batch.failed > 0) " · ${batch.failed} failed" else ""),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = viewModel::stopBatch) { Text("Stop") }
                        }
                        batch.current?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { if (batch.total == 0) 0f else batch.done.toFloat() / batch.total },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            "Keep the phone on and the app open. You can browse results meanwhile.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }
            FilterRow(selected = filter, onSelect = viewModel::setFilter)

            when (val s = state) {
                GalleryState.Loading -> SkeletonGrid()
                is GalleryState.Content -> if (s.items.isEmpty()) {
                    EmptyState(
                        icon = Icons.Default.PhotoLibrary,
                        title = if (filter == GalleryFilter.ALL) "No sessions yet" else "Nothing here",
                        body = if (filter == GalleryFilter.ALL) {
                            "Capture a leaf and it will show up here."
                        } else {
                            "No sessions match the \"${filter.displayName}\" filter."
                        },
                        actionLabel = if (filter == GalleryFilter.ALL) "Start capturing" else "Show all",
                        onAction = {
                            if (filter == GalleryFilter.ALL) onNavigateBack()
                            else viewModel.setFilter(GalleryFilter.ALL)
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 160.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .nestedScroll(scrollBehavior.nestedScrollConnection),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(
                            items = s.items,
                            key = { it.session.id },
                            contentType = { "session" }
                        ) { item ->
                            SessionCard(
                                item = item,
                                isSelected = item.session.id in selectedSessions,
                                isSelectionMode = isSelectionMode,
                                onClick = {
                                    if (isSelectionMode) viewModel.toggleSessionSelection(item.session.id)
                                    else onNavigateToSession(item.session.id)
                                },
                                onLongClick = {
                                    haptics.longPress()
                                    viewModel.toggleSessionSelection(item.session.id)
                                },
                                modifier = Modifier.animateItem()
                            )
                        }
                    }
                }
            }
        }
    }

    if (showBatchConfirm) {
        val n = batchPending
        AlertDialog(
            onDismissRequest = { showBatchConfirm = false },
            icon = { Icon(Icons.Default.AutoAwesome, contentDescription = null) },
            title = { Text("Diagnose all captures?") },
            text = {
                Text(
                    when (n) {
                        null -> "Counting…"
                        0 -> "Nothing to do: every capture already has its runs with the current model and prompt."
                        else -> "$n run(s) to do, one after another. Group TEST is skipped; the first GROWN capture " +
                            "of each leaf and method gets a repeat run. Runs already saved are not repeated."
                    }
                )
            },
            confirmButton = {
                Button(
                    enabled = (n ?: 0) > 0,
                    onClick = { viewModel.startBatch(); showBatchConfirm = false }
                ) { Text("Start") }
            },
            dismissButton = {
                TextButton(onClick = { showBatchConfirm = false }) { Text("Cancel") }
            }
        )
    }

    LaunchedEffect(batch.finishedMessage) {
        batch.finishedMessage?.let {
            snackbarHostState.showSnackbar(it, withDismissAction = true, duration = SnackbarDuration.Long)
            viewModel.clearBatchMessage()
        }
    }

    if (showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { if (!uiState.isDeleting) showDeleteConfirmation = false },
            icon = { Icon(Icons.Default.DeleteForever, contentDescription = null) },
            title = { Text("Delete ${selectedSessions.size} session(s)?") },
            text = { Text("Images and diagnoses stored in the app will be removed. Files already exported to your gallery are kept.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteSelectedSessions()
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

    LaunchedEffect(uiState.message) {
        uiState.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }
    LaunchedEffect(uiState.error) {
        uiState.error?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearError()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterRow(selected: GalleryFilter, onSelect: (GalleryFilter) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        GalleryFilter.entries.forEach { option ->
            FilterChip(
                selected = option == selected,
                onClick = { onSelect(option) },
                label = { Text(option.displayName) },
                leadingIcon = if (option == selected) {
                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                } else null
            )
        }
    }
}

@Composable
private fun SkeletonGrid() {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 160.dp),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        userScrollEnabled = false
    ) {
        items(6) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.8f)
                    .clip(MaterialTheme.shapes.large)
                    .shimmer()
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SessionCard(
    item: SessionWithCover,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val session: LeafSession = item.session
    val dateFormat = remember { SimpleDateFormat("MMM d · HH:mm", Locale.getDefault()) }
    val scale by animateFloatAsState(
        targetValue = if (isSelected) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 500f),
        label = "cardScale"
    )
    val shape = MaterialTheme.shapes.large
    val placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceContainerHigh)

    ElevatedCard(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(0.8f)
            .scale(scale)
            .then(
                if (isSelected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape)
                else Modifier
            )
            .clip(shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = shape
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (item.coverPath != null) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(item.coverPath)
                        .crossfade(true)
                        .build(),
                    contentDescription = "Leaf ${session.leafNumber}",
                    placeholder = placeholder,
                    error = placeholder,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Eco,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                }
            }

            DiagnosisStatusChip(
                status = session.diagnosisStatus,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
            )

            androidx.compose.animation.AnimatedVisibility(
                visible = isSelectionMode,
                enter = fadeIn() + scaleIn(),
                exit = fadeOut() + scaleOut(),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primary
                            else Color.Black.copy(alpha = 0.35f)
                        )
                        .border(2.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Selected",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Caption on a gradient scrim so text stays legible over any photo.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.75f)
                        )
                    )
                    .padding(start = 12.dp, end = 12.dp, top = 28.dp, bottom = 10.dp)
            ) {
                Text(
                    text = "Leaf #${session.leafNumber}",
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = buildString {
                        append(dateFormat.format(Date(session.createdAt)))
                        append(" · ")
                        append(session.segmentCount)
                        append(if (session.segmentCount == 1) " frame" else " frames")
                    },
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (session.farmerId.isNotEmpty()) {
                    Text(
                        text = session.farmerId,
                        color = Color.White.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
