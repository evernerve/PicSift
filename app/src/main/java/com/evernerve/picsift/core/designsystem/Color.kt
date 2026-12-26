package com.evernerve.picsift.core.designsystem

import androidx.compose.ui.graphics.Color

/**
 * PicSift palette: a black stage, paper for text and buttons, and colour only where it means
 * something.
 *
 * Semantic colours (Keep / Delete / Skip / Trim) are fixed constants and are never derived
 * from the wallpaper. Their meaning must be identical on every device -- a dynamic palette that
 * shifted "keep" toward "delete" would be actively dangerous. For the same reason mint is not used
 * for ordinary buttons: if every button were mint, mint would stop meaning keep.
 */
object PicSiftColors {
    // Literally #000000 so OLED pixels are off. Cards sit at a small lift, because pure-black cards
    // on a pure-black background have no discernible edge.
    val Surface = Color(0xFF000000)
    val SurfaceContainer = Color(0xFF111413)
    val SurfaceHigh = Color(0xFF1D2120)
    val Outline = Color(0xFF2C312F)

    /** Text, and the fill of the one main button on a screen. */
    val Paper = Color(0xFFF4F3EE)
    val Ink = Color(0xFF0B0F0D)
    val OnSurface = Paper
    val OnSurfaceVariant = Color(0xFFA3ABA6)

    val Keep = Color(0xFF00E5A0)     // mint, also progress: keeping is moving forward
    val Delete = Color(0xFFFF5C75)   // coral: hot, but not alarm-red
    val Skip = Color(0xFFFFB93D)     // amber: the undecided pile
    val Trim = Color(0xFF9B86FF)     // violet: the edit affordance
}
