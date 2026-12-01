package com.leafdoc.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Semantic colors for diagnosis/health states. Use these instead of raw Color.Green/Red so
 * status reads correctly (and with enough contrast) on both light and dark surfaces.
 */
@Immutable
data class StatusColors(
    val healthy: Color,
    val onHealthy: Color,
    val healthyContainer: Color,
    val onHealthyContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val issue: Color,
    val onIssue: Color,
    val issueContainer: Color,
    val onIssueContainer: Color,
    val info: Color,
    val onInfo: Color,
    val infoContainer: Color,
    val onInfoContainer: Color,
    val pending: Color,
    val onPending: Color,
    val pendingContainer: Color,
    val onPendingContainer: Color,
)

internal val LightStatusColors = StatusColors(
    healthy = Color(0xFF2E7D32), onHealthy = Color.White,
    healthyContainer = Color(0xFFB7F2B0), onHealthyContainer = Color(0xFF002106),
    warning = Color(0xFF8A5300), onWarning = Color.White,
    warningContainer = Color(0xFFFFDCBE), onWarningContainer = Color(0xFF2C1600),
    issue = Color(0xFFBA1A1A), onIssue = Color.White,
    issueContainer = Color(0xFFFFDAD6), onIssueContainer = Color(0xFF410002),
    info = Color(0xFF1D5FA6), onInfo = Color.White,
    infoContainer = Color(0xFFD5E3FF), onInfoContainer = Color(0xFF001C3B),
    pending = Color(0xFF5F6B5C), onPending = Color.White,
    pendingContainer = Color(0xFFE0E4DA), onPendingContainer = Color(0xFF191D17),
)

internal val DarkStatusColors = StatusColors(
    healthy = Color(0xFF8CD78A), onHealthy = Color(0xFF00390F),
    healthyContainer = Color(0xFF0F5223), onHealthyContainer = Color(0xFFB7F2B0),
    warning = Color(0xFFFFB870), onWarning = Color(0xFF4A2800),
    warningContainer = Color(0xFF693C00), onWarningContainer = Color(0xFFFFDCBE),
    issue = Color(0xFFFFB4AB), onIssue = Color(0xFF690005),
    issueContainer = Color(0xFF93000A), onIssueContainer = Color(0xFFFFDAD6),
    info = Color(0xFFA7C8FF), onInfo = Color(0xFF003060),
    infoContainer = Color(0xFF004788), onInfoContainer = Color(0xFFD5E3FF),
    pending = Color(0xFFC2C9BD), onPending = Color(0xFF2C322A),
    pendingContainer = Color(0xFF32362F), onPendingContainer = Color(0xFFE0E4DA),
)

val LocalStatusColors = staticCompositionLocalOf { LightStatusColors }

/** `MaterialTheme.statusColors.healthy` etc. */
val MaterialTheme.statusColors: StatusColors
    @Composable
    @ReadOnlyComposable
    get() = LocalStatusColors.current
