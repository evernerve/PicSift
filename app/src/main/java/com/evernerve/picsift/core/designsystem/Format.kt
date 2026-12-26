package com.evernerve.picsift.core.designsystem

import com.evernerve.picsift.domain.model.MediaItem
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000_000L -> String.format(Locale.US, "%.1f GB", bytes / 1_000_000_000.0)
    bytes >= 1_000_000L -> String.format(Locale.US, "%.0f MB", bytes / 1_000_000.0)
    bytes >= 1_000L -> String.format(Locale.US, "%.0f KB", bytes / 1_000.0)
    else -> "$bytes B"
}

/** "1 item", "12 items". */
fun itemCount(count: Int): String = if (count == 1) "1 item" else "$count items"

/** "November", or "Undated". */
fun YearMonth?.monthName(): String =
    this?.month?.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault())
        ?.replaceFirstChar { it.titlecase(Locale.getDefault()) }
        ?: "Undated"

/** "November 2026", or "Undated". */
fun YearMonth?.monthAndYear(): String = if (this == null) "Undated" else "${monthName()} $year"

fun formatDuration(ms: Long?): String {
    if (ms == null || ms <= 0L) return "Video"
    val totalSeconds = (ms / 1000.0).roundToInt()
    return String.format(Locale.US, "%d:%02d", totalSeconds / 60, totalSeconds % 60)
}

/** When it was taken, in the phone's own date and time style. Null when the file does not say. */
fun MediaItem.takenAt(): String? = dateTakenMs?.let {
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()))
}

/**
 * Human resolution rather than raw pixels: "1080p" means something at a glance in a way that
 * "1920x1080" does not, and the numbers are frequently rotated anyway.
 */
fun MediaItem.resolutionLabel(): String? {
    if (width <= 0 || height <= 0) return null
    val shortEdge = minOf(width, height)
    return when {
        shortEdge >= 2160 -> "4K"
        shortEdge >= 1440 -> "1440p"
        shortEdge >= 1080 -> "1080p"
        shortEdge >= 720 -> "720p"
        shortEdge >= 480 -> "480p"
        else -> "${width}x$height"
    }
}
