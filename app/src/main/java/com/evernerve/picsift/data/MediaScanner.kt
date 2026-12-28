package com.evernerve.picsift.data

import android.content.ContentResolver
import android.content.ContentUris
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.domain.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads photos and videos out of MediaStore in a single pass.
 *
 * Both media types come from one query against the Files collection rather than two queries
 * against Images and Video. One cursor means one sort order and no merge step, which matters
 * on a large gallery.
 *
 * The projection is deliberately narrow -- id, type, size, dates, duration, name. This is the
 * lightweight pass that builds the month grid, so it must stay cheap even at 50,000 items;
 * per-month detail queries come later.
 */
class MediaScanner(private val resolver: ContentResolver) {

    /** Everything in the gallery, or with [trashed] everything in Android's trash, whoever put it there. */
    suspend fun scanAll(trashed: Boolean = false): List<MediaItem> = withContext(Dispatchers.IO) {
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)

        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.DURATION,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT,
            MediaStore.MediaColumns.ORIENTATION,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.IS_FAVORITE,
            MediaStore.MediaColumns.VOLUME_NAME,
            MediaStore.MediaColumns.DATE_EXPIRES,
        )

        val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (?, ?)"
        val selectionArgs = arrayOf(
            MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
        )

        val out = ArrayList<MediaItem>(1024)

        resolver.query(
            collection,
            projection,
            Bundle().apply {
                putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
                putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, selectionArgs)
                putString(
                    ContentResolver.QUERY_ARG_SQL_SORT_ORDER,
                    // What went last expires last.
                    "${if (trashed) MediaStore.MediaColumns.DATE_EXPIRES else MediaStore.MediaColumns.DATE_MODIFIED} DESC",
                )
                putInt(
                    MediaStore.QUERY_ARG_MATCH_TRASHED,
                    if (trashed) MediaStore.MATCH_ONLY else MediaStore.MATCH_EXCLUDE,
                )
            },
            null,
        )?.use { cursor ->
            // Only _ID and MEDIA_TYPE are non-negotiable. Every other column is looked up
            // leniently: OEM MediaStore implementations vary, and a provider that omits
            // DATE_TAKEN on the Files collection should degrade to "undated" rather than
            // crash the only screen in the app.
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
            val typeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
            val sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
            val takenCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_TAKEN)
            val modifiedCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
            val durationCol = cursor.getColumnIndex(MediaStore.MediaColumns.DURATION)
            val nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
            val widthCol = cursor.getColumnIndex(MediaStore.MediaColumns.WIDTH)
            val heightCol = cursor.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
            val orientationCol = cursor.getColumnIndex(MediaStore.MediaColumns.ORIENTATION)

            val folderCol = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
            val favoriteCol = cursor.getColumnIndex(MediaStore.MediaColumns.IS_FAVORITE)

            val volumeCol = cursor.getColumnIndex(MediaStore.MediaColumns.VOLUME_NAME)
            val expiresCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_EXPIRES)

            while (cursor.moveToNext()) {
                val mediaType = when (cursor.getInt(typeCol)) {
                    MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO -> MediaType.VIDEO
                    else -> MediaType.IMAGE
                }
                out += MediaItem(
                    id = cursor.getLong(idCol),
                    type = mediaType,
                    sizeBytes = cursor.longOrNull(sizeCol) ?: 0L,
                    // Nulls here are normal, not exceptional -- screenshots and downloads
                    // routinely have no DATE_TAKEN at all.
                    dateTakenMs = cursor.longOrNull(takenCol),
                    dateModifiedSec = cursor.longOrNull(modifiedCol),
                    durationMs = cursor.longOrNull(durationCol),
                    displayName = cursor.stringOrNull(nameCol) ?: "",
                    width = cursor.longOrNull(widthCol)?.toInt() ?: 0,
                    height = cursor.longOrNull(heightCol)?.toInt() ?: 0,
                    orientationDegrees = cursor.longOrNull(orientationCol)?.toInt() ?: 0,
                    folder = cursor.stringOrNull(folderCol) ?: "",
                    isFavorite = cursor.longOrNull(favoriteCol) == 1L,
                    volume = cursor.stringOrNull(volumeCol) ?: MediaStore.VOLUME_EXTERNAL,
                    expiresSec = cursor.longOrNull(expiresCol),
                )
            }
        }

        out
    }

    /** -1 (column absent) and SQL NULL collapse to the same thing: we don't know. */
    private fun Cursor.longOrNull(col: Int): Long? =
        if (col < 0 || isNull(col)) null else getLong(col)

    private fun Cursor.stringOrNull(col: Int): String? =
        if (col < 0 || isNull(col)) null else getString(col)

    companion object {
        /**
         * Rebuilds a content Uri from an id. Kept here so the domain layer never holds one.
         *
         * It names the volume because "external" is not enough to move something to the trash: Android
         * takes it for the phone's own storage, and then refuses to carry a file over from an SD card.
         */
        fun uriFor(item: MediaItem): Uri {
            val base = when (item.type) {
                MediaType.IMAGE -> MediaStore.Images.Media.getContentUri(item.volume)
                MediaType.VIDEO -> MediaStore.Video.Media.getContentUri(item.volume)
            }
            return ContentUris.withAppendedId(base, item.id)
        }
    }
}
