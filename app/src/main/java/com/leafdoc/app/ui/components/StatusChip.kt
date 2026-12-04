package com.leafdoc.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.leafdoc.app.data.model.DiagnosisStatus
import com.leafdoc.app.ui.theme.statusColors

/** Tonal chip showing a session's AI diagnosis status. */
@Composable
fun DiagnosisStatusChip(
    status: DiagnosisStatus,
    modifier: Modifier = Modifier
) {
    val c = MaterialTheme.statusColors
    val (container, content, icon, label) = when (status) {
        DiagnosisStatus.PENDING -> ChipStyle(c.pendingContainer, c.onPendingContainer, Icons.Default.Schedule, "Not analyzed")
        DiagnosisStatus.UPLOADING -> ChipStyle(c.infoContainer, c.onInfoContainer, Icons.Default.CloudUpload, "Uploading")
        DiagnosisStatus.PROCESSING -> ChipStyle(c.infoContainer, c.onInfoContainer, Icons.Default.Sync, "Analyzing")
        DiagnosisStatus.COMPLETED -> ChipStyle(c.healthyContainer, c.onHealthyContainer, Icons.Default.CheckCircle, "Analyzed")
        DiagnosisStatus.FAILED -> ChipStyle(c.issueContainer, c.onIssueContainer, Icons.Default.Error, "Failed")
    }
    StatusChip(label = label, icon = icon, containerColor = container, contentColor = content, modifier = modifier)
}

/**
 * Tonal chip for a LeafStudio calibration QC status (PASS / WARN / FAIL / ERROR, as stored on
 * the segment), or "Calibrating" while it runs.
 */
@Composable
fun CalibrationStatusChip(
    status: String?,
    modifier: Modifier = Modifier,
    calibrating: Boolean = false
) {
    val c = MaterialTheme.statusColors
    val style = when {
        calibrating -> ChipStyle(c.infoContainer, c.onInfoContainer, Icons.Default.Sync, "Calibrating")
        status == "PASS" -> ChipStyle(c.healthyContainer, c.onHealthyContainer, Icons.Default.CheckCircle, "Calibrated")
        status == "WARN" -> ChipStyle(c.warningContainer, c.onWarningContainer, Icons.Default.Warning, "Calibrated · check")
        status == "FAIL" -> ChipStyle(c.issueContainer, c.onIssueContainer, Icons.Default.Error, "Calibration failed")
        status == "ERROR" -> ChipStyle(c.issueContainer, c.onIssueContainer, Icons.Default.Error, "Not calibrated")
        else -> ChipStyle(c.pendingContainer, c.onPendingContainer, Icons.Default.Schedule, "Not calibrated")
    }
    StatusChip(label = style.label, icon = style.icon, containerColor = style.container, contentColor = style.content, modifier = modifier)
}

@Composable
fun StatusChip(
    label: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    Surface(
        modifier = modifier,
        color = containerColor,
        contentColor = contentColor,
        shape = MaterialTheme.shapes.small
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp))
            }
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

private data class ChipStyle(
    val container: Color,
    val content: Color,
    val icon: ImageVector,
    val label: String
)
