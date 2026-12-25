package com.evernerve.picsift.domain

import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth
import java.time.ZoneId

/**
 * These tests exist because bucketing decides which month an item belongs to, and a
 * mis-bucketed item is invisible to the user until they notice a "finished" month that
 * isn't. Assertions check specific values, not merely "did not crash".
 */
class MonthBucketingTest {

    private val utc = ZoneId.of("UTC")

    /** 2026-07-15T12:00:00Z */
    private val julyMs = 1_784_116_800_000L

    /** 2026-07-30T00:00:00Z -- the injected "now" for future-date checks. */
    private val nowMs = 1_785_369_600_000L

    private fun item(
        id: Long = 1L,
        type: MediaType = MediaType.IMAGE,
        size: Long = 1_000L,
        taken: Long? = null,
        modifiedSec: Long? = null,
    ) = MediaItem(
        id = id,
        type = type,
        sizeBytes = size,
        dateTakenMs = taken,
        dateModifiedSec = modifiedSec,
        durationMs = null,
        displayName = "item_$id.jpg",
    )

    // ---------- effectiveTimestampMs ----------

    @Test
    fun `prefers DATE_TAKEN when present`() {
        val result = MonthBucketing.effectiveTimestampMs(
            dateTakenMs = julyMs,
            dateModifiedSec = 1_000_000_000L,   // a different, older date
            nowMs = nowMs,
        )
        assertEquals(julyMs, result)
    }

    @Test
    fun `falls back to DATE_MODIFIED and converts seconds to millis`() {
        val modifiedSec = julyMs / 1000L
        val result = MonthBucketing.effectiveTimestampMs(null, modifiedSec, nowMs)
        assertEquals(julyMs, result)
    }

    @Test
    fun `corrects a DATE_TAKEN mistakenly written in seconds`() {
        // Some OEMs write seconds into a millisecond column. Left uncorrected this lands in
        // January 1970 and silently piles every such file into one bogus month.
        val takenAsSeconds = julyMs / 1000L
        val result = MonthBucketing.effectiveTimestampMs(takenAsSeconds, null, nowMs)
        assertEquals(julyMs, result)
    }

    @Test
    fun `treats zero and negative timestamps as unknown`() {
        assertNull(MonthBucketing.effectiveTimestampMs(0L, 0L, nowMs))
        assertNull(MonthBucketing.effectiveTimestampMs(-1L, -1L, nowMs))
    }

    @Test
    fun `treats a pre-1990 seconds timestamp as unknown`() {
        // 100_000_000 seconds is 1973-03-03. No phone photo predates 1990, so this is junk
        // metadata rather than a date, and must not become a bucket of its own.
        assertNull(MonthBucketing.effectiveTimestampMs(100_000_000L, null, nowMs))
    }

    @Test
    fun `treats an ambiguous 1975-magnitude value as unknown`() {
        // 157_766_400_000 is 1975 read as millis, or year 6969 read as seconds. Both
        // readings are junk, so either rejection rule may fire -- what matters is that no
        // interpretation of this value is allowed to invent a plausible month.
        assertNull(MonthBucketing.effectiveTimestampMs(157_766_400_000L, null, nowMs))
    }

    @Test
    fun `rejects a far-future date but accepts a mildly future one`() {
        val tenYearsAhead = nowMs + 10L * 365 * 24 * 60 * 60 * 1000
        assertNull(MonthBucketing.effectiveTimestampMs(tenYearsAhead, null, nowMs))

        val oneWeekAhead = nowMs + 7L * 24 * 60 * 60 * 1000
        assertEquals(oneWeekAhead, MonthBucketing.effectiveTimestampMs(oneWeekAhead, null, nowMs))
    }

    @Test
    fun `falls through to DATE_MODIFIED when DATE_TAKEN is junk`() {
        // A bad capture date must not poison an item that has a perfectly good file date.
        val modifiedSec = julyMs / 1000L
        val result = MonthBucketing.effectiveTimestampMs(
            dateTakenMs = 0L,
            dateModifiedSec = modifiedSec,
            nowMs = nowMs,
        )
        assertEquals(julyMs, result)
    }

    // ---------- yearMonthOf ----------

    @Test
    fun `buckets by the supplied zone, not UTC`() {
        // 2026-07-01T00:30:00Z is still June 30th in New York -- so the month differs by zone.
        val justAfterUtcMonthStart = 1_782_866_200_000L
        assertEquals(
            YearMonth.of(2026, 7),
            MonthBucketing.yearMonthOf(justAfterUtcMonthStart, ZoneId.of("UTC")),
        )
        assertEquals(
            YearMonth.of(2026, 6),
            MonthBucketing.yearMonthOf(justAfterUtcMonthStart, ZoneId.of("America/New_York")),
        )
    }

    // ---------- bucket ----------

