package com.evernerve.picsift.domain

import com.evernerve.picsift.feature.summary.CommitResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommitResultTest {

    @Test
    fun `nothing is said when everything left`() {
        val result = CommitResult(requested = 3, trashed = 3, bytes = 10, allowed = true)
        assertNull(result.leftover)
        assertFalse(result.refused)
    }

    @Test
    fun `a photo Android would not move is named and can be left`() {
        val result = CommitResult(requested = 3, trashed = 2, bytes = 10, allowed = true)
        assertTrue(result.refused)
        assertEquals(1, result.keptBack)
        assertNotNull(result.leftover)
        assertTrue("(in Snapchat)" in result.copy(stuckIn = listOf("Snapchat")).leftover!!)
    }

    @Test
    fun `a dialog answered with no is not a refusal`() {
        val result = CommitResult(requested = 3, trashed = 0, bytes = 0, allowed = false)
        assertFalse(result.refused)
        assertNotNull(result.leftover)
    }
}
