package com.evernerve.picsift.domain

import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.domain.model.MediaType
import com.evernerve.picsift.domain.model.MonthBucket
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/**
 * Decides which month each gallery item belongs to.
 *
 * This is the most consequential pure function in the app: get it wrong and items land in
 * the wrong month, which means a "completed" month silently isn't, and the user's trust in
 * the progress figures is gone. Hence: no Android dependencies, and covered by unit tests.
 *
 * Real-world MediaStore data is much messier than the documentation implies, so three
 * defences are built in:
 *
 *  1. **DATE_TAKEN is frequently null.** Screenshots, downloads, WhatsApp media and
 *     anything stripped of EXIF have no capture date at all. We fall back to
 *     DATE_MODIFIED, which MediaStore reports in *seconds* while DATE_TAKEN is in
 *     milliseconds -- an easy and silent 1000x bug.
 *
 *  2. **Some OEMs write DATE_TAKEN in seconds anyway.** A seconds value interpreted as
 *     milliseconds lands in January 1970, so such items would all pile into one bogus
 *     ancient month. We detect the magnitude and correct it.
 *
 *  3. **Timestamps can be absent, zero, negative, or absurdly future** (bad device clock,
 *     bad metadata). Rather than inventing a month for these, they go to an explicit
 *     "undated" bucket the user can review as its own group. Guessing would be worse than
 *     admitting we don't know.
 */
object MonthBucketing {

    /** Below this, a "millisecond" value is implausible and is really seconds. 2001-09-09. */
    private const val MIN_PLAUSIBLE_MS = 1_000_000_000_000L

    /** Anything before this is treated as junk metadata rather than a real date. 1990-01-01. */
    private const val EPOCH_FLOOR_MS = 631_152_000_000L

    /** Tolerance for a device clock running ahead: one year past "now". */
    private const val FUTURE_TOLERANCE_MS = 365L * 24 * 60 * 60 * 1000

    /**
     * The timestamp we will actually bucket by, in milliseconds, or null if unknowable.
     *
     * @param nowMs injected rather than read from the clock so the future-date rule is testable.
     */
    fun effectiveTimestampMs(
        dateTakenMs: Long?,
        dateModifiedSec: Long?,
        nowMs: Long,
    ): Long? {
        normalise(dateTakenMs, nowMs)?.let { return it }
        // DATE_MODIFIED is in seconds by MediaStore's definition.
        dateModifiedSec?.let { secs ->
            normalise(secs * 1000L, nowMs)?.let { return it }
        }
        return null
    }

    private fun normalise(raw: Long?, nowMs: Long): Long? {
        if (raw == null || raw <= 0L) return null
        // A plausible-seconds value masquerading as milliseconds.
        val ms = if (raw < MIN_PLAUSIBLE_MS) raw * 1000L else raw
        if (ms < EPOCH_FLOOR_MS) return null
        if (ms > nowMs + FUTURE_TOLERANCE_MS) return null
        return ms
    }

    fun yearMonthOf(timestampMs: Long, zone: ZoneId): YearMonth =
        YearMonth.from(Instant.ofEpochMilli(timestampMs).atZone(zone))

    /** The month an item belongs to, or null when its date cannot be established. */
    fun monthOf(item: MediaItem, zone: ZoneId, nowMs: Long): YearMonth? =
        effectiveTimestampMs(item.dateTakenMs, item.dateModifiedSec, nowMs)
            ?.let { yearMonthOf(it, zone) }

    /**
     * Groups items by month in display order: newest month first, undated last.
     *
     * Undated goes last rather than first because it is the least interesting group to
     * someone starting a cleanup, and putting an oddity at the top of the home screen would
     * make the app look broken.
     *
     * Returns a [LinkedHashMap] because the *order* is part of the contract here -- callers
     * render straight from it, and a plain Map would leave that ordering to chance.
     */
    fun groupByMonth(
        items: List<MediaItem>,
        zone: ZoneId,
        nowMs: Long,
    ): LinkedHashMap<YearMonth?, List<MediaItem>> {
        val grouped = items.groupBy { monthOf(it, zone, nowMs) }
        val ordered = LinkedHashMap<YearMonth?, List<MediaItem>>(grouped.size)

        grouped.entries
            .filter { it.key != null }
            .sortedByDescending { it.key }
            .forEach { ordered[it.key] = it.value }

        grouped[null]?.takeIf { it.isNotEmpty() }?.let { ordered[null] = it }

        return ordered
    }

    /**
     * Count/size summaries for an already-grouped gallery, preserving the grouping's order.
     *
     * Kept separate from [groupByMonth] so a caller that already holds the grouping does not
     * re-derive it, and so this counting logic has exactly one implementation rather than
     * being duplicated in whichever view model happens to need a tally.
     */
    fun summarise(grouped: Map<YearMonth?, List<MediaItem>>): List<MonthBucket> =
        grouped.map { (ym, group) -> toBucket(ym, group) }

    /** Convenience for callers holding a flat list: group, then summarise. */
    fun bucket(items: List<MediaItem>, zone: ZoneId, nowMs: Long): List<MonthBucket> =
        summarise(groupByMonth(items, zone, nowMs))

    private fun toBucket(ym: YearMonth?, group: List<MediaItem>) = MonthBucket(
        yearMonth = ym,
        totalCount = group.size,
        imageCount = group.count { it.type == MediaType.IMAGE },
        videoCount = group.count { it.type == MediaType.VIDEO },
        totalBytes = group.sumOf { it.sizeBytes },
    )
}
