package com.evernerve.picsift.domain

/** How long Android still keeps something in its trash. */
object TrashDays {
    private const val DAY_MS = 24 * 60 * 60 * 1000L

    /** Rounded up, so the last hours still read as a day. */
    fun left(expiresSec: Long, nowMs: Long): Int =
        ((expiresSec * 1000 - nowMs).coerceAtLeast(0) + DAY_MS - 1).div(DAY_MS).toInt()

    fun label(expiresSec: Long, nowMs: Long): String = when (val days = left(expiresSec, nowMs)) {
        0 -> "Any moment"
        1 -> "1 day"
        else -> "$days days"
    }
}
