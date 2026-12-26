package com.evernerve.picsift.core.designsystem

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat

/**
 * The few moments that deserve to be felt, named by what they mean.
 *
 * Few on purpose: a vibration on every tap stops carrying information. The compat constants fall
 * back to the nearest older effect on phones that lack the newer ones.
 */
class Haptics(private val view: View) {
    /** The drag has gone far enough that letting go will count. */
    fun threshold() = perform(HapticFeedbackConstantsCompat.GESTURE_THRESHOLD_ACTIVATE)

    /** Dragged back: letting go will no longer count. */
    fun release() = perform(HapticFeedbackConstantsCompat.GESTURE_THRESHOLD_DEACTIVATE)

    /** A small change of state: a tab, a switch, a photo added to a collage. */
    fun tick() = perform(HapticFeedbackConstantsCompat.CLOCK_TICK)

    /** Something is finished: a month, a trip to the trash. */
    fun confirm() = perform(HapticFeedbackConstantsCompat.CONFIRM)

    private fun perform(constant: Int) {
        ViewCompat.performHapticFeedback(view, constant)
    }
}

@Composable
fun rememberHaptics(): Haptics {
    val view = LocalView.current
    return remember(view) { Haptics(view) }
}
