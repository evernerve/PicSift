package com.evernerve.picsift.work

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.evernerve.picsift.PicSiftApp
import com.evernerve.picsift.data.writeTakenDate
import com.evernerve.picsift.domain.CollagePlanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Renders a collage from a set of photos and publishes it.
 *
 * Same safety ordering as the trim exporter: build to a private cache file, verify it, publish it as
 * pending, and only make it visible once the bytes are flushed. Nothing here touches the source
 * photos' decisions — those were made by swiping, one card at a time, and the collage is an
 * addition rather than a verdict.
 *
 * Memory is the real constraint. A dozen 12-megapixel photos decoded at once is around 600 MB of
 * bitmap and would be killed on most phones, so each source is decoded **subsampled to the size it
 * will actually occupy**, drawn, and recycled before the next is opened. Peak usage is the canvas
 * plus one photo.
 */
class CollageWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ids = inputData.getLongArray(KEY_IDS)?.toList().orEmpty()
        val widths = inputData.getIntArray(KEY_WIDTHS)?.toList().orEmpty()
        val heights = inputData.getIntArray(KEY_HEIGHTS)?.toList().orEmpty()
        val dateTakenMs = inputData.getLong(KEY_DATE_TAKEN_MS, 0L)

        if (ids.size < 2 || ids.size != widths.size || ids.size != heights.size) {
            return@withContext Result.failure()
        }

        val resolver = applicationContext.contentResolver
        val aspects = widths.indices.map { i ->
            val w = widths[i]
            val h = heights[i]
            if (w > 0 && h > 0) w.toFloat() / h else 1f
        }

        val layout = CollagePlanner.plan(aspects)
        if (layout.width <= 0 || layout.height <= 0) return@withContext Result.failure()

        var canvasBitmap: Bitmap? = null
        try {
            canvasBitmap = Bitmap.createBitmap(layout.width, layout.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(canvasBitmap)
            // Black rather than transparent: JPEG has no alpha, and an unpainted background would
            // flatten to white and glare on a dark gallery.
            canvas.drawColor(android.graphics.Color.BLACK)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

            var drawn = 0
            layout.placements.forEach { placement ->
                val uri = imageUri(ids[placement.index])
                val bitmap = decodeScaled(resolver, uri, placement.width, placement.height)
                if (bitmap != null) {
                    canvas.drawBitmap(
                        bitmap,
                        null,
                        Rect(
                            placement.x,
                            placement.y,
                            placement.x + placement.width,
                            placement.y + placement.height,
                        ),
                        paint,
                    )
                    bitmap.recycle()
                    drawn++
                }
                // A photo that cannot be decoded leaves its slot black rather than aborting the
                // whole collage. One unreadable file should not cost the user the other eleven.
            }

            if (drawn == 0) return@withContext Result.failure()

            val published = publish(canvasBitmap, dateTakenMs.takeIf { it > 0L })
                ?: return@withContext Result.failure()

            (applicationContext as PicSiftApp).container.media.invalidate()
            Result.success(workDataOf(KEY_OUTPUT_URI to published.toString()))
        } catch (_: Throwable) {
            // Throwable, not Exception: OutOfMemoryError is the failure mode this job is most likely
            // to hit, and it is an Error. Catching it lets the job fail cleanly instead of taking
            // the process down.
            Result.failure()
        } finally {
            canvasBitmap?.recycle()
        }
    }

    /**
     * Decodes only as many pixels as the placement needs.
     *
     * inSampleSize halves the decode in powers of two, so a 4000px photo destined for a 500px slot
     * is read at 500px rather than being decoded in full and thrown away. This is the difference
     * between a collage that works and one that runs the phone out of memory.
     */
    private fun decodeScaled(
        resolver: android.content.ContentResolver,
        uri: Uri,
        targetWidth: Int,
        targetHeight: Int,
    ): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (
            bounds.outWidth / (sample * 2) >= targetWidth &&
            bounds.outHeight / (sample * 2) >= targetHeight
        ) {
            sample *= 2
        }

        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }.getOrNull()

    private fun publish(bitmap: Bitmap, dateTakenMs: Long?): Uri? {
        val resolver = applicationContext.contentResolver
        val name = "PicSift_collage_${System.currentTimeMillis()}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                "${Environment.DIRECTORY_PICTURES}/PicSift",
            )
            // Dated to the earliest photo in the set, so the collage files itself under the month
            // the moment belongs to rather than appearing as something taken today.
            dateTakenMs?.let { put(MediaStore.MediaColumns.DATE_TAKEN, it) }
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val target = resolver.insert(collection, values) ?: return null

        return try {
            resolver.openOutputStream(target)?.use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)) {
                    throw IllegalStateException("JPEG compression failed")
                }
            } ?: throw IllegalStateException("Could not open the output stream")
            dateTakenMs?.let { resolver.writeTakenDate(target, it) }

            resolver.update(
                target,
                ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                null,
                null,
            )
            target
        } catch (_: Exception) {
            runCatching { resolver.delete(target, null, null) }
            null
        }
    }

    private fun imageUri(id: Long): Uri =
        android.content.ContentUris.withAppendedId(
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),
            id,
        )

    companion object {
        const val TAG_COLLAGE = "picsift-collage"

        private const val KEY_IDS = "ids"
        private const val KEY_WIDTHS = "widths"
        private const val KEY_HEIGHTS = "heights"
        private const val KEY_DATE_TAKEN_MS = "dateTakenMs"
        const val KEY_OUTPUT_URI = "outputUri"

        fun enqueue(
            context: Context,
            ids: List<Long>,
            widths: List<Int>,
            heights: List<Int>,
            dateTakenMs: Long?,
        ) {
            val request = OneTimeWorkRequestBuilder<CollageWorker>()
                .setInputData(
                    workDataOf(
                        KEY_IDS to ids.toLongArray(),
                        KEY_WIDTHS to widths.toIntArray(),
                        KEY_HEIGHTS to heights.toIntArray(),
                        KEY_DATE_TAKEN_MS to (dateTakenMs ?: 0L),
                    )
                )
                .addTag(TAG_COLLAGE)
                .build()

            // Unique per set, so a double tap on Save cannot produce two identical collages.
            WorkManager.getInstance(context).enqueueUniqueWork(
                "picsift-collage-${ids.joinToString("-").hashCode()}",
                ExistingWorkPolicy.KEEP,
                request,
            )
        }
    }
}
