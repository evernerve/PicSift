package com.evernerve.picsift.domain

import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SweepState derives "where am I in this month" from the decisions alone, with no cursor. These
 * tests pin the behaviours that a cursor-based implementation gets wrong: resuming mid-month,
 * undo, replaying skips, and revisiting an earlier card.
 */
class SweepStateTest {

    private val nowMs = 1_785_369_600_000L // 2026-07-30T00:00:00Z

    private fun item(
        id: Long,
        type: MediaType = MediaType.IMAGE,
        size: Long = 100L,
        taken: Long? = 1_784_116_800_000L,
    ) = MediaItem(
        id = id,
        type = type,
        sizeBytes = size,
        dateTakenMs = taken,
        dateModifiedSec = null,
        durationMs = null,
        displayName = "item_$id",
        width = 4032,
        height = 3024,
    )

    @Test
    fun `aspect ratio is derived from the reported dimensions`() {
        assertEquals(4032f / 3024f, item(1L).aspectRatio!!, 0.0001f)
    }

    @Test
    fun `aspect ratio is null when MediaStore reports no dimensions`() {
        // Common enough to matter: without this guard the video surface would be asked to letterbox
        // to a ratio of zero, or to divide by it.
        assertNull(item(1L).copy(width = 0, height = 0).aspectRatio)
        assertNull(item(1L).copy(width = 1920, height = 0).aspectRatio)
        assertNull(item(1L).copy(width = 0, height = 1080).aspectRatio)
    }

    @Test
    fun `a quarter-turn orientation swaps the aspect ratio`() {
        // The bug this fixes: a phone filming in portrait stores 1920x1080 frames plus a 90 degree
        // rotation flag, because the sensor is mounted sideways. Reading width/height literally
        // reports 16:9 for a video that displays 9:16, and the frame gets stretched to fit.
        val recorded = item(1L).copy(width = 1920, height = 1080, orientationDegrees = 90)
        assertEquals(1080f / 1920f, recorded.aspectRatio!!, 0.0001f)

        assertEquals(
            1080f / 1920f,
            recorded.copy(orientationDegrees = 270).aspectRatio!!,
            0.0001f,
        )
    }

    @Test
    fun `half-turn and zero orientation leave the aspect ratio alone`() {
        // 180 degrees is upside down, not sideways -- the shape is unchanged.
        val landscape = item(1L).copy(width = 1920, height = 1080, orientationDegrees = 180)
        assertEquals(1920f / 1080f, landscape.aspectRatio!!, 0.0001f)
        assertEquals(
            1920f / 1080f,
            landscape.copy(orientationDegrees = 0).aspectRatio!!,
            0.0001f,
        )
    }

    private val items = (1L..5L).map { item(it) }

    private fun state(decisions: Map<Long, Decision>, focused: Long? = null) =
        SweepState(items = items, decisions = decisions, focusedId = focused)

    // ---------- current ----------

    @Test
    fun `a fresh month starts on the first item`() {
        assertEquals(1L, state(emptyMap()).current?.id)
    }

    @Test
    fun `resuming lands on the first undecided item, not the first item`() {
        // The whole point of the ledger. Reopening a half-done month must not restart it.
        val s = state(mapOf(1L to Decision.KEEP, 2L to Decision.DELETE))
        assertEquals(3L, s.current?.id)
        assertEquals(SweepPhase.MAIN, s.phase)
    }

    @Test
    fun `a gap in the middle is picked up before later items`() {
        // Decisions need not be contiguous: undo leaves a hole, and that hole is next.
        val s = state(mapOf(1L to Decision.KEEP, 3L to Decision.KEEP, 4L to Decision.DELETE))
        assertEquals(2L, s.current?.id)
    }

    // ---------- skips ----------

    @Test
    fun `skipped items are passed over during the main pass`() {
        val s = state(mapOf(1L to Decision.SKIP))
        assertEquals(2L, s.current?.id)
        assertEquals(SweepPhase.MAIN, s.phase)
    }

    @Test
    fun `once nothing is pending the skipped items are replayed`() {
        val decisions = mapOf(
            1L to Decision.SKIP,
            2L to Decision.KEEP,
            3L to Decision.SKIP,
            4L to Decision.KEEP,
            5L to Decision.DELETE,
        )
        val s = state(decisions)

        assertEquals(SweepPhase.SKIPS, s.phase)
        assertEquals(1L, s.current?.id)
        assertEquals(listOf(1L, 3L), s.skipped.map { it.id })
        assertFalse(s.isFinished)
    }

    @Test
    fun `a skip does not count as decided`() {
        val s = state(mapOf(1L to Decision.SKIP, 2L to Decision.KEEP))
        assertEquals(1, s.decidedCount)
        assertEquals(0.2f, s.progress, 0.0001f)
    }

    @Test
    fun `re-deciding a skipped item clears it from the skip queue`() {
        val before = state((1L..5L).associateWith { Decision.SKIP })
        assertEquals(SweepPhase.SKIPS, before.phase)

        val after = state(
            (1L..5L).associateWith { Decision.SKIP } + mapOf(1L to Decision.DELETE)
        )
        assertEquals(2L, after.current?.id)
        assertEquals(4, after.skipped.size)
    }

