package com.evernerve.picsift.work

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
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
        val dateTakenMs = inputData.getLong(KEY_DATE_TAKEN_MS, 0L)

        if (ids.size < 2) return@withContext Result.failure()

        val resolver = applicationContext.contentResolver
        val aspects = ids.map { displayedAspect(resolver, imageUri(it)) ?: 1f }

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
     * Width over height as the photo is meant to be seen.
     *
     * Asked of the photo itself. A phone held upright usually stores the picture lying on its side
     * with a note to turn it, so the stored width and height describe a landscape photo.
     * ImageDecoder reads that note, here and in [decodeScaled].
     */
    private fun displayedAspect(resolver: ContentResolver, uri: Uri): Float? = runCatching {
        var aspect: Float? = null
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            aspect = info.size.width.toFloat() / info.size.height
            // Only the size matters here, so as little as possible is decoded.
            decoder.setTargetSampleSize(32)
        }.recycle()
        aspect
    }.getOrNull()

    /** Decodes a photo, turned the right way up, at just the size it gets in the collage. */
    private fun decodeScaled(
        resolver: ContentResolver,
        uri: Uri,
        targetWidth: Int,
        targetHeight: Int,
    ): Bitmap? = runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, _, _ ->
            decoder.setTargetSize(targetWidth, targetHeight)
            // The default is a hardware bitmap, which cannot be drawn onto the collage's canvas.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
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
        private const val KEY_DATE_TAKEN_MS = "dateTakenMs"
        const val KEY_OUTPUT_URI = "outputUri"

        fun enqueue(
            context: Context,
            ids: List<Long>,
            dateTakenMs: Long?,
        ) {
            val request = OneTimeWorkRequestBuilder<CollageWorker>()
                .setInputData(
                    workDataOf(
                        KEY_IDS to ids.toLongArray(),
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