    @Test
    fun `groups items into months newest first`() {
        val june = julyMs - 30L * 24 * 60 * 60 * 1000
        val items = listOf(
            item(id = 1, taken = julyMs),
            item(id = 2, taken = julyMs),
            item(id = 3, taken = june),
        )
        val buckets = MonthBucketing.bucket(items, utc, nowMs)

        assertEquals(2, buckets.size)
        assertEquals(YearMonth.of(2026, 7), buckets[0].yearMonth)
        assertEquals(2, buckets[0].totalCount)
        assertEquals(YearMonth.of(2026, 6), buckets[1].yearMonth)
        assertEquals(1, buckets[1].totalCount)
    }

    @Test
    fun `counts images videos and bytes separately within a bucket`() {
        val items = listOf(
            item(id = 1, type = MediaType.IMAGE, size = 100, taken = julyMs),
            item(id = 2, type = MediaType.VIDEO, size = 900, taken = julyMs),
            item(id = 3, type = MediaType.VIDEO, size = 1_000, taken = julyMs),
        )
        val b = MonthBucketing.bucket(items, utc, nowMs).single()

        assertEquals(3, b.totalCount)
        assertEquals(1, b.imageCount)
        assertEquals(2, b.videoCount)
        assertEquals(2_000L, b.totalBytes)
    }

    @Test
    fun `undated items land in their own bucket placed last`() {
        val items = listOf(
            item(id = 1, taken = julyMs),
            item(id = 2, taken = null, modifiedSec = null),
            item(id = 3, taken = 0L, modifiedSec = 0L),
        )
        val buckets = MonthBucketing.bucket(items, utc, nowMs)

        assertEquals(2, buckets.size)
        assertEquals(YearMonth.of(2026, 7), buckets[0].yearMonth)
        val undated = buckets.last()
        assertTrue(undated.isUndated)
        assertNull(undated.yearMonth)
        assertEquals(2, undated.totalCount)
    }

    @Test
    fun `omits the undated bucket entirely when every item has a date`() {
        val buckets = MonthBucketing.bucket(listOf(item(taken = julyMs)), utc, nowMs)
        assertEquals(1, buckets.size)
        assertTrue(buckets.none { it.isUndated })
    }

    @Test
    fun `an empty gallery produces no buckets`() {
        assertEquals(emptyList<Any>(), MonthBucketing.bucket(emptyList(), utc, nowMs))
    }

    // ---------- groupByMonth ----------

    @Test
    fun `groupByMonth returns months newest first with undated last`() {
        // Ordering is part of this function's contract -- the month grid renders straight from
        // the returned map, so a wrong order is a visibly wrong home screen.
        val items = listOf(
            item(id = 1, taken = julyMs - 400L * 24 * 60 * 60 * 1000),   // 2025-06
            item(id = 2, taken = null),                                   // undated
            item(id = 3, taken = julyMs),                                 // 2026-07
            item(id = 4, taken = julyMs - 40L * 24 * 60 * 60 * 1000),     // 2026-06
        )

        val keys = MonthBucketing.groupByMonth(items, utc, nowMs).keys.toList()

        assertEquals(
            listOf(YearMonth.of(2026, 7), YearMonth.of(2026, 6), YearMonth.of(2025, 6), null),
            keys,
        )
    }

    @Test
    fun `groupByMonth omits the undated key when nothing is undated`() {
        val keys = MonthBucketing.groupByMonth(listOf(item(taken = julyMs)), utc, nowMs).keys
        assertEquals(listOf<YearMonth?>(YearMonth.of(2026, 7)), keys.toList())
    }

    @Test
    fun `groupByMonth keeps every item and never duplicates one`() {
        val items = (1..30).map { i ->
            item(id = i.toLong(), taken = if (i % 3 == 0) null else julyMs - i * 86_400_000L)
        }
        val grouped = MonthBucketing.groupByMonth(items, utc, nowMs)

        val regrouped = grouped.values.flatten()
        assertEquals(items.size, regrouped.size)
        assertEquals(items.map { it.id }.toSet(), regrouped.map { it.id }.toSet())
    }

    @Test
    fun `bucket order matches groupByMonth order`() {
        val items = listOf(
            item(id = 1, taken = null),
            item(id = 2, taken = julyMs),
            item(id = 3, taken = julyMs - 40L * 24 * 60 * 60 * 1000),
        )
        val groupedKeys = MonthBucketing.groupByMonth(items, utc, nowMs).keys.toList()
        val bucketKeys = MonthBucketing.bucket(items, utc, nowMs).map { it.yearMonth }
        assertEquals(groupedKeys, bucketKeys)
    }

    @Test
    fun `total across buckets always equals the input size`() {
        // Invariant: bucketing partitions, it never drops or duplicates an item.
        val items = (1..50).map { i ->
            item(
                id = i.toLong(),
                taken = when (i % 5) {
                    0 -> null
                    1 -> julyMs
                    2 -> julyMs - 40L * 24 * 60 * 60 * 1000
                    3 -> 0L
                    else -> julyMs - 400L * 24 * 60 * 60 * 1000
                },
            )
        }
        val buckets = MonthBucketing.bucket(items, utc, nowMs)
        assertEquals(items.size, buckets.sumOf { it.totalCount })
    }
}
