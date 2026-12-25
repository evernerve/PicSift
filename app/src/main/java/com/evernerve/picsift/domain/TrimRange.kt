package com.evernerve.picsift.domain

/**
 * The selected portion of a video, in milliseconds.
 *
 * Pure and validated on construction, because every invalid range here becomes a failed export or a
 * corrupt output file. The handles are dragged by a finger over a strip a few hundred pixels wide, so
 * nonsense values are not hypothetical: they are what the UI produces at the edges.
 */
data class TrimRange(
    val startMs: Long,
    val endMs: Long,
    val durationMs: Long,
) {
    val selectedMs: Long get() = endMs - startMs
    val removedMs: Long get() = (durationMs - selectedMs).coerceAtLeast(0L)

    /** True when the range covers effectively the whole clip, so exporting would achieve nothing. */
    val isWholeClip: Boolean get() = removedMs <= WHOLE_CLIP_TOLERANCE_MS

    val startFraction: Float get() = if (durationMs <= 0L) 0f else startMs.toFloat() / durationMs
    val endFraction: Float get() = if (durationMs <= 0L) 1f else endMs.toFloat() / durationMs

    /**
     * Bytes the trim is expected to save, estimated from the source's average bitrate.
     *
     * Average bitrate, not the real thing: a variable-bitrate clip's removed section may be much
     * cheaper or dearer than the mean, so this is an estimate and the UI says so. Being roughly
     * right and honest about it beats being silent, which leaves the user with no idea whether a
     * trim is worth doing.
     */
    fun estimatedSavedBytes(sourceBytes: Long): Long {
        if (durationMs <= 0L || sourceBytes <= 0L) return 0L
        return (sourceBytes.toDouble() * removedMs / durationMs).toLong().coerceIn(0L, sourceBytes)
    }

    companion object {
        /** Shortest clip worth producing. Below this an export is almost certainly a mis-drag. */
        const val MIN_SELECTION_MS = 500L

        /** Slack for "the user did not really trim anything", absorbing handle-pixel rounding. */
        const val WHOLE_CLIP_TOLERANCE_MS = 250L

        fun full(durationMs: Long) = TrimRange(0L, durationMs.coerceAtLeast(0L), durationMs)

        /**
         * Builds a valid range from raw handle positions.
         *
         * Both ends are clamped into the clip, then the moving handle is pushed off the other to
         * preserve [MIN_SELECTION_MS]. Which handle moved matters: without [movingStart] the
         * correction pushes the wrong end, and a handle dragged into its neighbour would drag that
         * neighbour along with it instead of stopping.
         */
        fun of(
            startMs: Long,
            endMs: Long,
            durationMs: Long,
            movingStart: Boolean,
        ): TrimRange {
            if (durationMs <= 0L) return TrimRange(0L, 0L, 0L)

            // A clip shorter than the minimum selection cannot satisfy it; return it whole rather
            // than inventing an out-of-bounds range.
            if (durationMs <= MIN_SELECTION_MS) return full(durationMs)

            var start = startMs.coerceIn(0L, durationMs)
            var end = endMs.coerceIn(0L, durationMs)
            if (start > end) {
                val swap = start
                start = end
                end = swap
            }

            if (end - start < MIN_SELECTION_MS) {
                if (movingStart) {
                    start = (end - MIN_SELECTION_MS).coerceAtLeast(0L)
                    end = (start + MIN_SELECTION_MS).coerceAtMost(durationMs)
                } else {
                    end = (start + MIN_SELECTION_MS).coerceAtMost(durationMs)
                    start = (end - MIN_SELECTION_MS).coerceAtLeast(0L)
                }
            }

            return TrimRange(start, end, durationMs)
        }
    }
}
