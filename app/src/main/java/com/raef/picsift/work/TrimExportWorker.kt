package com.raef.picsift.work

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.raef.picsift.PicSiftApp
import com.raef.picsift.domain.model.Decision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

/**
 * Trims a video in the background and publishes the result.
 *
 * The ordering here is the whole safety argument, and it is deliberate:
 *
 *  1. Export to a **private cache file**. Nothing in the gallery until it has worked.
 *  2. Verify the export produced a non-empty file.
 *  3. Copy into MediaStore as `IS_PENDING`, flip to visible only after the bytes are flushed.
 *  4. **Only then** record DELETE against the original.
 *
 * Any failure at any step leaves the original untouched and nothing half-written in the gallery. The
 * alternative — marking the original for deletion when the job is enqueued — would mean a crash, a
 * full disk or an unsupported codec could lose footage the user still has every reason to expect.
 */
class TrimExportWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val sourceUri = inputData.getString(KEY_SOURCE_URI)?.toUri() ?: return Result.failure()
        val sourceId = inputData.getLong(KEY_SOURCE_ID, -1L)
        val startMs = inputData.getLong(KEY_START_MS, -1L)
        val endMs = inputData.getLong(KEY_END_MS, -1L)
        val displayName = inputData.getString(KEY_DISPLAY_NAME) ?: "trimmed.mp4"
        val monthKey = inputData.getString(KEY_MONTH_KEY)
        val dateTakenMs = inputData.getLong(KEY_DATE_TAKEN_MS, 0L)
        val replaceOriginal = inputData.getBoolean(KEY_REPLACE_ORIGINAL, true)
        val sizeBytes = inputData.getLong(KEY_SIZE_BYTES, 0L)

        if (sourceId <= 0L || startMs < 0L || endMs <= startMs) return Result.failure()

        val app = applicationContext as PicSiftApp
        val outputName = trimmedName(displayName)
        val scratch = File(applicationContext.cacheDir, "trim_${sourceId}_${System.currentTimeMillis()}.mp4")

        try {
            export(sourceUri, startMs, endMs, scratch)

            if (!scratch.exists() || scratch.length() <= 0L) return Result.failure()

            val published = publish(
                scratch = scratch,
                outputName = outputName,
                dateTakenMs = dateTakenMs.takeIf { it > 0L },
            ) ?: return Result.failure()

            if (replaceOriginal && monthKey != null) {
                // The export exists and is visible; only now is it safe to condemn the original. It
                // still is not deleted -- it joins the month's review pile, pre-ticked, so the user
                // sees the trimmed result before anything irreversible happens.
                app.container.decisions.recordRaw(
                    mediaId = sourceId,
                    yearMonthKey = monthKey,
                    decision = Decision.DELETE,
                    sizeBytes = sizeBytes,
                )
            }

            app.container.media.invalidate()

            return Result.success(
                workDataOf(KEY_OUTPUT_URI to published.toString(), KEY_SOURCE_ID to sourceId)
            )
        } catch (_: Exception) {
            return Result.failure()
        } finally {
            runCatching { if (scratch.exists()) scratch.delete() }
        }
    }

    /**
     * Runs Transformer and suspends until it finishes.
     *
     * Transformer must be built and started on a thread with a Looper, hence the hop to the main
     * dispatcher; the actual encoding happens on its own internal threads regardless.
     */
    @androidx.annotation.OptIn(markerClass = [UnstableApi::class])
    private suspend fun export(source: Uri, startMs: Long, endMs: Long, target: File) {
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine<Unit> { continuation ->
                val clipped = ExoMediaItem.Builder()
                    .setUri(source)
                    .setClippingConfiguration(
                        ExoMediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(startMs)
                            .setEndPositionMs(endMs)
                            .build()
                    )
                    .build()

                val transformer = Transformer.Builder(applicationContext)
                    // Writes an MP4 edit list instead of re-encoding when the edit is trim-only and
                    // the codecs allow it. That is the difference between a near-instant, lossless
                    // trim and a full transcode of a 4K clip.
                    .experimentalSetMp4EditListTrimEnabled(true)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, result: ExportResult) {
                            if (continuation.isActive) continuation.resume(Unit)
                        }

                        override fun onError(
                            composition: Composition,
                            result: ExportResult,
                            exception: ExportException,
                        ) {
                            if (continuation.isActive) {
                                continuation.cancel(exception)
                            }
                        }
                    })
                    .build()

                continuation.invokeOnCancellation { runCatching { transformer.cancel() } }

                transformer.start(
                    EditedMediaItem.Builder(clipped).build(),
                    target.absolutePath,
                )
            }
        }
    }

    /** Copies the finished file into the gallery, visible only once fully written. */
    private suspend fun publish(scratch: File, outputName: String, dateTakenMs: Long?): Uri? =
        withContext(Dispatchers.IO) {
            val resolver = applicationContext.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, outputName)
                put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    "${Environment.DIRECTORY_MOVIES}/PicSift",
                )
                // The trimmed clip belongs to the moment it was filmed, not to today -- otherwise it
                // would land in the current month and the user would sweep it again immediately.
                dateTakenMs?.let { put(MediaStore.MediaColumns.DATE_TAKEN, it) }
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }

            val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val target = resolver.insert(collection, values) ?: return@withContext null

            try {
                resolver.openOutputStream(target)?.use { out ->
                    scratch.inputStream().use { input -> input.copyTo(out) }
                } ?: throw IllegalStateException("Could not open the output stream")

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

    private fun trimmedName(source: String): String {
        val base = source.substringBeforeLast('.', source)
        return "${base}_trimmed_${System.currentTimeMillis()}.mp4"
    }

    private fun String.toUri(): Uri? = runCatching { Uri.parse(this) }.getOrNull()

    companion object {
        const val TAG_TRIM = "picsift-trim"

        private const val KEY_SOURCE_URI = "sourceUri"
        private const val KEY_SOURCE_ID = "sourceId"
        private const val KEY_START_MS = "startMs"
        private const val KEY_END_MS = "endMs"
        private const val KEY_DISPLAY_NAME = "displayName"
        private const val KEY_MONTH_KEY = "monthKey"
        private const val KEY_DATE_TAKEN_MS = "dateTakenMs"
        private const val KEY_REPLACE_ORIGINAL = "replaceOriginal"
        private const val KEY_SIZE_BYTES = "sizeBytes"
        const val KEY_OUTPUT_URI = "outputUri"

        fun enqueue(
            context: Context,
            sourceUri: Uri,
            sourceId: Long,
            startMs: Long,
            endMs: Long,
            displayName: String,
            monthKey: String,
            dateTakenMs: Long?,
            sizeBytes: Long,
            replaceOriginal: Boolean,
        ) {
            val data: Data = workDataOf(
                KEY_SOURCE_URI to sourceUri.toString(),
                KEY_SOURCE_ID to sourceId,
                KEY_START_MS to startMs,
                KEY_END_MS to endMs,
                KEY_DISPLAY_NAME to displayName,
                KEY_MONTH_KEY to monthKey,
                KEY_DATE_TAKEN_MS to (dateTakenMs ?: 0L),
                KEY_SIZE_BYTES to sizeBytes,
                KEY_REPLACE_ORIGINAL to replaceOriginal,
            )

            val request = OneTimeWorkRequestBuilder<TrimExportWorker>()
                .setInputData(data)
                .addTag(TAG_TRIM)
                .addTag(tagFor(sourceId))
                .build()

            // Unique per source id: a double tap on Confirm must not queue the same export twice and
            // leave two near-identical clips in the gallery.
            WorkManager.getInstance(context).enqueueUniqueWork(
                tagFor(sourceId),
                ExistingWorkPolicy.KEEP,
                request,
            )
        }

        fun tagFor(sourceId: Long) = "picsift-trim-$sourceId"
    }
}
