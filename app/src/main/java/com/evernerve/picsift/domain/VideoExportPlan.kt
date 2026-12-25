package com.evernerve.picsift.domain

import kotlin.math.roundToLong

/**
 * Everything the trim sheet is about to ask the exporter to do, plus what it will cost.
 *
 * Pure, so the size estimates can be tested. They are the numbers a person uses to decide whether an
 * export is worth waiting for, and a wrong one is worse than none: it teaches people to distrust
 * every number the app shows them.
 */
data class VideoExportPlan(
    val range: TrimRange,
    val speed: Float,
    /** Target for the *short* side, or null to leave resolution alone. */
    val targetShortSide: Int?,
    val sourceBytes: Long,
    val sourceWidth: Int,
    val sourceHeight: Int,
) {
    /** Playing time of the result: the selection, compressed by the speed multiplier. */
    val keptMs: Long
        get() = if (speed <= 0f) range.selectedMs else (range.selectedMs / speed).roundToLong()

    val trimsAnything: Boolean get() = !range.isWholeClip
    val changesSpeed: Boolean get() = speed != 1f
    val changesResolution: Boolean get() = targetShortSide != null

    val changesAnything: Boolean get() = trimsAnything || changesSpeed || changesResolution

    private val sourceShortSide: Int get() = minOf(sourceWidth, sourceHeight)

    /**
     * How much of the original frame area survives, 0..1.
     *
     * Bitrate does not track pixel count exactly — encoders spend proportionally more on small
     * frames — so this is an approximation, and the UI says "roughly" for that reason.
     */
    val pixelFactor: Float
        get() {
            val target = targetShortSide ?: return 1f
            if (sourceShortSide <= 0 || target >= sourceShortSide) return 1f
            val scale = target.toFloat() / sourceShortSide
            return scale * scale
        }

    /** How much of the original running time survives, 0..1. */
    val durationFactor: Float
        get() {
            val total = range.durationMs
            if (total <= 0L) return 1f
            return (keptMs.toFloat() / total).coerceIn(0f, 1f)
        }

    val estimatedBytes: Long
        get() = (sourceBytes * durationFactor * pixelFactor).roundToLong().coerceIn(0L, sourceBytes)

    val savedBytes: Long get() = (sourceBytes - estimatedBytes).coerceAtLeast(0L)

    /**
     * The output frame height to request, derived from the *displayed* orientation.
     *
     * Media3's Presentation scales by height, but "720p" conventionally describes the short side —
     * which for a portrait clip is the width. Passing 720 straight through would shrink a portrait
     * video to 405x720 instead of 720x1280. Converting through the short side keeps the two
     * orientations consistent.
     */
    fun targetHeightOrNull(): Int? {
        val target = targetShortSide ?: return null
        if (sourceShortSide <= 0 || target >= sourceShortSide) return null
        val scale = target.toFloat() / sourceShortSide
        // Encoders reject odd dimensions on most devices, so round to an even number.
        return ((sourceHeight * scale).roundToLong().toInt()).coerceAtLeast(2).let { it - (it % 2) }
    }

    companion object {
        /** Offered short-side targets, largest first. */
        val SHORT_SIDE_OPTIONS = listOf(1440, 1080, 720, 480)

        /**
         * Only the targets that would actually shrink this video.
         *
         * Offering "1080p" for a 720p clip is worse than useless: it implies a saving, and picking it
         * would re-encode the file for no benefit and possibly make it larger.
         */
        fun optionsFor(sourceWidth: Int, sourceHeight: Int): List<Int> {
            val shortSide = minOf(sourceWidth, sourceHeight)
            if (shortSide <= 0) return emptyList()
            return SHORT_SIDE_OPTIONS.filter { it < shortSide }
        }
    }
}
