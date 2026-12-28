package com.evernerve.picsift.domain

import com.evernerve.picsift.domain.model.MediaItem

/** One way to make a video smaller. */
data class ShrinkOption(
    val label: String,
    /** The short side of the picture, as in 1080p. */
    val shortSide: Int,
    /** The height to ask the encoder for, or null when the picture keeps its size. */
    val targetHeight: Int?,
    /** Bits per second for the picture. */
    val bitrate: Int,
    val estimatedBytes: Long,
)

object VideoShrink {

    /** What HEVC needs to still look good on a phone and a television. */
    private val HEVC_BITRATES = listOf(1080 to 6_000_000, 720 to 3_000_000, 480 to 1_500_000)

    /** The older codec needs about this much more for the same picture. */
    private const val AVC_FACTOR = 1.5

    private const val SOUND = 192_000

    /** A copy has to be clearly smaller, or it is not worth touching the video for. */
    private const val WORTH_IT = 0.7

    /** At most two choices, the better looking one first. None when the video is small already. */
    fun options(item: MediaItem, hevc: Boolean): List<ShrinkOption> {
        val seconds = (item.durationMs ?: 0L) / 1000.0
        val shortSide = minOf(item.width, item.height)
        if (seconds <= 0 || shortSide <= 0) return emptyList()
        return HEVC_BITRATES
            .filter { (side, _) -> side <= shortSide }
            .map { (side, bits) ->
                val bitrate = if (hevc) bits else (bits * AVC_FACTOR).toInt()
                ShrinkOption(
                    label = "",
                    shortSide = side,
                    targetHeight = VideoExportPlan(
                        range = TrimRange.full(item.durationMs ?: 0L),
                        speed = 1f,
                        targetShortSide = side,
                        sourceBytes = item.sizeBytes,
                        // As the picture is seen, because that is what the encoder is asked for.
                        sourceWidth = if (item.isTurned) item.height else item.width,
                        sourceHeight = if (item.isTurned) item.width else item.height,
                    ).targetHeightOrNull(),
                    bitrate = bitrate,
                    estimatedBytes = ((bitrate + SOUND) * seconds / 8).toLong(),
                )
            }
            .filter { it.estimatedBytes < item.sizeBytes * WORTH_IT }
            .take(2)
            .mapIndexed { index, option -> option.copy(label = if (index == 0) "Smaller" else "Smallest") }
    }
}
