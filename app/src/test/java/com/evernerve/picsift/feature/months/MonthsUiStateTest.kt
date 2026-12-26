package com.evernerve.picsift.feature.months

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.YearMonth

/** Which month the large card offers, and where the end of a month leads. */
class MonthsUiStateTest {

    private fun card(month: Int, decided: Int = 0, skipped: Int = 0, pendingDelete: Int = 0) = MonthCard(
        month = YearMonth.of(2026, month),
        key = "2026-$month",
        totalCount = 10,
        imageCount = 10,
        videoCount = 0,
        totalBytes = 0L,
        decided = decided,
        skipped = skipped,
        pendingDelete = pendingDelete,
        pendingDeleteBytes = 0L,
        cover = null,
    )

    private fun state(vararg cards: MonthCard) = MonthsUiState(cards = cards.toList())

    @Test
    fun `an untouched gallery starts with the first month`() {
        assertEquals("2026-9", state(card(9), card(8)).nextUp?.key)
    }

    @Test
    fun `a month already started comes before an untouched one`() {
        assertEquals("2026-8", state(card(9), card(8, decided = 3)).nextUp?.key)
        assertEquals("2026-8", state(card(9), card(8, skipped = 1)).nextUp?.key)
    }

    @Test
    fun `a review that is waiting comes before everything else`() {
        val waiting = card(7, decided = 10, pendingDelete = 2)
        assertEquals("2026-7", state(card(9), card(8, decided = 3), waiting).nextUp?.key)
    }

    @Test
    fun `finished months are never offered`() {
        assertEquals("2026-8", state(card(9, decided = 10), card(8)).nextUp?.key)
        assertNull(state(card(9, decided = 10)).nextUp)
        assertNull(state().nextUp)
    }

    @Test
    fun `the month just finished is not its own successor`() {
        val finished = card(9, decided = 10, pendingDelete = 4)
        assertEquals("2026-8", state(finished, card(8)).nextAfter(finished.key)?.key)
        assertNull(state(finished).nextAfter(finished.key))
    }
}
