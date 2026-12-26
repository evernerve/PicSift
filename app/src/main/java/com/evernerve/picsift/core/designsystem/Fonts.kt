package com.evernerve.picsift.core.designsystem

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.evernerve.picsift.R

/**
 * Inter, cut down to Latin, Greek and Cyrillic. Other scripts fall back to the system font.
 *
 * Bundled rather than downloaded: a downloadable font would need a network request, and this app
 * has no internet permission.
 */
val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    // The display cut: drawn for large sizes, with tighter shapes.
    Font(R.font.inter_display, FontWeight.Bold),
)
