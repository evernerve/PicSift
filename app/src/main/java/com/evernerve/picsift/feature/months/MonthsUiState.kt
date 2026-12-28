package com.evernerve.picsift.feature.months

import com.evernerve.picsift.data.repository.ScanProgress
import com.evernerve.picsift.domain.model.MediaFilter
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.domain.model.MonthSort
import java.time.YearMonth

/** One card in the month grid. */
data class MonthCard(
    val month: YearMonth?,
    val key: String,
    val totalCount: Int,
    val imageCount: Int,
    val videoCount: Int,
    val totalBytes: Long,
    val decided: Int,
    val skipped: Int,
    val pendingDelete: Int,
    val pendingDeleteBytes: Long,
    /** The photo or video that stands for the month. */
    val cover: MediaItem?,
) {
    val isUndated: Boolean get() = month == null
    val isComplete: Boolean get() = totalCount > 0 && decided >= totalCount
    val isStarted: Boolean get() = decided > 0 || skipped > 0
    val progress: Float get() = if (totalCount == 0) 0f else decided.toFloat() / totalCount
    val remaining: Int get() = (totalCount - decided).coerceAtLeast(0)
}

/** The way into the list of big videos. */
data class VideosCard(val count: Int, val bytes: Long, val cover: MediaItem)

/** The way into today's handful. */
data class DailyCard(
    /** How many are left for today. */
    val count: Int,
    val month: YearMonth?,
    val done: Boolean,
    val streak: Int,
    val cover: MediaItem?,
)

/** What the background scan has to offer so far. */
data class InsightCards(
    val groups: Int,
    /** What the groups would free if only the best shots stayed. */
    val groupBytes: Long,
    val groupCover: MediaItem?,
    /** Every photo in the groups, group by group. */
    val groupIds: List<Long>,
    val pileItems: Int,
    val pileBytes: Long,
    val pileCover: MediaItem?,
    val progress: ScanProgress,
)

data class MonthsUiState(
    val loading: Boolean = true,
    val cards: List<MonthCard> = emptyList(),
    val totalItems: Int = 0,
    val totalBytes: Long = 0L,
    val scanMillis: Long = 0L,
    val showCompleted: Boolean = true,
    val filter: MediaFilter = MediaFilter.ALL,
    val sort: MonthSort = MonthSort.NEWEST,
    val privacy: Boolean = false,
    val error: String? = null,
    /** Null when there is none to show under the current filter. */
    val videos: VideosCard? = null,
    val daily: DailyCard? = null,
    val insights: InsightCards? = null,
) {
    val visibleCards: List<MonthCard>
        get() = if (showCompleted) cards else cards.filterNot { it.isComplete }

    val overallProgress: Float
        get() {
            val total = cards.sumOf { it.totalCount }
            if (total == 0) return 0f
            return cards.sumOf { it.decided }.toFloat() / total
        }

    /**
     * The month to offer first: one that is swept and only waits for its review, then one that is
     * half done, then the first untouched one in the current order. Null when all are finished.
     */
    val nextUp: MonthCard?
        get() = cards.firstOrNull { it.isComplete && it.pendingDelete > 0 }
            ?: cards.firstOrNull { it.isStarted && !it.isComplete }
            ?: cards.firstOrNull { !it.isComplete }

    /** Where to go after finishing the month [key]. */
    fun nextAfter(key: String): MonthCard? = copy(cards = cards.filterNot { it.key == key }).nextUp

    val completedCount: Int get() = cards.count { it.isComplete }
}
