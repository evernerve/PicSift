package com.raef.picsift.data.repository

import com.raef.picsift.data.db.DecisionDao
import com.raef.picsift.data.db.DecisionEntity
import com.raef.picsift.data.db.PicSiftDatabase
import com.raef.picsift.domain.model.Decision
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

    suspend fun record(item: MediaItem, month: YearMonth?, decision: Decision) {
        dao.upsert(
            DecisionEntity(
                mediaId = item.id,
                yearMonth = monthKey(month),
                decision = decision.name,
                sizeBytes = item.sizeBytes,
                decidedAtMs = System.currentTimeMillis(),
                committed = false,
            )
        )
    }

    /** Removes a decision outright, which is what "undo" means -- the item becomes unseen again. */
    suspend fun clear(mediaId: Long) = dao.delete(mediaId)

    suspend fun decisionsFor(month: YearMonth?): Map<Long, Decision> =
        dao.forMonth(monthKey(month)).associate { entity ->
            entity.mediaId to runCatching { Decision.valueOf(entity.decision) }
                .getOrDefault(Decision.SKIP)
        }

    companion object {
        /** The single place a month becomes a database key. Undated items need a stable key
         *  too, or they would all collapse into a NULL group that SQL cannot GROUP BY usefully. */
        fun monthKey(month: YearMonth?): String = month?.toString() ?: PicSiftDatabase.UNDATED
    }
}
