package com.evernerve.picsift.domain

import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

class DailyTest {

    private val today = LocalDate.of(2026, 12, 28)
    private val nowMs = 1_800_000_000_000L

    private fun items(ids: LongRange) = ids.map { id ->
        MediaItem(
            id = id,
            type = MediaType.IMAGE,
            sizeBytes = 1_000,
            dateTakenMs = 1_600_000_000_000L + id * 60_000,
            dateModifiedSec = null,
            durationMs = null,
            displayName = "$id.jpg",
            width = 3,
            height = 4,
        )
    }

    private fun choose(
        months: Map<YearMonth?, List<MediaItem>>,
        decisions: Map<Long, Decision> = emptyMap(),
        on: LocalDate = today,
    ) = Daily.choose(months, decisions, on, nowMs)

    @Test
    fun `the same month of an earlier year comes first`() {
        val months = mapOf(
            YearMonth.of(2026, 12) to items(1L..50L),
            YearMonth.of(2026, 7) to items(51L..100L),
            YearMonth.of(2023, 12) to items(101L..150L),
        )
        assertEquals(YearMonth.of(2023, 12), choose(months)!!.month)
    }

    @Test
    fun `it is ten neighbours nobody has decided on`() {
        val decided = (1L..20L).associateWith { if (it % 2 == 0L) Decision.KEEP else Decision.DELETE }
        val pick = choose(mapOf(YearMonth.of(2025, 5) to items(1L..60L)), decided)!!
        assertEquals(Daily.COUNT, pick.ids.size)
        assertTrue(pick.ids.none { it in decided })
        assertEquals((pick.ids.first()..pick.ids.last()).toList(), pick.ids)
    }

    @Test
    fun `the same day gives the same photos and a month of days does not`() {
        val months = mapOf(YearMonth.of(2025, 5) to items(1L..500L))
        assertEquals(choose(months), choose(months))
        assertTrue((0L..30L).map { choose(months, on = today.plusDays(it)) }.distinct().size > 20)
    }

    @Test
    fun `each further round is another ten until nothing is left`() {
        val months = mapOf(YearMonth.of(2024, 3) to items(1L..25L), YearMonth.of(2023, 7) to items(101L..112L))
        val decided = mutableMapOf<Long, Decision>()
        val rounds = generateSequence {
            Daily.choose(months, decided, today, nowMs, round = decided.size)?.also { pick ->
                pick.ids.forEach { decided[it] = Decision.KEEP }
            }
        }.toList()
        assertEquals(37, rounds.sumOf { it.ids.size })
        assertEquals(37, rounds.flatMap { it.ids }.toSet().size)
        assertEquals(10, rounds.first().ids.size)
    }

    @Test
    fun `a photo put off for later can come up`() {
        val pick = choose(mapOf(YearMonth.of(2025, 5) to items(1L..3L)), mapOf(2L to Decision.SKIP))!!
        assertEquals(listOf(1L, 2L, 3L), pick.ids)
    }

    @Test
    fun `leftovers are offered, also without a date, and nothing once all is decided`() {
        val months = mapOf<YearMonth?, List<MediaItem>>(null to items(1L..2L))
        assertEquals(DailyPick(null, listOf(1L, 2L)), choose(months))
        assertNull(choose(months, mapOf(1L to Decision.KEEP, 2L to Decision.DELETE)))
        assertNull(choose(emptyMap()))
    }

    @Test
    fun `a streak grows by one a day and starts over after a gap`() {
        assertEquals(1, Daily.streak(null, 0, today))
        assertEquals(5, Daily.streak(today.minusDays(1), 4, today))
        assertEquals(4, Daily.streak(today, 4, today))
        assertEquals(1, Daily.streak(today.minusDays(2), 4, today))
    }

    @Test
    fun `the reminder waits for the next time the clock shows the hour`() {
        val now = LocalDateTime.of(2026, 12, 28, 18, 45)
        assertEquals(Duration.ofMinutes(15), Daily.untilNext(19, now))
        assertEquals(Duration.ofMinutes(14 * 60 + 15), Daily.untilNext(9, now))
        assertEquals(Duration.ofDays(1), Daily.untilNext(19, now.withHour(19).withMinute(0)))
    }

    @Test
    fun `a run that is slightly early books tomorrow`() {
        val now = LocalDateTime.of(2026, 12, 28, 18, 59)
        assertEquals(
            Duration.ofDays(1).plusMinutes(1),
            Daily.untilNext(19, now, notBefore = Duration.ofMinutes(30)),
        )
    }
}
