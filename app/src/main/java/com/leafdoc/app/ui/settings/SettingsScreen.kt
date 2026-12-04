package com.leafdoc.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.runtime.saveable.rememberSaveable
import com.leafdoc.app.BuildConfig
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.leafdoc.app.data.model.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    onNavigateToAiSettings: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val cameraSettings by viewModel.cameraSettings.collectAsStateWithLifecycle()
    val exportSettings by viewModel.exportSettings.collectAsStateWithLifecycle()
    val farmerId by viewModel.farmerId.collectAsStateWithLifecycle()
    val fieldId by viewModel.fieldId.collectAsStateWithLifecycle()
    val farmerIdOptions by viewModel.farmerIdOptions.collectAsStateWithLifecycle()
    val fieldIdOptions by viewModel.fieldIdOptions.collectAsStateWithLifecycle()
    val treatmentOptions by viewModel.treatmentOptions.collectAsStateWithLifecycle()
    val overlapPercentage by viewModel.overlapPercentage.collectAsStateWithLifecycle()
    val autoSaveSegments by viewModel.autoSaveSegments.collectAsStateWithLifecycle()
    val vibrateOnCapture by viewModel.vibrateOnCapture.collectAsStateWithLifecycle()
    val keepScreenOn by viewModel.keepScreenOn.collectAsStateWithLifecycle()
    val storageInfo by viewModel.storageInfo.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    // Midrib alignment settings
    val midribAlignmentEnabled by viewModel.midribAlignmentEnabled.collectAsStateWithLifecycle()
    val midribSearchTolerance by viewModel.midribSearchTolerance.collectAsStateWithLifecycle()
    val midribGuideEnabled by viewModel.midribGuideEnabled.collectAsStateWithLifecycle()
    val leafStudioCalibration by viewModel.leafStudioCalibration.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(uiState.message) {
        uiState.message?.let { snackbarHostState.showSnackbar(it); viewModel.clearMessage() }
    }
    LaunchedEffect(uiState.error) {
        uiState.error?.let { snackbarHostState.showSnackbar(it); viewModel.clearError() }
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            LargeTopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
        ) {
            // User Information Section
            SettingsSection(title = "User Information") {
                // Local state to prevent cursor jumping
                var farmerIdInput by remember { mutableStateOf(farmerId) }
                var fieldIdInput by remember { mutableStateOf(fieldId) }

                // Sync local state with flow state only when flow changes
                LaunchedEffect(farmerId) {
                    if (farmerIdInput != farmerId) {
                        farmerIdInput = farmerId
                    }
                }
                LaunchedEffect(fieldId) {
                    if (fieldIdInput != fieldId) {
                        fieldIdInput = fieldId
                    }
                }

                SettingsTextField(
                    label = "Default Farmer ID",
                    value = farmerIdInput,
                    onValueChange = {
                        farmerIdInput = it
                        viewModel.updateFarmerId(it)
                    },
                    icon = Icons.Default.Person
                )

                SettingsTextField(
                    label = "Default Field ID",
                    value = fieldIdInput,
                    onValueChange = {
                        fieldIdInput = it
                        viewModel.updateFieldId(it)
                    },
                    icon = Icons.Default.Landscape
                )
            }

            // Saved Lists Section — user-managed pick options for capture metadata
            SettingsSection(title = "Saved Lists") {
                Text(
                    text = "Create reusable options. During capture, tap a field to pick one (or type a one-off).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 4.dp)
                )
                EditableOptionList(
                    title = "Farmer IDs",
                    options = farmerIdOptions,
                    onAdd = { viewModel.addFarmerIdOption(it) },
                    onRemove = { viewModel.removeFarmerIdOption(it) }
                )
                EditableOptionList(
                    title = "Field IDs",
                    options = fieldIdOptions,
                    onAdd = { viewModel.addFieldIdOption(it) },
                    onRemove = { viewModel.removeFieldIdOption(it) }
                )
                EditableOptionList(
                    title = "Treatments",
                    options = treatmentOptions,
                    onAdd = { viewModel.addTreatmentOption(it) },
                    onRemove = { viewModel.removeTreatmentOption(it) }
                )
            }

            // AI Diagnosis Section
            SettingsSection(title = "AI Diagnosis") {
                SettingsNavigationRow(
                    label = "AI Provider & Prompts",
                    description = "Choose AI model and analysis type",
                    icon = Icons.Default.Psychology,
                    onClick = onNavigateToAiSettings
                )
            }

            // Camera Settings Section
            SettingsSection(title = "Camera") {
                // Capture Format (only formats viewable/analyzable in-app: JPEG, PNG.
                // TIFF and RAW are offered at export time, not capture.)
                val captureFormats = remember { CaptureFormat.entries.filter { it.isAvailable } }
                SettingsDropdown(
                    label = "Capture Format",
                    value = cameraSettings.captureFormat.displayName,
                    options = captureFormats.map { it.displayName },
                    onSelect = { index ->
                        viewModel.updateCaptureFormat(captureFormats[index])
                    },
                    icon = Icons.Default.Image
                )

                // Resolution
                SettingsDropdown(
                    label = "Default Resolution",
                    value = cameraSettings.resolution.displayName,
                    options = ResolutionMode.entries.map { it.displayName },
                    onSelect = { index ->
                        viewModel.updateResolution(ResolutionMode.entries[index])
                    },
                    icon = Icons.Default.HighQuality
                )

                // Grid Overlay
                SettingsDropdown(
                    label = "Grid Overlay",
                    value = cameraSettings.gridOverlay.displayName,
                    options = GridOverlayType.entries.map { it.displayName },
                    onSelect = { index ->
                        viewModel.updateGridOverlay(GridOverlayType.entries[index])
                    },
                    icon = Icons.Default.GridOn
                )
            }

            // LeafStudio lightbox calibration (experimental, off by default)
            SettingsSection(title = "LeafStudio lightbox") {
                SettingsSwitch(
                    label = "Calibrate captures",
                    description = "Experimental. Uses the lit diffuser around the leaf as a white reference: " +
                        "color-corrects and white-balances each photo, and measures leaf area from the " +
                        "145 × 135 mm window. Only for photos taken in the LeafStudio box.",
                    checked = leafStudioCalibration,
                    onCheckedChange = { viewModel.updateLeafStudioCalibration(it) },
                    icon = Icons.Default.Tune
                )
                if (leafStudioCalibration) {
                    HelpText("Keep the whole lit window in frame and avoid a blown-out diffuser (lower exposure about 1 EV if the app asks). RAW/DNG capture gives exact values; JPEG is approximate.")
                }
            }

            // Export Settings Section
            SettingsSection(title = "Export") {
                // Format
                SettingsDropdown(
                    label = "Default Format",
                    value = exportSettings.format.displayName,
                    options = ImageFormat.entries.map { it.displayName },
                    onSelect = { index ->
                        viewModel.updateExportFormat(ImageFormat.entries[index])
                    },
                    icon = Icons.Default.Image
                )

                // Export Mode
                SettingsDropdown(
                    label = "Default Export Mode",
                    value = exportSettings.exportMode.displayName,
                    options = ExportMode.entries.map { it.displayName },
                    onSelect = { index ->
                        viewModel.updateExportMode(ExportMode.entries[index])
                    },
                    icon = Icons.Default.PhotoLibrary
                )

                // Quality (for JPEG)
                if (exportSettings.format.supportsQuality) {
                    SettingsSlider(
                        label = "JPEG Quality",
                        value = exportSettings.quality.toFloat(),
                        valueRange = 50f..100f,
                        valueText = "${exportSettings.quality}%",
                        onValueChange = { viewModel.updateExportQuality(it.toInt()) }
                    )
                }

                // Export Location
                SettingsDropdown(
                    label = "Save Location",
                    value = exportSettings.exportLocation.displayName,
                    options = ExportLocation.entries.map { it.displayName },
                    onSelect = { index ->
                        viewModel.updateExportLocation(ExportLocation.entries[index])
                    },
                    icon = Icons.Default.Folder
                )

                // Include Metadata
                SettingsSwitch(
                    label = "Include EXIF Metadata",
                    checked = exportSettings.includeMetadata,
                    onCheckedChange = { viewModel.updateIncludeMetadata(it) },
                    icon = Icons.Default.Info
                )
            }

            // App Behavior Section
            SettingsSection(title = "Behavior") {
                SettingsSwitch(
                    label = "Vibrate on Capture",
                    checked = vibrateOnCapture,
                    onCheckedChange = { viewModel.updateVibrateOnCapture(it) },
                    icon = Icons.Default.Vibration
                )

                SettingsSwitch(
                    label = "Keep Screen On",
                    checked = keepScreenOn,
                    onCheckedChange = { viewModel.updateKeepScreenOn(it) },
                    icon = Icons.Default.Brightness7
                )

                SettingsSwitch(
                    label = "Auto-save Segments",
                    checked = autoSaveSegments,
                    onCheckedChange = { viewModel.updateAutoSaveSegments(it) },
                    icon = Icons.Default.Save
                )
            }

            // Storage Section
            SettingsSection(title = "Storage") {
                storageInfo?.let { info ->
                    StorageInfoRow(label = "Segments", value = info.formatSize(info.segmentsBytes))
                    StorageInfoRow(label = "Stitched Images", value = info.formatSize(info.stitchedBytes))
                    StorageInfoRow(label = "Thumbnails", value = info.formatSize(info.thumbnailBytes))
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    StorageInfoRow(label = "Total", value = info.formatSize(info.totalBytes), bold = true)
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedButton(
                    onClick = { viewModel.clearThumbnailCache() },
                    enabled = !uiState.isClearingCache,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    if (uiState.isClearingCache) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text("Clear Thumbnail Cache")
                }
            }

            // Advanced — specialist camera aids and the optional stitching workflow, collapsed
            // so the everyday settings above stay short.
            var showAdvanced by rememberSaveable { mutableStateOf(false) }
            SettingsSection(title = "Advanced") {
                SettingsNavigationRow(
                    label = if (showAdvanced) "Hide advanced options" else "Show advanced options",
                    description = "Histogram, focus peaking, zebras, stitching, midrib alignment",
                    icon = Icons.Default.Tune,
                    trailingIcon = if (showAdvanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    onClick = { showAdvanced = !showAdvanced }
                )
            }

            androidx.compose.animation.AnimatedVisibility(visible = showAdvanced) {
                Column {
                    SettingsSection(title = "Camera aids") {
                        SettingsSwitch(
                            label = "Show Histogram",
                            checked = cameraSettings.showHistogram,
                            onCheckedChange = { viewModel.updateShowHistogram(it) },
                            icon = Icons.Default.BarChart
                        )
                        SettingsSwitch(
                            label = "Focus Peaking",
                            checked = cameraSettings.showFocusPeaking,
                            onCheckedChange = { viewModel.updateShowFocusPeaking(it) },
                            icon = Icons.Default.CenterFocusStrong
                        )
                        SettingsSwitch(
                            label = "Zebra Stripes (Overexposure)",
                            checked = cameraSettings.showZebras,
                            onCheckedChange = { viewModel.updateShowZebras(it) },
                            icon = Icons.Default.Exposure
                        )
                        if (cameraSettings.showZebras) {
                            SettingsSlider(
                                label = "Zebra Threshold",
                                value = cameraSettings.zebraThreshold.toFloat(),
                                valueRange = 80f..100f,
                                valueText = "${cameraSettings.zebraThreshold}%",
                                onValueChange = { viewModel.updateZebraThreshold(it.toInt()) }
                            )
                        }
                    }

                    SettingsSection(title = "Stitching") {
                        SettingsSlider(
                            label = "Blend Overlap",
                            value = overlapPercentage.toFloat(),
                            valueRange = 5f..25f,
                            valueText = "$overlapPercentage%",
                            onValueChange = { viewModel.updateOverlapPercentage(it.toInt()) }
                        )
                        HelpText("Overlap region for blending between segments. 10-15% recommended for smooth transitions.")
                    }

                    SettingsSection(title = "Midrib Alignment") {
                        SettingsSwitch(
                            label = "Auto-Align Midrib",
                            description = "Automatically align leaf segments by detecting and matching the midrib (central vein)",
                            checked = midribAlignmentEnabled,
                            onCheckedChange = { viewModel.updateMidribAlignmentEnabled(it) },
                            icon = Icons.Default.AutoFixHigh
                        )
                        if (midribAlignmentEnabled) {
                            SettingsSlider(
                                label = "Search Tolerance",
                                value = midribSearchTolerance.toFloat(),
                                valueRange = 20f..80f,
                                valueText = "$midribSearchTolerance%",
                                onValueChange = { viewModel.updateMidribSearchTolerance(it.toInt()) }
                            )
                            HelpText("How much of the image height to search for the midrib. Higher values handle more vertical drift but may be slower.")
                        }
                        SettingsSwitch(
                            label = "Show Midrib Guide",
                            description = "Display a horizontal guide line on the camera preview to help align the leaf midrib",
                            checked = midribGuideEnabled,
                            onCheckedChange = { viewModel.updateMidribGuideEnabled(it) },
                            icon = Icons.Default.Straighten
                        )
                    }
                }
            }

            // About Section
            SettingsSection(title = "About") {
                SettingsInfoRow(
                    label = "Version",
                    value = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
                )
                SettingsInfoRow(
                    label = "Build",
                    value = BuildConfig.BUILD_TYPE.replaceFirstChar { it.uppercase() }
                )
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditableOptionList(
    title: String,
    options: List<String>,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit
) {
    var input by remember { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Spacer(modifier = Modifier.height(4.dp))

        if (options.isEmpty()) {
            Text(
                text = "No saved options yet",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                options.forEach { opt ->
                    InputChip(
                        selected = false,
                        onClick = { onRemove(opt) },
                        label = { Text(opt) },
                        trailingIcon = {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Remove $opt",
                                modifier = Modifier.size(InputChipDefaults.IconSize)
                            )
                        }
                    )
                }
            }
        }

        val submit = { if (input.isNotBlank()) { onAdd(input.trim()); input = "" } }
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            placeholder = { Text("Add ${title.lowercase().removeSuffix("s")}") },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            trailingIcon = {
                IconButton(onClick = submit, enabled = input.isNotBlank()) {
                    Icon(Icons.Default.Add, contentDescription = "Add")
                }
            },
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 8.dp, top = 20.dp, bottom = 8.dp)
        )
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(vertical = 8.dp), content = content)
        }
    }
}

@Composable
private fun SettingsSwitch(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    description: String? = null,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange
            )
        }
        if (description != null) {
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, start = if (icon != null) 40.dp else 0.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsDropdown(
    label: String,
    value: String,
    options: List<String>,
    onSelect: (Int) -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    var expanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = true }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.Default.ArrowDropDown,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )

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
                    },
                    leadingIcon = if (option == value) {
                        { Icon(Icons.Default.Check, contentDescription = null) }
                    } else null
                )
            }
        }
    }
}

@Composable
private fun SettingsSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueText: String,
    onValueChange: (Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun SettingsInfoRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
private fun HelpText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
    )
}

@Composable
private fun SettingsNavigationRow(
    label: String,
    description: String? = null,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    trailingIcon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Default.ChevronRight,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge
            )
            if (description != null) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Icon(
            imageVector = trailingIcon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun StorageInfoRow(
    label: String,
    value: String,
    bold: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal
        )
    }
}
