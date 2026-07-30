package com.raef.picsift.domain.model

import java.time.YearMonth

enum class MediaType { IMAGE, VIDEO }

/**
 * A judgement on one item. SKIP is not a lesser KEEP: it explicitly defers the decision, and
 * skipped items are replayed at the end of the month rather than counted as reviewed.
 */
enum class Decision { KEEP, DELETE, SKIP }

/**
 * One gallery item, as read from MediaStore. Deliberately free of any `android.*` type
 * (no Uri) so the whole domain layer is unit-testable on the JVM without Robolectric --
 * the Uri is reconstructed from [id] and [type] at the point of use.
 */
data class MediaItem(
    val id: Long,
    val type: MediaType,
    val sizeBytes: Long,
    /** Raw MediaStore DATE_TAKEN in ms, or null when absent. Frequently null in practice. */
    val dateTakenMs: Long?,
    /** MediaStore DATE_MODIFIED, in *seconds* -- MediaStore's own unit for this column. */
    val dateModifiedSec: Long?,
    val durationMs: Long?,
    val displayName: String,
    /**
     * Pixel dimensions, or 0 when MediaStore does not report them — which happens often enough
     * that callers must handle it rather than assume. Used to letterbox video playback correctly;
     * without it a SurfaceView stretches the frame to whatever shape the card happens to be.
     */
    val width: Int = 0,
    val height: Int = 0,
) {
    /** Width/height, or null when the dimensions are unknown or nonsensical. */
    val aspectRatio: Float?
        get() = if (width > 0 && height > 0) width.toFloat() / height else null
}

/** A month's worth of items, plus the progress figures the month grid renders. */
data class MonthBucket(
    val yearMonth: YearMonth?,          // null == the "undated" bucket
    val totalCount: Int,
    val imageCount: Int,
    val videoCount: Int,
    val totalBytes: Long,
) {
    val isUndated: Boolean get() = yearMonth == null
}
