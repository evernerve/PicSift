package com.evernerve.picsift.data.repository

import android.content.ContentResolver
import com.evernerve.picsift.data.MediaScanner
import com.evernerve.picsift.domain.MonthBucketing
import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.MediaFilter
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.domain.model.MediaType
import com.evernerve.picsift.domain.model.MonthBucket
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.YearMonth
import java.time.ZoneId

/**
 * The result of one scan: items grouped by month in display order, the per-month tallies in
 * that same order, plus scan telemetry.
 *
 * [buckets] is computed once here rather than by each consumer, so counting lives in the one
 * tested place ([MonthBucketing.summarise]) instead of being reimplemented per screen.
 */
data class Gallery(
    val monthsInOrder: LinkedHashMap<YearMonth?, List<MediaItem>>,
    val buckets: List<MonthBucket>,
    val totalItems: Int,
    val totalBytes: Long,
    val scanMillis: Long,
) {
    val items: List<MediaItem> by lazy { monthsInOrder.values.flatten() }

    /** The month of every item. */
    val monthOf: Map<Long, YearMonth?> by lazy {
        monthsInOrder.flatMap { (month, items) -> items.map { it.id to month } }.toMap()
    }

    fun itemsFor(month: YearMonth?): List<MediaItem> = monthsInOrder[month].orEmpty()

    /**
     * The same gallery restricted to one media type.
     *
     * Recomputed rather than filtered at the point of display so that *everything* downstream agrees:
     * counts, sizes, progress and the sweep queue all derive from this one object. A filter applied
     * only in the UI would leave the month grid claiming 200 items while the sweep offered 40.
     *
     * Months that empty out are dropped entirely — a "0 items" tile is noise, not information.
     */
    fun filtered(filter: MediaFilter): Gallery {
        if (filter == MediaFilter.ALL) return this

        val kept = LinkedHashMap<YearMonth?, List<MediaItem>>(monthsInOrder.size)
        monthsInOrder.forEach { (month, items) ->
            val matching = items.filter(filter::accepts)
            if (matching.isNotEmpty()) kept[month] = matching
        }

        return Gallery(
            monthsInOrder = kept,
            buckets = MonthBucketing.summarise(kept),
            totalItems = kept.values.sumOf { it.size },
            totalBytes = kept.values.sumOf { group -> group.sumOf { it.sizeBytes } },
            scanMillis = scanMillis,
        )
    }

    /** Every video that has not been kept yet, largest first. */
    fun videosToClear(ledger: Map<String, Map<Long, Decision>>): List<MediaItem> =
        monthsInOrder
            .flatMap { (month, items) ->
                val decided = ledger[DecisionRepository.monthKey(month)].orEmpty()
                items.filter { it.type == MediaType.VIDEO && decided[it.id] != Decision.KEEP }
            }
            .sortedByDescending { it.sizeBytes }

    companion object {
        val Empty = Gallery(LinkedHashMap(), emptyList(), 0, 0L, 0L)
    }
}

/**
 * Scans MediaStore and holds the result in memory for the session.
 *
 * Caching the whole scan is a deliberate call, justified by measurement rather than instinct:
 * on a real 14,000-item / 65 GB library the narrow-projection scan takes ~200 ms and the
 * retained objects come to a couple of megabytes. Paging would buy little and cost a great
 * deal of complexity, so it stays out until a device shows it is actually needed.
 *
 * The mutex prevents two concurrent refreshes from both walking the cursor -- cheap insurance
 * against a double-triggered scan on a permission result plus a resume.
 */
class MediaRepository(resolver: ContentResolver) {

    private val scanner = MediaScanner(resolver)
    private val mutex = Mutex()

    @Volatile
    private var cached: Gallery? = null

    suspend fun gallery(forceRefresh: Boolean = false): Gallery {
        cached?.takeIf { !forceRefresh }?.let { return it }
        return mutex.withLock {
            cached?.takeIf { !forceRefresh } ?: scan().also { cached = it }
        }
    }

    private suspend fun scan(): Gallery {
        val startedAt = System.currentTimeMillis()
        val items = scanner.scanAll()
        // Zone and clock are captured once and passed in, so a scan is deterministic for a
        // given input and the bucketing logic stays a pure, testable function.
        val grouped = MonthBucketing.groupByMonth(
            items = items,
            zone = ZoneId.systemDefault(),
            nowMs = startedAt,
        )
        return Gallery(
            monthsInOrder = grouped,
            buckets = MonthBucketing.summarise(grouped),
            totalItems = items.size,
            totalBytes = items.sumOf { it.sizeBytes },
            scanMillis = System.currentTimeMillis() - startedAt,
        )
    }

    fun invalidate() {
        cached = null
    }
}
