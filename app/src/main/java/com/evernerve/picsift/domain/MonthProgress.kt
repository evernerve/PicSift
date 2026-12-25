package com.evernerve.picsift.domain

import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.MediaItem

/**
 * Per-month progress, as the month grid needs it.
 *
 * Counted over the items currently shown, not over every row in the ledger. A row outlives its file
 * once that file has been trashed, and a video's row is still there while only photos are shown;
 * counting those against the live total reports months as further along than they are.
 */
data class MonthProgress(
    val decided: Int = 0,
    val skipped: Int = 0,
    val pendingDelete: Int = 0,
    val pendingDeleteBytes: Long = 0L,
) {
    companion object {
        fun of(items: List<MediaItem>, decisions: Map<Long, Decision>): MonthProgress {
            var decided = 0
            var skipped = 0
            var pendingDelete = 0
            var pendingDeleteBytes = 0L
            items.forEach { item ->
                when (decisions[item.id]) {
                    Decision.KEEP -> decided++
                    Decision.DELETE -> {
                        decided++
                        pendingDelete++
                        pendingDeleteBytes += item.sizeBytes
                    }
                    Decision.SKIP -> skipped++
                    null -> Unit
                }
            }
            return MonthProgress(decided, skipped, pendingDelete, pendingDeleteBytes)
        }
    }
}
