package com.evernerve.picsift.domain

import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.MediaItem
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import kotlin.random.Random

/** A handful of photos and videos to go through today. They all come from one month. */
data class DailyPick(val month: YearMonth?, val ids: List<Long>)

object Daily {
    /** Few enough to be over before it feels like work. */
    const val COUNT = 10

    /** What still waits for a decision. Put off for later is not decided. */
    fun open(items: List<MediaItem>, decisions: Map<Long, Decision>): List<MediaItem> =
        items.filter { decisions[it.id] != Decision.KEEP && decisions[it.id] != Decision.DELETE }

    /**
     * Chooses what to look at on [today], or null when everything has been decided.
     *
     * The same calendar month in an earlier year comes first: in December, an old December is a
     * small trip back rather than a chore. The photos are neighbours, so they tell one story and
     * near-identical shots can be compared.
     *
     * Seeded with the date, so the same day always gives the same answer.
     *
     * @param round 0 for the ten of the day, and another number for each ten asked for after that.
     */
    fun choose(
        months: Map<YearMonth?, List<MediaItem>>,
        decisions: Map<Long, Decision>,
        today: LocalDate,
        nowMs: Long,
        round: Int = 0,
    ): DailyPick? {
        val open = months
            .mapValues { (_, items) -> open(items, decisions) }
            .filterValues { it.isNotEmpty() }
        if (open.isEmpty()) return null

        val full = open.filter { (month, items) -> month != null && items.size >= COUNT }.keys.toList()
        val yearsAgo = full.filter { it!!.monthValue == today.monthValue && it.year < today.year }
        val random = Random(today.toEpochDay() + round * 1_000_000L)
        val month = when {
            yearsAgo.isNotEmpty() -> yearsAgo.random(random)
            full.isNotEmpty() -> full.random(random)
            else -> open.maxBy { it.value.size }.key
        }

        val items = SweepState.reviewOrder(open.getValue(month), nowMs)
        val start = random.nextInt((items.size - COUNT).coerceAtLeast(0) + 1)
        return DailyPick(month, items.drop(start).take(COUNT).map { it.id })
    }

    /** How many days in a row, once [today] is done. [lastDone] is the last day that was. */
    fun streak(lastDone: LocalDate?, streak: Int, today: LocalDate): Int = when (lastDone) {
        today -> streak
        today.minusDays(1) -> streak + 1
        else -> 1
    }

    /** Time until the next [hour] o'clock that is at least [notBefore] away. */
    fun untilNext(hour: Int, now: LocalDateTime, notBefore: Duration = Duration.ZERO): Duration {
        var next = now.toLocalDate().atTime(hour, 0)
        while (!next.isAfter(now.plus(notBefore))) next = next.plusDays(1)
        return Duration.between(now, next)
    }
}
