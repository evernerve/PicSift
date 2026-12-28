package com.evernerve.picsift.domain

import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.MediaItem

/** A group in the overview of similar shots, with what has been decided on it so far. */
data class GroupChoice(val group: ShotGroup, val decisions: Map<Long, Decision>) {
    private val open: Boolean = group.photos.any { decisions[it.id] == null || decisions[it.id] == Decision.SKIP }
    val done: Boolean get() = !open
    val toDelete: List<MediaItem> = group.photos.filter { decisions[it.id] == Decision.DELETE }
    val kept: Int = group.photos.count { decisions[it.id] == Decision.KEEP }
}

object SimilarGroups {

    /**
     * The groups to show, given the ones on screen until now and the ones [found] just now.
     *
     * A group stays in its place once it is decided, so it can be taken back from there. It goes
     * when its photos have left the phone. New groups go to the end.
     */
    fun refresh(shown: List<ShotGroup>, found: List<ShotGroup>, present: Set<Long>): List<ShotGroup> {
        val staying = shown.mapNotNull { group ->
            val left = group.photos.filter { it.id in present }
            when {
                left.size == group.photos.size -> group
                left.size < 2 -> null
                else -> group.copy(photos = left)
            }
        }
        val known = staying.flatMapTo(HashSet()) { group -> group.photos.map { it.id } }
        return staying + found.filter { group -> group.photos.none { it.id in known } }
    }
}
