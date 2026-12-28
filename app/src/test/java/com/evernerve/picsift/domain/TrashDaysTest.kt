package com.evernerve.picsift.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class TrashDaysTest {
    private val day = 24 * 60 * 60L

    @Test
    fun `days are rounded up`() {
        assertEquals("30 days", TrashDays.label(30 * day, nowMs = 0))
        assertEquals("30 days", TrashDays.label(30 * day, nowMs = 60_000))
        assertEquals("1 day", TrashDays.label(100, nowMs = 0))
    }

    @Test
    fun `what is overdue can go any moment`() {
        assertEquals("Any moment", TrashDays.label(10, nowMs = 20_000))
    }
}
