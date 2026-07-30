package com.raef.picsift.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * The decision ledger. This table *is* the resume feature: close the app mid-month and your
 * position is reconstructed from here, not from anything held in memory.
 *
 * Keyed on MediaStore `_ID` rather than file path, because a path changes the moment the user
 * moves a file in another app, which would orphan the decision. `sizeBytes` is denormalised
 * onto the row deliberately: it lets the summary screen total up reclaimable space without a
 * second MediaStore query, and a file's size cannot change without it becoming a different file.
 */
@Entity(
    tableName = "decisions",
    indices = [Index("yearMonth")],
)
data class DecisionEntity(
    @PrimaryKey val mediaId: Long,
    /** "2026-07", or "undated". Stored as text so it can be grouped in SQL. */
    val yearMonth: String,
    /** KEEP | DELETE | SKIP. Stored as text rather than an ordinal: an enum's ordinal
     *  silently changes meaning if someone reorders the enum, and this data is durable. */
    val decision: String,
    val sizeBytes: Long,
    val decidedAtMs: Long,
    /** True once the item has actually been handed to the system trash. */
    val committed: Boolean,
)

/** Per-month tallies, computed in SQL so the app never loads 14,000 rows to count them. */
data class MonthProgressRow(
    val yearMonth: String,
    val decided: Int,
    val skipped: Int,
    val pendingDelete: Int,
    val pendingDeleteBytes: Long,
)

@Dao
interface DecisionDao {

    @Upsert
    suspend fun upsert(decision: DecisionEntity)

    @Query("DELETE FROM decisions WHERE mediaId = :mediaId")
    suspend fun delete(mediaId: Long)

    @Query("SELECT * FROM decisions WHERE yearMonth = :yearMonth")
    fun forMonthFlow(yearMonth: String): Flow<List<DecisionEntity>>

    /**
     * The decision to reverse when the user hits undo.
     *
     * The tie-break on mediaId is not decoration: swiping quickly produces several decisions
     * inside the same millisecond, and ordering by timestamp alone would make "the last one"
     * ambiguous — so undo would sometimes reverse a different card than the one just swiped.
     */
    @Query(
        """
        SELECT * FROM decisions
        WHERE yearMonth = :yearMonth AND committed = 0
        ORDER BY decidedAtMs DESC, mediaId DESC
        LIMIT 1
        """
    )
    suspend fun mostRecentUncommitted(yearMonth: String): DecisionEntity?

    /**
     * A SKIP deliberately does not count toward `decided`. Skipping defers a judgement rather
     * than making one, so a month full of skips is not a finished month -- reporting it as
     * complete would be the single most misleading thing the progress bar could do.
     *
     * IFNULL guards every aggregate: SUM over zero matching rows yields NULL, which Room
     * cannot map onto a non-null Int.
     */
    @Query(
        """
        SELECT
            yearMonth AS yearMonth,
            IFNULL(SUM(CASE WHEN decision != 'SKIP' THEN 1 ELSE 0 END), 0) AS decided,
            IFNULL(SUM(CASE WHEN decision  = 'SKIP' THEN 1 ELSE 0 END), 0) AS skipped,
            IFNULL(SUM(CASE WHEN decision  = 'DELETE' AND committed = 0 THEN 1 ELSE 0 END), 0) AS pendingDelete,
            IFNULL(SUM(CASE WHEN decision  = 'DELETE' AND committed = 0 THEN sizeBytes ELSE 0 END), 0) AS pendingDeleteBytes
        FROM decisions
        GROUP BY yearMonth
        """
    )
    fun progressByMonth(): Flow<List<MonthProgressRow>>

    @Query(
        """
        SELECT * FROM decisions
        WHERE yearMonth = :yearMonth AND decision = 'DELETE' AND committed = 0
        """
    )
    fun pendingDeletionsFlow(yearMonth: String): Flow<List<DecisionEntity>>

    /**
     * Marks items as handed to the system trash.
     *
     * Only the ids the system actually trashed are passed in. The user can deselect individual
     * items inside the OS confirmation dialog, so the set we asked about and the set that was
     * removed are not necessarily the same, and assuming otherwise would leave the ledger
     * claiming files were deleted while they sit in the gallery.
     */
    @Query("UPDATE decisions SET committed = 1 WHERE mediaId IN (:mediaIds)")
    suspend fun markCommitted(mediaIds: List<Long>)
}

@Database(
    entities = [DecisionEntity::class],
    version = 1,
    // Schema export stays off until the first real migration exists. Turning it on now would
    // only add build configuration and an untracked JSON file, with nothing to compare against.
    exportSchema = false,
)
abstract class PicSiftDatabase : RoomDatabase() {
    abstract fun decisionDao(): DecisionDao

    companion object {
        const val NAME = "picsift.db"
        const val UNDATED = "undated"
    }
}
