package com.evernerve.picsift.feature.months

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

/**
 * The progress figures a user reads off the home screen. These are one-liners, but they are
 * exactly the kind of one-liner that quietly lies: an off-by-one in `isComplete` marks a month
 * finished while items remain, and a division that forgets the empty case crashes on launch.
 */
class MonthCardTest {

    private fun card(
        total: Int = 10,
        decided: Int = 0,
        skipped: Int = 0,
        pendingDelete: Int = 0,
        month: YearMonth? = YearMonth.of(2026, 7),
    ) = MonthCard(
        month = month,
        key = month?.toString() ?: "undated",
        totalCount = total,
        imageCount = total,
        videoCount = 0,
        totalBytes = 0L,
        decided = decided,
        skipped = skipped,
        pendingDelete = pendingDelete,
        pendingDeleteBytes = 0L,
        previews = emptyList(),
    )

    @Test
    fun `progress is the decided fraction`() {
        assertEquals(0.25f, card(total = 8, decided = 2).progress, 0.0001f)
    }

    @Test
    fun `an empty month reports zero progress rather than dividing by zero`() {
        assertEquals(0f, card(total = 0, decided = 0).progress, 0.0001f)
    }

    @Test
    fun `an empty month is never complete`() {
        // Guards a subtle trap: 0 decided >= 0 total is arithmetically true, which would badge
        // an empty month with a tick and let it be counted as work done.
        assertFalse(card(total = 0, decided = 0).isComplete)
    }

    @Test
    fun `a month is complete only when every item is decided`() {
        assertFalse(card(total = 10, decided = 9).isComplete)
        assertTrue(card(total = 10, decided = 10).isComplete)
    }

    @Test
    fun `skips do not count toward completion`() {
        // Skipping defers a judgement. A month of nine decisions and one skip is not finished,
        // and reporting it as finished is the most misleading thing the grid could do.
        val c = card(total = 10, decided = 9, skipped = 1)
        assertFalse(c.isComplete)
        assertEquals(1, c.remaining)
    }

    @Test
    fun `remaining never goes negative`() {
        // The ledger can outrun the scan: decisions persist, but an item deleted in another app
        // vanishes from MediaStore, leaving more decisions than items.
        assertEquals(0, card(total = 5, decided = 8).remaining)
    }

    @Test
    fun `undated is flagged by a null month`() {
        assertTrue(card(month = null).isUndated)
        assertFalse(card(month = YearMonth.of(2026, 7)).isUndated)
    }

    @Test
    fun `overall progress across the whole gallery weights by item count`() {
        // A small fully-done month must not outweigh a large untouched one.
        val state = MonthsUiState(
            cards = listOf(
                card(total = 10, decided = 10, month = YearMonth.of(2026, 7)),
                card(total = 90, decided = 0, month = YearMonth.of(2026, 6)),
            ),
        )
        assertEquals(0.10f, state.overallProgress, 0.0001f)
    }

    @Test
    fun `overall progress is zero for an empty gallery`() {
        assertEquals(0f, MonthsUiState(cards = emptyList()).overallProgress, 0.0001f)
    }

    @Test
    fun `hiding completed months filters them out of the visible list`() {
        val done = card(total = 4, decided = 4, month = YearMonth.of(2026, 7))
        val open = card(total = 4, decided = 1, month = YearMonth.of(2026, 6))
        val state = MonthsUiState(cards = listOf(done, open), showCompleted = false)

        assertEquals(listOf(open.key), state.visibleCards.map { it.key })
        assertEquals(2, state.copy(showCompleted = true).visibleCards.size)
    }
}
