package com.evernerve.picsift.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Trivial set arithmetic, tested because it decides whether the ledger tells the truth about what
 * was deleted. Get this wrong and the app either claims to have deleted files that are still on the
 * phone, or re-offers files that are already gone.
 */
class TrashReconciliationTest {

    @Test
    fun `items no longer present were trashed`() {
        assertEquals(
            setOf(1L, 3L),
            TrashReconciliation.trashed(requested = setOf(1L, 2L, 3L), stillPresent = setOf(2L)),
        )
    }

    @Test
    fun `nothing trashed when everything is still there`() {
        // The user cancelled the system dialog outright.
        assertTrue(
            TrashReconciliation.trashed(
                requested = setOf(1L, 2L),
                stillPresent = setOf(1L, 2L),
            ).isEmpty()
        )
    }

    @Test
    fun `everything trashed when nothing comes back`() {
        assertEquals(
            setOf(1L, 2L),
            TrashReconciliation.trashed(requested = setOf(1L, 2L), stillPresent = emptySet()),
        )
    }

    @Test
    fun `a partial selection inside the system dialog is handled`() {
        // The OS dialog lets the user deselect individual items, so asking about five and losing
        // three is an ordinary outcome, not an error.
        assertEquals(
            setOf(2L, 4L, 5L),
            TrashReconciliation.trashed(
                requested = setOf(1L, 2L, 3L, 4L, 5L),
                stillPresent = setOf(1L, 3L),
            ),
        )
    }

    @Test
    fun `unrelated present ids never count as trashed`() {
        // The existence query is chunked and could return ids outside the batch; they must not
        // affect the result either way.
        assertEquals(
            setOf(1L),
            TrashReconciliation.trashed(
                requested = setOf(1L, 2L),
                stillPresent = setOf(2L, 99L, 100L),
            ),
        )
    }

    @Test
    fun `an empty request trashes nothing`() {
        assertTrue(
            TrashReconciliation.trashed(requested = emptySet(), stillPresent = setOf(1L)).isEmpty()
        )
    }
}
