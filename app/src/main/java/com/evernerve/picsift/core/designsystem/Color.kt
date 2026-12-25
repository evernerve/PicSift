package com.evernerve.picsift.core.designsystem

import androidx.compose.ui.graphics.Color

/**
 * PicSift palette: AMOLED dark-first with an electric accent.
 *
 * Semantic colours (Keep / Delete / Skip / Trim) are fixed constants and are never derived
 * from the wallpaper. Their meaning must be identical on every device and in every theme --
 * a dynamic palette that shifted "keep" toward "delete" would be actively dangerous.
 */
object PicSiftColors {
    // Surfaces. Note Surface is literally #000000 so OLED pixels are off, but cards sit at
    // a 5% lift -- pure-black cards on a pure-black background have no discernible edge.
    val Surface = Color(0xFF000000)
    val SurfaceContainer = Color(0xFF0D0D0F)
    val SurfaceHigh = Color(0xFF16161A)
    val Outline = Color(0xFF2A2A30)

    val OnSurface = Color(0xFFF2F2F5)
    val OnSurfaceVariant = Color(0xFF9A9AA5)

    val Accent = Color(0xFF00E5A0)   // electric mint
    val Keep = Color(0xFF00E5A0)     // keep == forward motion, same mint
    val Delete = Color(0xFFFF4D6D)   // rose: hot, but not alarm-red
    val Skip = Color(0xFFFFB93D)     // amber: the undecided pile
    val Trim = Color(0xFF7C5CFF)     // violet: the edit affordance

    /** Slightly-off-black alternative. Pure black plus spring motion smears on some OLED
     *  panels; this is the escape hatch, exposed as a setting rather than a code change. */
    val SurfaceDim = Color(0xFF0A0A0C)
}
