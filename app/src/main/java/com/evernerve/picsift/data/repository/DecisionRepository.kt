package com.evernerve.picsift.data.repository

import com.evernerve.picsift.data.db.DecisionDao
import com.evernerve.picsift.data.db.DecisionEntity
import com.evernerve.picsift.data.db.PicSiftDatabase
import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.EditKind
import com.evernerve.picsift.domain.model.MediaItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.YearMonth

class DecisionRepository(private val dao: DecisionDao) {

    /** Every decision, grouped by the same month key the grid uses. */
    fun decisionsByMonth(): Flow<Map<String, Map<Long, Decision>>> =
        dao.allFlow().map { rows ->
            rows.groupBy { it.yearMonth }.mapValues { (_, month) -> month.toDecisionMap() }
        }

    /** Live decisions for one month, so the sweep screen re-derives itself as they change. */
    fun decisionsFlow(month: YearMonth?): Flow<Map<Long, Decision>> =
        dao.forMonthFlow(monthKey(month)).map { rows -> rows.toDecisionMap() }

    /** Which items carry an edit, and what kind. Unknown tags are dropped rather than guessed at. */
    fun editsFlow(month: YearMonth?): Flow<Map<Long, EditKind>> =
        dao.forMonthFlow(monthKey(month)).map { rows ->
            rows.mapNotNull { row ->
                val kind = EditKind.entries.firstOrNull { it.name == row.editTag }
                if (kind == null) null else row.mediaId to kind
            }.toMap()
        }

    /**
     * Reverses the most recent uncommitted decision in this month, and whatever was decided by the
     * same swipe.
     *
     * @param among limits it to these items, for a session that shows only part of the month: a
     *   choice made elsewhere must not be undone from there without being seen.
     * @return the media ids that were reverted, none if there was nothing to undo.
     */
    suspend fun undoLast(month: YearMonth?, among: List<Long>? = null): List<Long> {
        val last = when (among) {
            null -> dao.mostRecentUncommitted(monthKey(month))
            // Chunked below SQLite's bound-variable limit.
            else -> among.chunked(500)
                .mapNotNull { dao.mostRecentUncommittedOf(it) }
                .maxWithOrNull(compareBy({ it.decidedAtMs }, { it.mediaId }))
        } ?: return emptyList()
        val together = listOf(last.mediaId) + (dao.uncommittedAt(last.decidedAtMs) - last.mediaId)
        together.forEach { dao.delete(it) }
        return together
    }

    /** Records one swipe on a group of similar photos: some stay, the rest goes. */
    suspend fun recordTogether(decided: List<Triple<MediaItem, YearMonth?, Decision>>) {
        val now = System.currentTimeMillis()
        dao.upsertAll(decided.map { (item, month, decision) -> entity(item, month, decision, null, now) })
    }

    /** The latest decisions first, trashed photos included. */
    suspend fun latest(limit: Int): List<Pair<Long, Decision>> =
        dao.latest(limit).mapNotNull { row ->
            Decision.entries.firstOrNull { it.name == row.decision }?.let { row.mediaId to it }
        }

    /**
     * Records a decision straight from ids, for callers that no longer hold the [MediaItem].
     *
     * The trim export worker needs this: it runs long after the sweep screen that started it may
     * have been destroyed, and re-scanning MediaStore purely to rebuild one object it already has
     * the id and size of would be wasteful.
     */
    suspend fun recordRaw(
        mediaId: Long,
        yearMonthKey: String,
        decision: Decision,
        sizeBytes: Long,
        edit: EditKind? = null,
    ) {
        dao.upsert(
            DecisionEntity(
                mediaId = mediaId,
                yearMonth = yearMonthKey,
                decision = decision.name,
                sizeBytes = sizeBytes,
                decidedAtMs = System.currentTimeMillis(),
                committed = false,
                editTag = edit?.name,
            )
        )
    }

    suspend fun record(
        item: MediaItem,
        month: YearMonth?,
        decision: Decision,
        edit: EditKind? = null,
    ) = dao.upsert(entity(item, month, decision, edit, System.currentTimeMillis()))

    private fun entity(item: MediaItem, month: YearMonth?, decision: Decision, edit: EditKind?, atMs: Long) =
        DecisionEntity(
            mediaId = item.id,
            yearMonth = monthKey(month),
            decision = decision.name,
            sizeBytes = item.sizeBytes,
            decidedAtMs = atMs,
            committed = false,
            editTag = edit?.name,
        )

    /** Takes back the decision on one item. */
    suspend fun forget(mediaId: Long) = dao.delete(mediaId)

    /** Forgets every decision in this month, returning it to untouched. */
    suspend fun resetMonth(month: YearMonth?) = dao.clearMonth(monthKey(month))

    /** Ids awaiting deletion in this month, live. */
    fun pendingDeletionIds(month: YearMonth?): Flow<Set<Long>> =
        dao.pendingDeletionsFlow(monthKey(month)).map { rows -> rows.map { it.mediaId }.toSet() }

    /** Flips a pending deletion back to a keep -- the "rescue" action on the summary screen. */
    suspend fun rescue(item: MediaItem, month: YearMonth?) =
        record(item, month, Decision.KEEP)

    suspend fun markCommitted(mediaIds: Collection<Long>) {
        if (mediaIds.isEmpty()) return
        // Chunked below SQLite's bound-variable limit; a month can hold more pending deletions
        // than a single IN clause will accept.
        mediaIds.chunked(500).forEach { dao.markCommitted(it) }
    }

    /**
     * An unrecognised decision string degrades to SKIP rather than throwing. The column is
     * durable data written by an older build; a value we cannot parse should push the item back
     * into the queue to be judged again, never crash the screen or silently vanish.
     */
    private fun List<DecisionEntity>.toDecisionMap(): Map<Long, Decision> =
        associate { entity ->
            entity.mediaId to (Decision.entries.firstOrNull { it.name == entity.decision }
                ?: Decision.SKIP)
        }

    companion object {
        /** The single place a month becomes a database key. Undated items need a stable key
         *  too, or they would all collapse into a NULL group that SQL cannot GROUP BY usefully. */
        fun monthKey(month: YearMonth?): String = month?.toString() ?: PicSiftDatabase.UNDATED
    }
}
