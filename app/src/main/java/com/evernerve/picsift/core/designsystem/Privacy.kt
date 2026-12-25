package com.evernerve.picsift.core.designsystem

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext

/**
 * Privacy mode: drops the screen to near-black instantly and hides identifying text.
 *
 * The brightness is set on this window only, not the system setting. That matters — a system-wide
 * change would persist after the app closed and would need a permission most people would rightly
 * refuse. A window attribute is scoped, needs no permission, and Android restores the normal
 * brightness the moment PicSift loses focus.
 *
 * 8% rather than 0%: fully dark would make the app unusable, and the goal is that *you* can still
 * see your photos while the person beside you cannot make them out.
 */
private const val PRIVACY_BRIGHTNESS = 0.08f

@Composable
fun PrivacyBrightness(enabled: Boolean) {
    val context = LocalContext.current
    DisposableEffect(enabled, context) {
        val activity = context.findActivity()
        if (activity != null && enabled) {
            activity.setWindowBrightness(PRIVACY_BRIGHTNESS)
        }
        onDispose {
            // Always hand brightness back. Leaving a window pinned dark after the user has moved on
            // looks exactly like a broken screen.
            activity?.setWindowBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
        }
    }
}

private fun Activity.setWindowBrightness(value: Float) {
    window?.let { w ->
        w.attributes = w.attributes.apply { screenBrightness = value }
    }
}

/** Compose's LocalContext can be a wrapper, so the Activity has to be unwrapped rather than cast. */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
