package com.leafdoc.app.ui.dashboard

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.leafdoc.app.ui.components.shimmer
import com.leafdoc.app.ui.theme.NumericStyle
import com.leafdoc.app.ui.theme.statusColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    onNavigateBack: () -> Unit,
    viewModel: DashboardViewModel = hiltViewModel()
) {
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text("Overview") },
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val s = stats
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Sessions", s?.totalSessions, Icons.Default.PhotoLibrary, Modifier.weight(1f))
                StatCard("Today", s?.capturedToday, Icons.Default.Today, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Frames", s?.totalFrames, Icons.Default.Layers, Modifier.weight(1f))
                StatCard("Diagnosed", s?.diagnosed, Icons.Default.Science, Modifier.weight(1f))
            }

            SectionCard(title = "Leaf health", icon = Icons.Default.Eco) {
                if (s == null) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(12.dp)
                            .clip(CircleShape)
                            .shimmer()
                    )
                } else {
                    HealthBar(healthy = s.healthy, issues = s.issues)
                }
            }

            SectionCard(title = "Diagnosis status", icon = Icons.Default.Insights) {
                InfoLine("Not analyzed yet", s?.pendingDiagnosis)
                InfoLine("Completed", s?.diagnosed)
                if ((s?.failedDiagnosis ?: 0) > 0) InfoLine("Failed", s?.failedDiagnosis)
            }

            SectionCard(title = "Storage & coverage", icon = Icons.Default.Storage) {
                InfoLine("Fields covered", s?.uniqueFields)
                InfoLine("Storage used", s?.let { formatBytes(it.storageBytes) })
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun HealthBar(healthy: Int, issues: Int) {
    val status = MaterialTheme.statusColors
    val total = healthy + issues
    if (total == 0) {
        Text(
            "No diagnoses yet. Run an AI diagnosis from a session to see leaf health here.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    val target = healthy.toFloat() / total
    val fraction by animateFloatAsState(target, tween(700), label = "healthFraction")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(14.dp)
            .clip(CircleShape)
    ) {
        if (fraction > 0f) {
            Box(Modifier.weight(fraction).fillMaxHeight().background(status.healthy))
        }
        if (fraction < 1f) {
            Box(Modifier.weight(1f - fraction).fillMaxHeight().background(status.issue))
        }
    }
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        LegendDot(status.healthy, "Healthy", healthy)
        LegendDot(status.issue, "Issues", issues)
    }
}

@Composable
private fun StatCard(label: String, value: Int?, icon: ImageVector, modifier: Modifier = Modifier) {
    val animated by animateIntAsState(value ?: 0, tween(600), label = "stat-$label")
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = MaterialTheme.shapes.large
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.padding(8.dp).size(20.dp))
            }
            Spacer(Modifier.height(12.dp))
            if (value == null) {
                Box(
                    Modifier
                        .size(width = 56.dp, height = 32.dp)
                        .clip(MaterialTheme.shapes.small)
                        .shimmer()
                )
            } else {
                Text(
                    animated.toString(),
                    style = MaterialTheme.typography.headlineMedium.merge(NumericStyle)
                )
            }
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SectionCard(title: String, icon: ImageVector, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = MaterialTheme.shapes.large
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun InfoLine(label: String, value: Any?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (value == null) {
            Box(Modifier.size(width = 40.dp, height = 18.dp).clip(MaterialTheme.shapes.extraSmall).shimmer())
        } else {
            Text(value.toString(), style = MaterialTheme.typography.titleMedium.merge(NumericStyle))
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String, count: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(6.dp))
        Text("$label $count", style = MaterialTheme.typography.labelLarge)
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    bytes < 1024L * 1024 * 1024 -> "${bytes / (1024 * 1024)} MB"
    else -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
}
