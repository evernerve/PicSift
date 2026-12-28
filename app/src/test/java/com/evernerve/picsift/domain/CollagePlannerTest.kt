package com.evernerve.picsift.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The collage layout has to satisfy three promises at once: no cropping, no distortion, and a result
 * smaller than the photos it replaces. These tests pin all three, because breaking any one of them
 * quietly turns the feature into something nobody asked for.
 */
class CollagePlannerTest {

    private val landscape = 4f / 3f
    private val portrait = 3f / 4f
    private val square = 1f

    // ---------- the storage promise ----------

    @Test
    fun `the budget grows sub-linearly, so more photos do not mean a bigger file`() {
        val one = CollagePlanner.budgetFor(1)
        val four = CollagePlanner.budgetFor(4)
        val sixteen = CollagePlanner.budgetFor(16)

        // Four times the photos, only twice the pixels.
        assertEquals(2.0, four.toDouble() / one, 0.01)
        assertEquals(4.0, sixteen.toDouble() / one, 0.01)
    }

    @Test
    fun `a collage is far smaller than the photos it replaces`() {
        // Four 12-megapixel photos are 48 MP together.
        val sourcePixels = 4L * 12_000_000
        val budget = CollagePlanner.budgetFor(4)
        assertTrue(
            "collage budget $budget should be well under $sourcePixels",
            budget < sourcePixels / 4,
        )
    }

    @Test
    fun `the budget is capped however many photos are added`() {
        assertEquals(CollagePlanner.MAX_PIXELS, CollagePlanner.budgetFor(1_000))
    }

    @Test
    fun `the planned canvas respects its budget`() {
        listOf(2, 3, 5, 9, 14).forEach { count ->
            val layout = CollagePlanner.plan(List(count) { landscape })
            val budget = CollagePlanner.budgetFor(count)
            // Rounding to whole pixels can nudge it slightly; a few percent is fine.
            assertTrue(
                "count=$count produced ${layout.totalPixels} against budget $budget",
                layout.totalPixels <= budget * 1.05,
            )
        }
    }

    // ---------- the shape ----------

    @Test
    fun `three or more upright photos make an upright collage`() {
        (3..14).forEach { count ->
            val layout = CollagePlanner.plan(List(count) { portrait })
            assertTrue(
                "$count upright photos made a ${layout.width}x${layout.height} collage",
                layout.height > layout.width,
            )
        }
    }

    @Test
    fun `wide photos are stacked instead of lined up into a strip`() {
        (2..14).forEach { count ->
            val layout = CollagePlanner.plan(List(count) { landscape })
            assertTrue(
                "$count wide photos made a ${layout.width}x${layout.height} collage",
                layout.width.toFloat() / layout.height in 0.4f..1.1f,
            )
        }
    }

    @Test
    fun `photos stay in the order they were added`() {
        val layout = CollagePlanner.plan(listOf(portrait, landscape, square, portrait, portrait, landscape, square))
        assertEquals((0..6).toList(), layout.placements.map { it.index })
    }

    // ---------- the no-distortion promise ----------

    @Test
    fun `every photo keeps its aspect ratio`() {
        val aspects = listOf(landscape, portrait, square, 2.5f, 0.4f)
        val layout = CollagePlanner.plan(aspects)

        layout.placements.forEach { p ->
            val got = p.width.toFloat() / p.height
            val want = aspects[p.index]
            // Placements are rounded to whole pixels, so a small tolerance is expected.
            assertEquals("photo ${p.index} distorted", want, got, want * 0.05f)
        }
    }

    @Test
    fun `every photo is placed exactly once`() {
        val layout = CollagePlanner.plan(List(7) { square })
        assertEquals(7, layout.placements.size)
        assertEquals((0..6).toSet(), layout.placements.map { it.index }.toSet())
    }

    @Test
    fun `photos in a row share a height and do not overlap`() {
        val layout = CollagePlanner.plan(List(6) { landscape })
        val rows = layout.placements.groupBy { it.y }

        rows.values.forEach { row ->
            val heights = row.map { it.height }.distinct()
            assertTrue("a row must have one height, got $heights", heights.size == 1)

            val sorted = row.sortedBy { it.x }
            sorted.zipWithNext().forEach { (left, right) ->
                assertTrue("photos overlap", left.x + left.width <= right.x)
            }
        }
    }

    @Test
    fun `nothing is placed outside the canvas`() {
        val layout = CollagePlanner.plan(listOf(landscape, portrait, square, 1.8f, 0.6f, 1.2f))
        layout.placements.forEach { p ->
            assertTrue("x negative", p.x >= 0)
            assertTrue("y negative", p.y >= 0)
            assertTrue("overflows right: ${p.x + p.width} > ${layout.width}", p.x + p.width <= layout.width + 2)
            assertTrue("overflows bottom", p.y + p.height <= layout.height + 2)
        }
    }

    // ---------- degenerate input ----------

    @Test
    fun `no photos produces an empty layout rather than a crash`() {
        val layout = CollagePlanner.plan(emptyList())
        assertEquals(0, layout.width)
        assertEquals(0, layout.height)
        assertTrue(layout.placements.isEmpty())
    }

    @Test
    fun `a single photo still lays out`() {
        val layout = CollagePlanner.plan(listOf(landscape))
        assertEquals(1, layout.placements.size)
        assertTrue(layout.width > 0 && layout.height > 0)
    }

    @Test
    fun `nonsense aspect ratios fall back to square instead of producing zero-size boxes`() {
        // MediaStore reports zero dimensions often enough that this is a real input, not a fiction.
        val layout = CollagePlanner.plan(listOf(0f, Float.NaN, -3f, Float.POSITIVE_INFINITY))
        assertEquals(4, layout.placements.size)
        layout.placements.forEach {
            assertTrue("zero-size placement", it.width > 0 && it.height > 0)
        }
    }

    @Test
    fun `extreme panoramas still get a drawable box`() {
        val layout = CollagePlanner.plan(listOf(12f, 0.08f, 1f))
        layout.placements.forEach {
            assertTrue("panorama collapsed to nothing", it.width >= 1 && it.height >= 1)
        }
    }

    @Test
    fun `a large set stays within the pixel ceiling`() {
        val layout = CollagePlanner.plan(List(30) { landscape })
        assertTrue(layout.totalPixels <= CollagePlanner.MAX_PIXELS * 1.05)
        assertEquals(30, layout.placements.size)
    }
}
