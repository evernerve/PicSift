package com.evernerve.picsift.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoExportPlanTest {

    private val tenSeconds = 10_000L
    private val hundredMb = 100_000_000L

    private fun plan(
        start: Long = 0L,
        end: Long = tenSeconds,
        speed: Float = 1f,
        target: Int? = null,
        width: Int = 1920,
        height: Int = 1080,
        bytes: Long = hundredMb,
    ) = VideoExportPlan(
        range = TrimRange(start, end, tenSeconds),
        speed = speed,
        targetShortSide = target,
        sourceBytes = bytes,
        sourceWidth = width,
        sourceHeight = height,
    )

    // ---------- what counts as a change ----------

    @Test
    fun `an untouched plan changes nothing`() {
        val p = plan()
        assertFalse(p.changesAnything)
        assertEquals(0L, p.savedBytes)
    }

    @Test
    fun `each of trim speed and resolution counts as a change on its own`() {
        assertTrue(plan(end = 5_000L).changesAnything)
        assertTrue(plan(speed = 2f).changesAnything)
        assertTrue(plan(target = 720).changesAnything)
    }

    // ---------- duration ----------

    @Test
    fun `speeding up shortens the result proportionally`() {
        assertEquals(5_000L, plan(speed = 2f).keptMs)
        assertEquals(2_500L, plan(speed = 4f).keptMs)
    }

    @Test
    fun `trimming and speed compose`() {
        // Half the clip at 2x is a quarter of the original running time.
        assertEquals(2_500L, plan(end = 5_000L, speed = 2f).keptMs)
    }

    @Test
    fun `a zero or negative speed cannot produce a nonsense duration`() {
        assertEquals(tenSeconds, plan(speed = 0f).keptMs)
    }

    // ---------- resolution ----------

    @Test
    fun `pixel factor is the square of the linear scale`() {
        // 1080 -> 540 halves each side, so a quarter of the pixels.
        assertEquals(0.25f, plan(target = 540).pixelFactor, 0.001f)
    }

    @Test
    fun `a target at or above the source resolution changes nothing`() {
        assertEquals(1f, plan(target = 1080).pixelFactor, 0.0001f)
        assertEquals(1f, plan(target = 1440).pixelFactor, 0.0001f)
        assertNull(plan(target = 1080).targetHeightOrNull())
    }

    @Test
    fun `short side is used, so portrait and landscape scale identically`() {
        val landscape = plan(target = 720, width = 1920, height = 1080)
        val portrait = plan(target = 720, width = 1080, height = 1920)
        assertEquals(landscape.pixelFactor, portrait.pixelFactor, 0.0001f)

        // ...but the height Media3 is asked for differs, because it scales by height.
        assertEquals(720, landscape.targetHeightOrNull())
        assertEquals(1280, portrait.targetHeightOrNull())
    }

    @Test
    fun `the requested height is always even`() {
        // Odd dimensions are rejected by most hardware encoders.
        val heights = listOf(1080, 1920, 1081, 999, 721).flatMap { h ->
            VideoExportPlan.SHORT_SIDE_OPTIONS.map { t ->
                plan(target = t, width = 4000, height = h).targetHeightOrNull()
            }
        }
        assertTrue(heights.filterNotNull().all { it % 2 == 0 })
    }

    @Test
    fun `unknown source dimensions degrade to no resolution change`() {
        assertNull(plan(target = 720, width = 0, height = 0).targetHeightOrNull())
        assertEquals(1f, plan(target = 720, width = 0, height = 0).pixelFactor, 0.0001f)
    }

    // ---------- size estimates ----------

    // JUnit's three-argument assertEquals only exists for Double and Float, so a byte count has to
    // be compared as a Double. Asserting on Longs with a tolerance simply does not compile.

    @Test
    fun `halving the duration roughly halves the size`() {
        assertEquals(
            (hundredMb / 2).toDouble(),
            plan(end = 5_000L).estimatedBytes.toDouble(),
            1_000_000.0,
        )
    }

    @Test
    fun `duration and resolution savings compound`() {
        // Half the length at a quarter of the pixels is about an eighth of the bytes.
        val p = plan(end = 5_000L, target = 540)
        assertEquals((hundredMb / 8).toDouble(), p.estimatedBytes.toDouble(), 2_000_000.0)
    }

    @Test
    fun `an estimate never exceeds the source or goes negative`() {
        val p = plan(end = tenSeconds, target = null)
        assertTrue(p.estimatedBytes <= hundredMb)
        assertTrue(p.savedBytes >= 0L)
    }

    @Test
    fun `a zero-length source does not divide by zero`() {
        val p = VideoExportPlan(
            range = TrimRange(0L, 0L, 0L),
            speed = 1f,
            targetShortSide = 720,
            sourceBytes = hundredMb,
            sourceWidth = 1920,
            sourceHeight = 1080,
        )
        assertEquals(1f, p.durationFactor, 0.0001f)
        assertTrue(p.estimatedBytes in 0L..hundredMb)
    }

    // ---------- which options to offer ----------

    @Test
    fun `only targets smaller than the source are offered`() {
        // Judged on the short side: a 4K clip is 2160 tall, so every option is a genuine reduction.
        assertEquals(listOf(1440, 1080, 720, 480), VideoExportPlan.optionsFor(3840, 2160))
        assertEquals(listOf(720, 480), VideoExportPlan.optionsFor(1920, 1080))
        assertEquals(listOf(480), VideoExportPlan.optionsFor(1280, 720))
    }

    @Test
    fun `orientation does not change which options are offered`() {
        // A portrait 1080x1920 clip is the same 1080-short-side video as landscape 1920x1080.
        assertEquals(
            VideoExportPlan.optionsFor(1920, 1080),
            VideoExportPlan.optionsFor(1080, 1920),
        )
    }

    @Test
    fun `a small source offers nothing, rather than offering to enlarge it`() {
        assertTrue(VideoExportPlan.optionsFor(640, 480).isEmpty())
        assertTrue(VideoExportPlan.optionsFor(0, 0).isEmpty())
    }
}
