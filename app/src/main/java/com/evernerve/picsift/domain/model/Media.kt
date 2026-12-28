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
enum class EditKind(val label: String) {
    TRIM("Trimmed"),
    SPEED("Sped up"),
    TRIM_AND_SPEED("Trimmed and sped up"),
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
 * the Uri is reconstructed from [id], [type] and [volume] at the point of use.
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
    /** Where it lives, such as "Pictures/Screenshots/". Empty when MediaStore does not say. */
    val folder: String = "",
    /** Marked as a favourite in the phone's own gallery. */
    val isFavorite: Boolean = false,
    /** The storage it is on, as MediaStore names it. An SD card has a name of its own. */
    val volume: String = "external",
    /** When Android deletes it for good, in seconds. Only known for what is in the trash. */
    val expiresSec: Long? = null,
) {
    /** Screenshots and screen recordings. */
    val isScreenshot: Boolean
        get() = folder.contains("screenshot", ignoreCase = true) ||
            folder.contains("screen recording", ignoreCase = true) ||
            folder.contains("screenrecord", ignoreCase = true) ||
            displayName.startsWith("screenshot", ignoreCase = true) ||
            displayName.startsWith("screen_recording", ignoreCase = true)

    val isFromChat: Boolean
        get() = CHAT_APPS.any { folder.contains(it, ignoreCase = true) }

    /** True when the picture is stored on its side, so width and height trade places on screen. */
    val isTurned: Boolean get() = orientationDegrees == 90 || orientationDegrees == 270

    /**
     * Displayed width/height, with rotation applied. Null when the dimensions are unknown or
     * nonsensical — common enough that callers must handle it rather than assume.
     */
    val aspectRatio: Float?
        get() {
            if (width <= 0 || height <= 0) return null
            return if (isTurned) {
                height.toFloat() / width
            } else {
                width.toFloat() / height
            }
        }

    private companion object {
        val CHAT_APPS = listOf(
            "whatsapp", "messenger", "telegram", "signal", "viber", "threema", "wechat", "weixin", "discord",
        )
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
