package com.evernerve.picsift.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Handle positions come from a finger dragged across a few hundred pixels, so invalid ranges are
 * routine rather than exceptional. Every case here is one the UI can actually produce, and each one
 * would otherwise become a failed export or a corrupt output file.
 */
class TrimRangeTest {

    private val tenSeconds = 10_000L

    @Test
    fun `a normal range is kept as given`() {
        val r = TrimRange.of(2_000L, 8_000L, tenSeconds, movingStart = false)
        assertEquals(2_000L, r.startMs)
        assertEquals(8_000L, r.endMs)
        assertEquals(6_000L, r.selectedMs)
        assertEquals(4_000L, r.removedMs)
    }

    @Test
    fun `handles dragged past the ends are clamped into the clip`() {
        val r = TrimRange.of(-5_000L, 99_000L, tenSeconds, movingStart = false)
        assertEquals(0L, r.startMs)
        assertEquals(tenSeconds, r.endMs)
    }

    @Test
    fun `crossed handles are swapped rather than producing a negative selection`() {
        val r = TrimRange.of(8_000L, 2_000L, tenSeconds, movingStart = false)
        assertEquals(2_000L, r.startMs)
        assertEquals(8_000L, r.endMs)
        assertTrue(r.selectedMs > 0)
    }

    @Test
    fun `the minimum selection is enforced when the start handle is the one moving`() {
        // Dragging start up into a fixed end must stop the start, not shove the end along.
        val r = TrimRange.of(7_900L, 8_000L, tenSeconds, movingStart = true)
        assertEquals(TrimRange.MIN_SELECTION_MS, r.selectedMs)
        assertEquals(8_000L, r.endMs)
    }

    @Test
    fun `the minimum selection is enforced when the end handle is the one moving`() {
        val r = TrimRange.of(2_000L, 2_100L, tenSeconds, movingStart = false)
        assertEquals(TrimRange.MIN_SELECTION_MS, r.selectedMs)
        assertEquals(2_000L, r.startMs)
    }

    @Test
    fun `the minimum selection cannot push a handle outside the clip`() {
        // Both handles jammed against the end of the video: the correction has to fold backwards.
        val r = TrimRange.of(tenSeconds, tenSeconds, tenSeconds, movingStart = false)
        assertTrue(r.endMs <= tenSeconds)
        assertTrue(r.startMs >= 0L)
        assertEquals(TrimRange.MIN_SELECTION_MS, r.selectedMs)
    }

    @Test
    fun `a clip shorter than the minimum selection is returned whole`() {
        // Otherwise the minimum-length rule would demand a range longer than the video.
        val r = TrimRange.of(100L, 200L, 300L, movingStart = false)
        assertEquals(0L, r.startMs)
        assertEquals(300L, r.endMs)
    }

    @Test
    fun `a zero-duration clip degrades to an empty range instead of dividing by zero`() {
        val r = TrimRange.of(0L, 0L, 0L, movingStart = false)
        assertEquals(0L, r.selectedMs)
        assertEquals(0f, r.startFraction, 0.0001f)
        assertEquals(1f, r.endFraction, 0.0001f)
        assertEquals(0L, r.estimatedSavedBytes(1_000L))
    }

    @Test
    fun `an untrimmed range is recognised as the whole clip`() {
        assertTrue(TrimRange.full(tenSeconds).isWholeClip)
        // Within tolerance: a few pixels of handle rounding is not a trim.
        assertTrue(TrimRange.of(0L, tenSeconds - 100L, tenSeconds, movingStart = false).isWholeClip)
        assertFalse(TrimRange.of(0L, 9_000L, tenSeconds, movingStart = false).isWholeClip)
    }

    @Test
    fun `fractions map the range onto the scrubber`() {
        val r = TrimRange.of(2_500L, 7_500L, tenSeconds, movingStart = false)
        assertEquals(0.25f, r.startFraction, 0.0001f)
        assertEquals(0.75f, r.endFraction, 0.0001f)
    }

    @Test
    fun `estimated saving is proportional to the removed duration`() {
        val r = TrimRange.of(0L, 5_000L, tenSeconds, movingStart = false)
        assertEquals(500L, r.estimatedSavedBytes(1_000L))
    }

    @Test
    fun `estimated saving is zero for an untrimmed clip and never exceeds the source`() {
        assertEquals(0L, TrimRange.full(tenSeconds).estimatedSavedBytes(1_000L))
        val everything = TrimRange(tenSeconds, tenSeconds, tenSeconds)
        assertTrue(everything.estimatedSavedBytes(1_000L) <= 1_000L)
    }

    @Test
    fun `estimated saving is zero when the source size is unknown`() {
        assertEquals(0L, TrimRange.of(0L, 5_000L, tenSeconds, movingStart = false).estimatedSavedBytes(0L))
    }
}
