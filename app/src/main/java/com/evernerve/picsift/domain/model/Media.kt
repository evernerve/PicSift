package com.evernerve.picsift.domain.model

import java.time.YearMonth

enum class MediaType { IMAGE, VIDEO }

/**
 * A judgement on one item. SKIP is not a lesser KEEP: it explicitly defers the decision, and
 * skipped items are replayed at the end of the month rather than counted as reviewed.
 */
enum class Decision { KEEP, DELETE, SKIP }

/**
 * What was done to an item, on top of the decision.
 *
 * Separate from [Decision] rather than folded into it: an edit is a modifier on a keep, not an
 * alternative to it. A trimmed clip is still kept — the edit says *how*, and collapsing the two
 * would make "kept" and "kept but shortened" mutually exclusive states.
 */
enum class EditKind(val label: String, val glyph: String) {
    TRIM("Trimmed", "✂"),
    SPEED("Sped up", "»"),
    TRIM_AND_SPEED("Trimmed & sped up", "✂»"),
    ;

    companion object {
        fun of(trimmed: Boolean, spedUp: Boolean): EditKind? = when {
            trimmed && spedUp -> TRIM_AND_SPEED
            trimmed -> TRIM
            spedUp -> SPEED
            else -> null
        }
    }
}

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
    /**
     * Rotation MediaStore says should be applied on display, in degrees.
     *
     * This is the trap that makes camera recordings look stretched. A phone filming in portrait
     * usually stores the frames *landscape* — 1920x1080 — plus a 90 degree rotation flag, because
     * the sensor is mounted sideways. So WIDTH and HEIGHT describe the stored frame, not the frame
     * you see. Downloaded videos generally carry no rotation flag, which is exactly why they looked
     * right while recordings did not.
     */
    val orientationDegrees: Int = 0,
) {
    /**
     * Displayed width/height, with rotation applied. Null when the dimensions are unknown or
     * nonsensical — common enough that callers must handle it rather than assume.
     */
    val aspectRatio: Float?
        get() {
            if (width <= 0 || height <= 0) return null
            val quarterTurned = orientationDegrees == 90 || orientationDegrees == 270
            return if (quarterTurned) {
                height.toFloat() / width
            } else {
                width.toFloat() / height
            }
        }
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
