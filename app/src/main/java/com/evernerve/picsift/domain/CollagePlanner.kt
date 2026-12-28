package com.evernerve.picsift.domain

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

/** Where one photo sits on the collage canvas, in output pixels. */
data class CollagePlacement(
    val index: Int,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
)

data class CollageLayout(
    val width: Int,
    val height: Int,
    val placements: List<CollagePlacement>,
) {
    val totalPixels: Long get() = width.toLong() * height
}

/**
 * Arranges photos into a justified grid: rows of uniform height, each row scaled to fill the width.
 *
 * Nothing is cropped and nothing is stretched. Every photo keeps its exact aspect ratio; only the
 * uniform scale changes. That is what "without losing picture info" can actually mean once the
 * collage has to be smaller than the originals put together — the alternative, packing at native
 * resolution, produces a file larger than everything it replaces, which defeats the purpose.
 */
object CollagePlanner {

    /** Gap between photos, and around the edge, as a fraction of the canvas width. */
    private const val GAP_FRACTION = 0.008f

    /** Nominal width used to decide row composition before the canvas is scaled to its budget. */
    private const val NOMINAL_WIDTH = 1_000f

    /** The shape to aim for: upright, like the phone it is looked at on and the photos it holds. */
    private const val TARGET_ASPECT = 0.7

    /** Narrower than any phone. Two upright photos go side by side rather than into a ribbon. */
    private const val NARROWEST_ASPECT = 0.4

    /** Hard ceiling on output pixels, whatever the count. Beyond this, encoding gets slow and the
     *  bitmap gets risky on modest devices. */
    const val MAX_PIXELS = 16_000_000L

    /** Pixels allotted to a collage of one photo. The budget grows from here. */
    private const val BASE_PIXELS = 4_000_000.0

    /**
     * Output pixel budget for [count] photos.
     *
     * Grows with the square root of the count rather than linearly, which is the whole storage
     * argument. Four 12-megapixel photos are 48 MP together; this budget gives their collage about
     * 8 MP, so the result is several times smaller than what it replaces. A linear budget would just
     * reproduce the originals side by side and save nothing.
     *
     * Sub-linear growth also keeps each photo legible: doubling the count does not halve the space
     * each one gets.
     */
    fun budgetFor(count: Int): Long {
        if (count <= 0) return 0L
        return (BASE_PIXELS * sqrt(count.toDouble())).roundToLong().coerceAtMost(MAX_PIXELS)
    }

    /**
     * Builds the layout.
     *
     * @param aspects width/height for each photo, in display orientation.
     * @param budgetPixels total output pixels to aim for; defaults to [budgetFor].
     */
    fun plan(aspects: List<Float>, budgetPixels: Long = budgetFor(aspects.size)): CollageLayout {
        val safe = aspects.map { if (it.isFinite() && it > 0f) it else 1f }
        if (safe.isEmpty() || budgetPixels <= 0L) return CollageLayout(0, 0, emptyList())

        val gap = NOMINAL_WIDTH * GAP_FRACTION
        val rows = groupIntoRows(safe)

        // Lay the rows out at the nominal width to discover the canvas proportions.
        var nominalHeight = gap
        val nominalRows = rows.map { row ->
            val aspectSum = row.sumOf { safe[it].toDouble() }.toFloat()
            val available = NOMINAL_WIDTH - gap * (row.size + 1)
            val rowHeight = if (aspectSum > 0f) available / aspectSum else NOMINAL_WIDTH
            val top = nominalHeight
            nominalHeight += rowHeight + gap
            row to (top to rowHeight)
        }

        // Scale the whole canvas so its area matches the budget while keeping its proportions.
        val canvasAspect = NOMINAL_WIDTH / nominalHeight
        val scaledWidth = sqrt(budgetPixels.toDouble() * canvasAspect).toFloat()
        val scale = scaledWidth / NOMINAL_WIDTH

        val outWidth = (NOMINAL_WIDTH * scale).roundToInt().coerceAtLeast(1)
        val outHeight = (nominalHeight * scale).roundToInt().coerceAtLeast(1)
        val outGap = gap * scale

        val placements = ArrayList<CollagePlacement>(safe.size)
        nominalRows.forEach { (row, geometry) ->
            val (top, rowHeight) = geometry
            var x = outGap
            val y = top * scale
            val h = rowHeight * scale
            row.forEach { index ->
                val w = h * safe[index]
                placements += CollagePlacement(
                    index = index,
                    x = x.roundToInt(),
                    y = y.roundToInt(),
                    // At least one pixel: a sliver-thin photo must still be drawable rather than
                    // collapsing to a zero-width rectangle the canvas silently ignores.
                    width = w.roundToInt().coerceAtLeast(1),
                    height = h.roundToInt().coerceAtLeast(1),
                )
                x += w + outGap
            }
        }

        return CollageLayout(outWidth, outHeight, placements)
    }

    /**
     * Splits the photos, in order, into the number of rows that brings the canvas closest to
     * [TARGET_ASPECT].
     *
     * Filling rows up one after the other looks simpler, but it puts three upright photos side by
     * side and makes a wide strip out of them.
     */
    private fun groupIntoRows(aspects: List<Float>): List<List<Int>> {
        // Gaps left out: they are the same few pixels whichever way the photos are split.
        fun canvasAspect(rows: List<List<Int>>): Double =
            1.0 / rows.sumOf { row -> 1.0 / row.sumOf { aspects[it].toDouble() } }

        val splits = (1..aspects.size).map { balancedRows(aspects, it) }
        return splits
            .filter { canvasAspect(it) >= NARROWEST_ASPECT }
            .ifEmpty { splits.take(1) }
            .minBy { abs(ln(canvasAspect(it) / TARGET_ASPECT)) }
    }

    /** [count] rows of about the same height, so no photo ends up far larger than the others. */
    private fun balancedRows(aspects: List<Float>, count: Int): List<List<Int>> {
        val total = aspects.sum()
        val rows = mutableListOf<List<Int>>()
        var next = 0
        var placed = 0f
        repeat(count) { row ->
            val goal = total * (row + 1) / count
            val rowsAfter = count - row - 1
            val start = next
            do {
                placed += aspects[next]
                next++
            } while (
                aspects.size - next > rowsAfter &&
                (rowsAfter == 0 || placed + aspects[next] / 2 <= goal)
            )
            rows += (start until next).toList()
        }
        return rows
    }
}
