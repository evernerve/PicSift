package com.evernerve.picsift.data

import android.content.ContentResolver
import android.content.ContentValues
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Environment
import android.provider.MediaStore
import com.evernerve.picsift.domain.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Pulls still frames out of a video: the strip behind the trim scrubber, and the frame-grab feature.
 *
 * All of it is on the IO dispatcher and all of it is failure-tolerant. A gallery of real files
 * contains truncated downloads, unsupported codecs and zero-byte stubs, and none of those should be
 * able to take down the sheet the user is looking at.
 */
class FrameExtractor(private val resolver: ContentResolver) {

    /**
     * [count] frames spread evenly across the clip, for the scrubber strip.
     *
     * Sampled at 1/8 scale where the platform allows it. Full-resolution frames are pointless at a
     * 40dp thumbnail and a dozen of them at 4K would be tens of megabytes of bitmap for a strip
     * nobody looks at closely.
     */
    suspend fun stripFrames(item: MediaItem, count: Int): List<Bitmap> =
        withContext(Dispatchers.IO) {
            val duration = item.durationMs ?: return@withContext emptyList()
            if (duration <= 0L || count <= 0) return@withContext emptyList()

            val retriever = MediaMetadataRetriever()
            val frames = ArrayList<Bitmap>(count)
            try {
                retriever.setDataSource(resolver.openFileDescriptor(uriOf(item), "r")?.fileDescriptor
                    ?: return@withContext emptyList())

                repeat(count) { index ->
                    // Sampled at the midpoint of each slice rather than its edge: the first and last
                    // frames of a clip are often black or a fade, which would make the strip
                    // useless exactly where the handles start.
                    val atMs = duration * (2 * index + 1) / (2 * count)
                    val frame = runCatching {
                        retriever.getScaledFrameAtTimeOrNull(atMs * 1_000L)
                    }.getOrNull()
                    if (frame != null) frames += frame
                }
            } catch (_: Exception) {
                // A codec the device cannot open is a normal thing to find in a real gallery. The
                // scrubber degrades to a plain bar rather than the sheet failing to open.
            } finally {
                runCatching { retriever.release() }
            }
            frames
        }

    // getScaledFrameAtTime is API 27+ and minSdk here is 30, so no fallback branch is needed. It
    // avoids decoding a full 4K frame purely to shrink it to a thumbnail.
    private fun MediaMetadataRetriever.getScaledFrameAtTimeOrNull(atUs: Long): Bitmap? =
        getScaledFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 160, 160)

    /**
     * Saves the frame at [atMs] as a full-quality JPEG in `Pictures/PicSift`.
     *
     * Two details that matter more than they look. `OPTION_CLOSEST` rather than
     * `OPTION_CLOSEST_SYNC`: sync-only would snap to the nearest keyframe, which can be seconds
     * away, and grabbing a frame is usually about catching one specific expression. And the saved
     * image inherits the video's DATE_TAKEN, so it lands in the month the moment belongs to rather
     * than appearing as something shot today.
     *
     * @return the display name written, or null on failure.
     */
    suspend fun grabFrame(item: MediaItem, atMs: Long): String? = withContext(Dispatchers.IO) {
        val bitmap: Bitmap = decodeFrame(item, atMs) ?: return@withContext null

        val baseName = item.displayName.substringBeforeLast('.', item.displayName)
        val name = "${baseName}_frame_${atMs}.jpg"

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/PicSift")
            item.dateTakenMs?.let { put(MediaStore.MediaColumns.DATE_TAKEN, it) }
            // Written as pending so nothing else in the system can see a half-flushed JPEG.
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val target = resolver.insert(collection, values) ?: return@withContext null

        try {
            resolver.openOutputStream(target)?.use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)) {
                    throw IOException("JPEG compression failed")
                }
            } ?: throw IOException("Could not open the output stream")
            item.dateTakenMs?.let { resolver.writeTakenDate(target, it) }

            resolver.update(
                target,
                ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                null,
                null,
            )
            name
        } catch (_: Exception) {
            // Never leave a pending, half-written image behind: it would be invisible to the gallery
            // but still occupying space, which is the opposite of this app's job.
            runCatching { resolver.delete(target, null, null) }
            null
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * OPTION_CLOSEST, not OPTION_CLOSEST_SYNC. Sync-only snaps to the nearest keyframe, which can be
     * seconds away, and grabbing a frame is almost always about catching one specific expression.
     */
    private fun decodeFrame(item: MediaItem, atMs: Long): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            resolver.openFileDescriptor(uriOf(item), "r")?.use { file ->
                retriever.setDataSource(file.fileDescriptor)
                // Android's frame decoder times out when the phone is busy, so it gets more than one go.
                (1..3).firstNotNullOfOrNull {
                    retriever.getFrameAtTime(atMs * 1_000L, MediaMetadataRetriever.OPTION_CLOSEST)
                }
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun uriOf(item: MediaItem) = MediaScanner.uriFor(item)
}
