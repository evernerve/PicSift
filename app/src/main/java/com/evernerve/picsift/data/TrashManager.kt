package com.evernerve.picsift.data

import android.app.PendingIntent
import android.content.ContentResolver
import android.provider.MediaStore
import com.evernerve.picsift.domain.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Hands items to Android's own trash.
 *
 * `createTrashRequest` is used rather than an outright delete, for two reasons. It needs no
 * All-Files-Access permission — the OS shows one confirmation dialog and grants access for exactly
 * that batch — and trashed items sit recoverable in the system bin for 30 days. For an app whose
 * entire job is removing your photos, "recoverable" is not a nicety.
 */
class TrashManager(private val resolver: ContentResolver) {

    /**
     * Items per confirmation dialog.
     *
     * The batch APIs have no documented ceiling, but very large `IN (...)` sets have been known to
     * fail inside the system UI, and a failure here is the worst possible place for one. Chunking
     * costs a second dialog on an unusually large month and removes a whole class of risk.
     */
    private val batchSize = 400

    fun batches(items: List<MediaItem>): List<List<MediaItem>> = items.chunked(batchSize)

    /** The confirmation intent for one batch. The caller launches it and reports the result back. */
    fun trashRequest(items: List<MediaItem>): PendingIntent =
        MediaStore.createTrashRequest(resolver, items.map { MediaScanner.uriFor(it) }, true)

    /** Everything in Android's trash, the latest first. */
    suspend fun contents(): List<MediaItem> = MediaScanner(resolver).scanAll(trashed = true)

    /** Asks to bring one batch back to where it was. */
    fun restoreRequest(items: List<MediaItem>): PendingIntent =
        MediaStore.createTrashRequest(resolver, items.map { MediaScanner.uriFor(it) }, false)

    /**
     * Which of [ids] the system actually removed.
     *
     * This is not bookkeeping for its own sake. The user can deselect individual items inside the
     * OS dialog, and a cancelled dialog can still have trashed part of the batch. So rather than
     * trusting the result code, we re-query MediaStore: trashed items are excluded from ordinary
     * queries, so anything that no longer comes back was genuinely removed.
     */
    suspend fun confirmTrashed(ids: List<Long>): Set<Long> = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext emptySet()

        val stillPresent = mutableSetOf<Long>()
        // Chunked to stay clear of SQLite's variable limit on the IN clause.
        ids.chunked(500).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            resolver.query(
                MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL),
                arrayOf(MediaStore.Files.FileColumns._ID),
                "${MediaStore.Files.FileColumns._ID} IN ($placeholders)",
                chunk.map { it.toString() }.toTypedArray(),
                null,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                while (cursor.moveToNext()) stillPresent += cursor.getLong(idCol)
            }
        }

        TrashReconciliation.trashed(requested = ids.toSet(), stillPresent = stillPresent)
    }

    /** Where [item] is, such as "DCIM/Camera on the SD card". */
    fun placeOf(item: MediaItem): String {
        val folder = item.folder.trimEnd('/').ifEmpty { "the top folder" }
        val onPhone = item.volume == MediaStore.VOLUME_EXTERNAL || item.volume == MediaStore.VOLUME_EXTERNAL_PRIMARY
        return if (onPhone) folder else "$folder on the SD card"
    }
}

/**
 * The set arithmetic behind reconciliation, kept separate so it is unit-testable without a device.
 * Trivial, but it decides whether the ledger tells the truth about what was deleted.
 */
object TrashReconciliation {
    fun trashed(requested: Set<Long>, stillPresent: Set<Long>): Set<Long> =
        requested - stillPresent
}
