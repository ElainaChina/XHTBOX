package io.github.sadami3066.sora.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import io.github.sadami3066.sora.design.LocalDdHapticsEnabled

val LocalHapticsEnabled = LocalDdHapticsEnabled

@Composable
fun rememberHapticFeedback(): (HapticFeedbackType) -> Unit {
    val enabled = LocalHapticsEnabled.current
    val haptic = LocalHapticFeedback.current
    return remember(enabled, haptic) {
        { type -> if (enabled) haptic.performHapticFeedback(type) }
    }
}