    // ---------- completion ----------

    @Test
    fun `the month is finished only when nothing is pending or skipped`() {
        val all = items.associate { it.id to Decision.KEEP }
        val s = state(all)

        assertTrue(s.isFinished)
        assertEquals(SweepPhase.DONE, s.phase)
        assertNull(s.current)
        assertEquals(1f, s.progress, 0.0001f)
        assertEquals(0, s.remaining)
    }

    @Test
    fun `an empty month reports zero progress rather than dividing by zero`() {
        val s = SweepState(emptyList(), emptyMap())
        assertEquals(0f, s.progress, 0.0001f)
        assertNull(s.current)
        assertTrue(s.isFinished)
    }

    @Test
    fun `remaining counts pending plus skipped`() {
        val s = state(mapOf(1L to Decision.KEEP, 2L to Decision.SKIP))
        assertEquals(4, s.remaining) // items 3,4,5 pending + item 2 skipped
    }

    // ---------- focus (revisiting from the filmstrip) ----------

    @Test
    fun `focus overrides the natural queue position`() {
        val s = state(mapOf(1L to Decision.DELETE, 2L to Decision.KEEP), focused = 1L)
        assertEquals(1L, s.current?.id)
    }

    @Test
    fun `a stale focus id falls through to the natural next item`() {
        // A focus id can outlive its item -- deleted in another app, or the month was rescanned.
        // Resolving to null there would show the "month complete" panel over a month with four
        // items still waiting.
        val s = state(mapOf(1L to Decision.KEEP), focused = 999L)
        assertEquals(2L, s.current?.id)
        assertFalse(s.isFinished)
    }

    // ---------- deck and filmstrip ----------

    @Test
    fun `upcoming excludes the current card and anything already decided`() {
        val s = state(mapOf(1L to Decision.KEEP))
        // current is 2; upcoming should be 3,4 and never 1 or 2
        assertEquals(listOf(3L, 4L), s.upcoming(2).map { it.id })
    }

    @Test
    fun `upcoming is empty once the month is done`() {
        assertTrue(state(items.associate { it.id to Decision.KEEP }).upcoming(3).isEmpty())
    }

    @Test
    fun `history is most recent first and carries each decision`() {
        val s = state(mapOf(1L to Decision.KEEP, 2L to Decision.DELETE, 3L to Decision.SKIP))
        val history = s.history(10)

        assertEquals(listOf(3L, 2L, 1L), history.map { it.first.id })
        assertEquals(
            listOf(Decision.SKIP, Decision.DELETE, Decision.KEEP),
            history.map { it.second },
        )
    }

    @Test
    fun `history respects its limit`() {
        val s = state(items.associate { it.id to Decision.KEEP })
        assertEquals(2, s.history(2).size)
    }

    @Test
    fun `markedForDeletion lists only delete decisions`() {
        val s = state(
            mapOf(
                1L to Decision.DELETE,
                2L to Decision.KEEP,
                3L to Decision.DELETE,
                4L to Decision.SKIP,
            )
        )
        assertEquals(listOf(1L, 3L), s.markedForDeletion.map { it.id })
        assertEquals(200L, s.markedForDeletion.sumOf { it.sizeBytes })
    }

    @Test
    fun `currentPosition is one-based and reports the end when finished`() {
        assertEquals(1, state(emptyMap()).currentPosition)
        assertEquals(3, state(mapOf(1L to Decision.KEEP, 2L to Decision.KEEP)).currentPosition)
        assertEquals(5, state(items.associate { it.id to Decision.KEEP }).currentPosition)
    }

    // ---------- review order ----------

    @Test
    fun `review order is chronological oldest first`() {
        val day = 86_400_000L
        val base = 1_784_116_800_000L
        val unordered = listOf(
            item(1L, taken = base + 2 * day),
            item(2L, taken = base),
            item(3L, taken = base + day),
        )
        assertEquals(
            listOf(2L, 3L, 1L),
            SweepState.reviewOrder(unordered, nowMs).map { it.id },
        )
    }

    @Test
    fun `items sharing a timestamp are ordered by id so the sequence is stable`() {
        // Without a tie-break these could swap between sessions, and the filmstrip would appear
        // to reshuffle itself for no reason.
        val same = 1_784_116_800_000L
        val unordered = listOf(item(9L, taken = same), item(4L, taken = same), item(7L, taken = same))
        assertEquals(
            listOf(4L, 7L, 9L),
            SweepState.reviewOrder(unordered, nowMs).map { it.id },
        )
    }

    @Test
    fun `undated items sort to the end rather than the beginning`() {
        // An item with no usable date has no place in the timeline; putting it first would open
        // the month on the least meaningful thing in it.
        val unordered = listOf(
            item(1L, taken = null).copy(dateModifiedSec = null),
            item(2L, taken = 1_784_116_800_000L),
        )
        assertEquals(listOf(2L, 1L), SweepState.reviewOrder(unordered, nowMs).map { it.id })
    }
}
