package com.evernerve.picsift.domain

import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.EditKind
import com.evernerve.picsift.domain.model.MediaItem

enum class SweepPhase {
    /** Working through items that have never been judged. */
    MAIN,

    /** The main pass is done; replaying everything that was skipped. */
    SKIPS,

    /** Nothing left to judge -- time for the month summary. */
    DONE,
}

/**
 * The entire state of a sweep session, derived from just two inputs: the month's items and the
 * decisions recorded against them.
 *
 * There is deliberately **no cursor**. An index into a list is a second source of truth that can
 * drift out of step with the decisions — the classic bug being an undo that moves the index but
 * not the data, or a resume that lands on an already-judged item. Here "where am I" is computed,
 * so it cannot disagree with "what have I decided".
 *
 * The cost is recomputing a couple of filters per change, which for a few hundred items is
 * nothing. The benefit is that resume, undo and revisit all fall out for free.
 */
data class SweepState(
    /** The month's items in review order (chronological). */
    val items: List<MediaItem>,
    val decisions: Map<Long, Decision>,
    /** Set when the user taps a filmstrip thumbnail to revisit an earlier item. */
    val focusedId: Long? = null,
    /**
     * Which items were edited, and how. Kept beside the decisions rather than merged into them
     * because an edit is a modifier on a keep, not a competing verdict.
     */
    val edits: Map<Long, EditKind> = emptyMap(),
    /** Similar shots among the items. Each group is judged as one card. */
    val groups: List<ShotGroup> = emptyList(),
    /** How likely each item is to be deleted, or null when nothing has been learned yet. */
    val chances: Map<Long, Float>? = null,
) {
    private val groupById: Map<Long, ShotGroup> =
        groups.flatMap { group -> group.photos.map { it.id to group } }.toMap()

    /** Never judged at all. */
    val pending: List<MediaItem> = items.filter { decisions[it.id] == null }

    /** Explicitly deferred, awaiting the replay pass. */
    val skipped: List<MediaItem> = items.filter { decisions[it.id] == Decision.SKIP }

    /** Judged KEEP or DELETE. A skip is not a decision, so it is not counted here. */
    val decidedCount: Int =
        items.count { decisions[it.id].let { d -> d == Decision.KEEP || d == Decision.DELETE } }

    val markedForDeletion: List<MediaItem> = items.filter { decisions[it.id] == Decision.DELETE }

    val phase: SweepPhase = when {
        pending.isNotEmpty() -> SweepPhase.MAIN
        skipped.isNotEmpty() -> SweepPhase.SKIPS
        else -> SweepPhase.DONE
    }

    /**
     * The card on top of the deck.
     *
     * A focused item wins, so revisiting an earlier decision works. Otherwise it is the next
     * unjudged item, and once those run out, the first skipped one.
     *
     * A focus id that matches nothing falls *through* rather than resolving to null. A stale id
     * can outlive its item — the file was deleted in another app, or the month was rescanned —
     * and returning null there would show the "month complete" panel over a month with items
     * still in it.
     */
    val current: MediaItem? =
        focusedId?.let { id -> items.firstOrNull { it.id == id } }
            ?: pending.firstOrNull()
            ?: skipped.firstOrNull()

    /** The group [current] stands for, or null when it is judged by itself. */
    val group: ShotGroup? = current?.let(::openGroup)

    /** What is on top of the deck: the best of the group, or the item itself. */
    val card: MediaItem? = group?.best ?: current

    /**
     * What is left to decide in the group of [item]. One photo alone is not a group any more, and one
     * that was put off by itself is not judged along with the others.
     */
    private fun openGroup(item: MediaItem): ShotGroup? {
        val whole = groupById[item.id] ?: return null
        val own = decisions[item.id]
        if (own == Decision.KEEP || own == Decision.DELETE) return null
        val open = whole.photos.filter { decisions[it.id] == own }
        return when {
            open.size < 2 -> null
            open.size == whole.photos.size -> whole
            else -> ShotGroup(open, "Best of what is left")
        }?.takeIf { it.bin.isNotEmpty() }
    }

    val totalCount: Int get() = items.size
    val remaining: Int get() = pending.size + skipped.size
    val progress: Float get() = if (items.isEmpty()) 0f else decidedCount.toFloat() / items.size
    val isFinished: Boolean get() = phase == SweepPhase.DONE

    /** Position of [current] in the full month, for the "47 / 184" counter. A group counts from its first photo. */
    val currentPosition: Int
        get() = current?.let { (group?.photos ?: listOf(it)).minOf(items::indexOf) + 1 } ?: items.size

    /**
     * The cards stacked behind the current one. Excludes anything already judged so the deck
     * never previews a card the user will not actually be shown next.
     */
    fun upcoming(limit: Int): List<MediaItem> {
        val queue = when (phase) {
            SweepPhase.MAIN -> pending
            SweepPhase.SKIPS -> skipped
            SweepPhase.DONE -> return emptyList()
        }
        return queue.asSequence()
            .filter { it != current && group?.photos?.contains(it) != true }
            .map { openGroup(it)?.best ?: it }
            .distinct()
            .take(limit)
            .toList()
    }

    /**
     * Already-judged items for the filmstrip's left side, most recent first, each paired with
     * the badge it should carry.
     */
    fun history(limit: Int): List<Pair<MediaItem, Decision>> =
        items.asReversed()
            .mapNotNull { item -> decisions[item.id]?.let { item to it } }
            .take(limit)

    fun decisionFor(id: Long): Decision? = decisions[id]

    fun editFor(id: Long): EditKind? = edits[id]

    companion object {
        val Empty = SweepState(emptyList(), emptyMap())

        /**
         * Review order within a month: chronological, oldest first.
         *
         * The month grid lists newest-month-first because that is how you choose what to work
         * on. *Within* a month the opposite is right — going forward through time reads like the
         * month actually happened, and consecutive near-duplicates (burst shots, repeated
         * attempts at the same photo) end up adjacent, which is exactly when it is easiest to
         * tell which one to keep.
         *
         * Ties break on id so the order is total: without that, items sharing a timestamp could
         * swap places between sessions and the filmstrip would appear to reshuffle itself.
         */
        fun reviewOrder(items: List<MediaItem>, nowMs: Long): List<MediaItem> =
            items.sortedWith(
                compareBy(
                    { MonthBucketing.effectiveTimestampMs(it.dateTakenMs, it.dateModifiedSec, nowMs) ?: Long.MAX_VALUE },
                    { it.id },
                )
            )
    }
}
