package com.evernerve.picsift.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SamplingTest {

    private val hundred = (1..100).toList()

    @Test
    fun `returns the whole list when it is no longer than the requested count`() {
        assertEquals(listOf(1, 2, 3), listOf(1, 2, 3).stableSample(4, seed = 7))
        assertEquals(listOf(1, 2, 3), listOf(1, 2, 3).stableSample(3, seed = 7))
    }

    @Test
    fun `returns exactly the requested count from a longer list`() {
        assertEquals(4, hundred.stableSample(4, seed = 42).size)
    }

    @Test
    fun `never repeats an element`() {
        val sample = hundred.stableSample(10, seed = 3)
        assertEquals(sample.size, sample.toSet().size)
    }

    @Test
    fun `every sampled element came from the source list`() {
        assertTrue(hundred.stableSample(8, seed = 11).all { it in hundred })
    }

    @Test
    fun `the same seed always yields the same sample`() {
        // This is the property the UI depends on. Without it, thumbnails would reshuffle on every
        // recomposition -- visibly worse than simply taking the first few items.
        val first = hundred.stableSample(4, seed = 2026)
        repeat(5) {
            assertEquals(first, hundred.stableSample(4, seed = 2026))
        }
    }

    @Test
    fun `handles the empty list and non-positive counts`() {
        assertEquals(emptyList<Int>(), emptyList<Int>().stableSample(4, seed = 1))
        assertEquals(emptyList<Int>(), hundred.stableSample(0, seed = 1))
        assertEquals(emptyList<Int>(), hundred.stableSample(-3, seed = 1))
    }

    @Test
    fun `a negative seed is as valid as any other`() {
        val sample = hundred.stableSample(4, seed = -8_675_309)
        assertEquals(4, sample.size)
        assertEquals(sample, hundred.stableSample(4, seed = -8_675_309))
    }

    @Test
    fun `sampling one item beyond the list length still terminates`() {
        // Guards the collision-retry loop: count == size - 1 is its worst case, where most draws
        // hit an index already chosen.
        val sample = (1..5).toList().stableSample(4, seed = 99)
        assertEquals(4, sample.size)
        assertEquals(sample.size, sample.toSet().size)
    }
}
