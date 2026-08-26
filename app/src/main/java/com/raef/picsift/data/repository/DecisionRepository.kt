package com.raef.picsift.data.repository

import com.raef.picsift.data.db.DecisionDao
import com.raef.picsift.data.db.DecisionEntity
import com.raef.picsift.data.db.PicSiftDatabase
import com.raef.picsift.domain.model.Decision
import com.raef.picsift.domain.model.EditKind
import com.raef.picsift.domain.model.MediaItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.YearMonth

/** Per-month progress, as the month grid needs it. */
data class MonthProgress(
    val decided: Int = 0,
    val skipped: Int = 0,
    val pendingDelete: Int = 0,
    val pendingDeleteBytes: Long = 0L,
)

class DecisionRepository(private val dao: DecisionDao) {

    /** Keyed by the same month key the grid uses, so lookups need no conversion at the call site. */
    fun progress(): Flow<Map<String, MonthProgress>> =
        dao.progressByMonth().map { rows ->
            rows.associate { row ->
                row.yearMonth to MonthProgress(
                    decided = row.decided,
                    skipped = row.skipped,
                    pendingDelete = row.pendingDelete,
                    pendingDeleteBytes = row.pendingDeleteBytes,
                )
            }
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
     * Reverses the most recent uncommitted decision in this month.
     *
     * @return the media id that was reverted, or null if there was nothing to undo.
     */
    suspend fun undoLast(month: YearMonth?): Long? {
        val last = dao.mostRecentUncommitted(monthKey(month)) ?: return null
        dao.delete(last.mediaId)
        return last.mediaId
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
    ) {
        dao.upsert(
            DecisionEntity(
                mediaId = item.id,
                yearMonth = monthKey(month),
                decision = decision.name,
                sizeBytes = item.sizeBytes,
                decidedAtMs = System.currentTimeMillis(),
                committed = false,
                editTag = edit?.name,
            )
        )
    }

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
