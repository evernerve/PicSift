package com.evernerve.picsift.domain

import kotlin.random.Random

/**
 * Picks [count] items spread across a list, pseudo-randomly but *deterministically* for a
 * given [seed].
 *
 * Determinism is the whole point. A genuinely random pick would choose different thumbnails on
 * every recomposition, so tiles would visibly shuffle while scrolling and again after every
 * rescan -- worse than simply taking the first few. Seeding from the month key means a month
 * always shows the same faces, while different months show different ones.
 *
 * Indices are drawn directly rather than shuffling the list, so this stays O(count) even for a
 * month holding several thousand items.
 */
fun <T> List<T>.stableSample(count: Int, seed: Int): List<T> {
    if (count <= 0 || isEmpty()) return emptyList()
    if (size <= count) return this

    val random = Random(seed)
    val chosen = LinkedHashSet<Int>(count)

    // Bounded attempts: with size > count, collisions are the only failure mode and they are
    // rare, but an unbounded loop on a pathological seed is not worth the risk.
    var attempts = 0
    val limit = count * 12
    while (chosen.size < count && attempts < limit) {
        chosen += random.nextInt(size)
        attempts++
    }

    // Fill deterministically from the front if collisions left us short.
    if (chosen.size < count) {
        var i = 0
        while (chosen.size < count && i < size) {
            chosen += i
            i++
        }
    }

    return chosen.map { this[it] }
}
