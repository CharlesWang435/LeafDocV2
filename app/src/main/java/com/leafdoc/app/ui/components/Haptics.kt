package com.leafdoc.app.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/** Small wrapper over View haptics, so screens don't each re-implement API-level fallbacks. */
@Stable
class LeafHaptics internal constructor(private val view: View, private val enabled: Boolean) {
    fun confirm() = perform(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
        else HapticFeedbackConstants.VIRTUAL_KEY
    )

    fun reject() = perform(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.REJECT
        else HapticFeedbackConstants.LONG_PRESS
    )

    fun longPress() = perform(HapticFeedbackConstants.LONG_PRESS)

    fun tick() = perform(HapticFeedbackConstants.CLOCK_TICK)

    private fun perform(constant: Int) {
        if (enabled) view.performHapticFeedback(constant)
    }
}

@Composable
fun rememberLeafHaptics(enabled: Boolean = true): LeafHaptics {
    val view = LocalView.current
    return remember(view, enabled) { LeafHaptics(view, enabled) }
}
