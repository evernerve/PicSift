package com.evernerve.picsift.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.ServiceInfo
import android.media.MediaCodecList
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.Effect
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.evernerve.picsift.PicSiftApp
import com.evernerve.picsift.R
import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.EditKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

/** The videos a smaller copy is being made of, and those where it failed. */
data class ShrinkJobs(val running: Set<Long>, val failed: Set<Long>)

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
        // Defaults to 1.0 so an older queued job from a previous version still exports sanely.
        val speed = inputData.getFloat(KEY_SPEED, 1f).coerceIn(0.25f, 8f)
        // 0 means "leave the resolution alone", which is also what an older job encodes.
        val targetHeight = inputData.getInt(KEY_TARGET_HEIGHT, 0)
        // Only set when the point of the job is a smaller file. 0 leaves the choice to the encoder.
        val bitrate = inputData.getInt(KEY_BITRATE, 0)
        val shortSide = inputData.getInt(KEY_SHORT_SIDE, 0)

        if (sourceId <= 0L || startMs < 0L || endMs <= startMs) return Result.failure()

        val app = applicationContext as PicSiftApp
        val sourceDurationMs = inputData.getLong(KEY_DURATION_MS, 0L)
        val wasTrimmed = sourceDurationMs <= 0L || (endMs - startMs) < sourceDurationMs - 250L
        val outputName = editedName(displayName, speed, wasTrimmed, shrunk = bitrate > 0)
        val scratch = File(applicationContext.cacheDir, "trim_${sourceId}_${System.currentTimeMillis()}.mp4")

        try {
            if (bitrate > 0) stayAwake()
            export(sourceUri, startMs, endMs, speed, targetHeight, bitrate, shortSide, scratch)

            if (!scratch.exists() || scratch.length() <= 0L) return Result.failure()
            if (bitrate > 0 && scratch.length() >= sizeBytes) return Result.failure()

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
                    // Re-stamped on the upgrade so the filmstrip badge survives: this row replaces
                    // the KEEP written when the edit was confirmed, and dropping the tag here would
                    // quietly turn "trimmed, then binned" back into a plain deletion.
                    edit = EditKind.of(trimmed = wasTrimmed, spedUp = speed != 1f),
                )
            }

            if (bitrate > 0 && monthKey != null) {
                // Shrinking a video is deciding to keep it, so the copy does not come up again.
                app.container.decisions.recordRaw(
                    mediaId = ContentUris.parseId(published),
                    yearMonthKey = monthKey,
                    decision = Decision.KEEP,
                    sizeBytes = scratch.length(),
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
     * Makes this a foreground job, with a notification. A long video takes more than the ten minutes
     * Android grants a background job, and would start over from zero each time.
     */
    private suspend fun stayAwake() {
        NotificationManagerCompat.from(applicationContext).createNotificationChannel(
            NotificationChannel(CHANNEL, "Smaller copies", NotificationManager.IMPORTANCE_LOW)
        )
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Making a smaller copy")
            .setProgress(0, 0, true)
            .setOngoing(true)
            .build()
        try {
            setForeground(ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC))
        } catch (_: IllegalStateException) {
            // Not allowed when the app has been left before the job began. Short videos do not need it.
        }
    }

    /**
     * Runs Transformer and suspends until it finishes.
     *
     * Transformer must be built and started on a thread with a Looper, hence the hop to the main
     * dispatcher; the actual encoding happens on its own internal threads regardless.
     */
    @androidx.annotation.OptIn(markerClass = [UnstableApi::class])
    private suspend fun export(
        source: Uri,
        startMs: Long,
        endMs: Long,
        speed: Float,
        targetHeight: Int,
        bitrate: Int,
        /** What the copy has to measure at least, or 0. */
        shortSide: Int,
        target: File,
    ) {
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
                    .apply {
                        if (bitrate > 0) {
                            setVideoMimeType(if (hasHevc) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264)
                            setEncoderFactory(
                                DefaultEncoderFactory.Builder(applicationContext)
                                    .setRequestedVideoEncoderSettings(
                                        VideoEncoderSettings.Builder().setBitrate(bitrate).build()
                                    )
                                    .build()
                            )
                        }
                    }
                    // Writes an MP4 edit list instead of re-encoding — the difference between a
                    // near-instant, lossless trim and a full transcode of a 4K clip. It only
                    // survives a trim-only edit: both a speed change and a rescale rebuild every
                    // frame, so asking for the shortcut then would be misleading.
                    .experimentalSetMp4EditListTrimEnabled(speed == 1f && targetHeight <= 0 && bitrate <= 0)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, result: ExportResult) {
                            if (!continuation.isActive) return
                            // An encoder that cannot manage a size quietly takes a smaller one. A copy
                            // that lost more than was agreed must not replace the original.
                            if (shortSide > 0 && minOf(result.width, result.height) < shortSide * 0.9) {
                                continuation.cancel(IllegalStateException("The copy came out too small"))
                            } else {
                                continuation.resume(Unit)
                            }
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

                val audioEffects = mutableListOf<AudioProcessor>()
                val videoEffects = mutableListOf<Effect>()

                if (speed != 1f) {
                    // Audio and video are sped up together and by the same factor. Changing only the
                    // video track is a classic way to produce a clip whose sound drifts steadily out
                    // of sync with the picture.
                    audioEffects += SonicAudioProcessor().apply { setSpeed(speed) }
                    videoEffects += SpeedChangeEffect(speed)
                }
                if (targetHeight > 0) {
                    // Presentation scales by output height; the caller has already converted the
                    // short-side target into a height for this clip's orientation.
                    videoEffects += Presentation.createForHeight(targetHeight)
                }

                val edited = EditedMediaItem.Builder(clipped).apply {
                    if (audioEffects.isNotEmpty() || videoEffects.isNotEmpty()) {
                        setEffects(Effects(audioEffects, videoEffects))
                    }
                }.build()

                transformer.start(edited, target.absolutePath)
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

    /** Named for what was actually done, so the file is identifiable in a gallery months later. */
    private fun editedName(source: String, speed: Float, trimmed: Boolean, shrunk: Boolean): String {
        val base = source.substringBeforeLast('.', source)
        val suffix = when {
            shrunk -> "small"
            trimmed && speed != 1f -> "trimmed_${formatSpeedTag(speed)}"
            speed != 1f -> formatSpeedTag(speed)
            else -> "trimmed"
        }
        return "${base}_${suffix}_${System.currentTimeMillis()}.mp4"
    }

    /** "2x", or "1_5x" — a decimal point in a filename is asking for trouble. */
    private fun formatSpeedTag(speed: Float): String =
        if (speed == speed.toInt().toFloat()) {
            "${speed.toInt()}x"
        } else {
            "${speed.toString().replace('.', '_')}x"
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
        private const val KEY_SPEED = "speed"
        private const val KEY_DURATION_MS = "durationMs"
        private const val KEY_TARGET_HEIGHT = "targetHeight"
        private const val KEY_BITRATE = "bitrate"
        private const val KEY_SHORT_SIDE = "shortSide"
        private const val TAG_SHRINK = "picsift-shrink"
        private const val CHANNEL = "shrink"
        private const val NOTIFICATION_ID = 2
        const val KEY_OUTPUT_URI = "outputUri"

        /** Whether this phone can write the newer codec, which needs a third less for the same picture. */
        val hasHevc: Boolean by lazy {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { codec ->
                // The software encoder that every phone brings is slow and cannot do large pictures.
                codec.isEncoder && codec.isHardwareAccelerated &&
                    codec.supportedTypes.any { it.equals(MimeTypes.VIDEO_H265, ignoreCase = true) } &&
                    codec.getCapabilitiesForType(MimeTypes.VIDEO_H265).videoCapabilities
                        ?.areSizeAndRateSupported(1920, 1080, 30.0) == true
            }
        }

        fun shrinkJobs(context: Context): Flow<ShrinkJobs> =
            WorkManager.getInstance(context).getWorkInfosByTagFlow(TAG_SHRINK).map { jobs ->
                fun ids(of: List<WorkInfo>) = of.flatMap { it.tags }
                    .mapNotNull { it.removePrefix(SOURCE_TAG).toLongOrNull() }
                    .toSet()
                ShrinkJobs(
                    running = ids(jobs.filter { !it.state.isFinished }),
                    failed = ids(jobs.filter { it.state == WorkInfo.State.FAILED }),
                )
            }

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
            speed: Float,
            durationMs: Long,
            targetHeight: Int,
            bitrate: Int = 0,
            shortSide: Int = 0,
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
                KEY_SPEED to speed,
                KEY_DURATION_MS to durationMs,
                KEY_TARGET_HEIGHT to targetHeight,
                KEY_BITRATE to bitrate,
                KEY_SHORT_SIDE to shortSide,
            )

            val request = OneTimeWorkRequestBuilder<TrimExportWorker>()
                .setInputData(data)
                .addTag(TAG_TRIM)
                .addTag(tagFor(sourceId))
                .apply { if (bitrate > 0) addTag(TAG_SHRINK) }
                .build()

            // Unique per source id: a double tap on Confirm must not queue the same export twice and
            // leave two near-identical clips in the gallery.
            WorkManager.getInstance(context).enqueueUniqueWork(
                tagFor(sourceId),
                ExistingWorkPolicy.KEEP,
                request,
            )
        }

        private const val SOURCE_TAG = "picsift-trim-"

        fun tagFor(sourceId: Long) = "$SOURCE_TAG$sourceId"
    }
}
