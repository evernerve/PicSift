package com.evernerve.picsift.domain

import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.domain.model.MediaType

/**
 * Photos of the same thing, taken within moments of each other, best one first.
 *
 * A favourite is never up for deletion, so a group can keep more than its best shot.
 */
data class ShotGroup(val photos: List<MediaItem>, val reason: String) {
    val best: MediaItem get() = photos.first()
    val keep: List<MediaItem> get() = photos.filter { it == best || it.isFavorite }
    val bin: List<MediaItem> get() = photos - keep.toSet()
}

object SimilarShots {

    /** Tested on photos and video stills: re-shots of a scene stay above this. */
    private const val SAME = 0.88f

    /** How far the last shot of a group may have drifted from its first. */
    private const val DRIFT = 0.80f

    private const val GAP_MS = 2 * 60_000L

    /**
     * Finds the groups among [items], in the order they were taken.
     *
     * Screenshots and paper are left out. Two pages of text look alike to the model and say
     * something different.
     */
    fun find(items: List<MediaItem>, traits: Map<Long, Traits>, nowMs: Long): List<List<MediaItem>> {
        val groups = mutableListOf<MutableList<MediaItem>>()
        val open = ArrayDeque<MutableList<MediaItem>>()
        fun time(item: MediaItem) = MonthBucketing.effectiveTimestampMs(item.dateTakenMs, item.dateModifiedSec, nowMs)

        SweepState.reviewOrder(items, nowMs).forEach { item ->
            val own = traits[item.id] ?: return@forEach
            val at = time(item) ?: return@forEach
            if (item.type != MediaType.IMAGE || item.isScreenshot || own.receipt >= 0.5f) return@forEach

            open.removeAll { at - time(it.last())!! > GAP_MS }
            // The latest group first: two subjects shot in turns are two groups.
            val group = open.lastOrNull {
                Meaning.likeness(own.meaning, traits.getValue(it.last().id).meaning) >= SAME &&
                    Meaning.likeness(own.meaning, traits.getValue(it.first().id).meaning) >= DRIFT
            }
            if (group != null) group += item else mutableListOf(item).let {
                groups += it
                open += it
            }
        }
        return groups.filter { it.size > 1 }
    }

    /** Puts the best shot first: open eyes before closed ones, then the crispest. */
    fun rank(photos: List<MediaItem>, traits: Map<Long, Traits>): ShotGroup {
        fun closed(item: MediaItem) = traits[item.id]?.closedEyes ?: 0
        fun sharp(item: MediaItem) = traits[item.id]?.sharpness ?: 0f
        val ranked = photos.sortedWith(
            compareByDescending<MediaItem> { it.isFavorite }
                .thenBy(::closed)
                .thenByDescending(::sharp)
                .thenByDescending { it.sizeBytes }
                .thenBy { it.id }
        )
        val best = ranked.first()
        val others = ranked.drop(1)
        return ShotGroup(
            photos = ranked,
            reason = when {
                best.isFavorite -> "Your favourite"
                others.any { closed(it) > closed(best) } -> "Eyes open"
                others.all { sharp(best) > sharp(it) * 1.03f } -> "Sharpest of the group"
                else -> "Hardly any difference"
            },
        )
    }
}
