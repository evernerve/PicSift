package com.evernerve.picsift.domain

import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Test

class MonthProgressTest {

    private fun item(id: Long, size: Long = 10L) =
        MediaItem(id, MediaType.IMAGE, size, null, null, null, "$id.jpg")

    @Test
    fun `counts keeps, deletes and skips`() {
        val p = MonthProgress.of(
            listOf(item(1), item(2, size = 30L), item(3), item(4)),
            mapOf(1L to Decision.KEEP, 2L to Decision.DELETE, 3L to Decision.SKIP),
        )
        assertEquals(MonthProgress(decided = 2, skipped = 1, pendingDelete = 1, pendingDeleteBytes = 30L), p)
    }

    @Test
    fun `decisions about items no longer shown are ignored`() {
        // Item 2 has been moved to trash, or filtered out: its ledger row must not count.
        val p = MonthProgress.of(
            listOf(item(1), item(3)),
            mapOf(2L to Decision.DELETE, 3L to Decision.KEEP),
        )
        assertEquals(MonthProgress(decided = 1), p)
    }
}
