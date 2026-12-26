package com.evernerve.picsift.feature.sweep

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.ExoPlayer
import com.evernerve.picsift.core.designsystem.Corner
import com.evernerve.picsift.core.designsystem.MainButton
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.PicSiftIcons
import com.evernerve.picsift.core.designsystem.RoundButton
import com.evernerve.picsift.core.designsystem.SegmentedControl
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.core.designsystem.ToggleRow
import com.evernerve.picsift.core.designsystem.formatBytes
import com.evernerve.picsift.domain.TrimRange
import com.evernerve.picsift.domain.VideoExportPlan
import com.evernerve.picsift.domain.model.MediaItem
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs

/** What the trim sheet hands back when the user confirms. */
data class TrimConfirmation(
    val item: MediaItem,
    val range: TrimRange,
    val replaceOriginal: Boolean,
    /** 1.0 leaves timing alone; above that the clip plays faster and gets proportionally shorter. */
    val speed: Float,
    /** Target short side in pixels, or null to keep the source resolution. */
    val targetShortSide: Int?,
) {
    val changesAnything: Boolean get() = !range.isWholeClip || speed != 1f || targetShortSide != null
}

/**
 * Playback speeds offered.
 *
 * Stops at 4x deliberately. Past that a clip stops reading as a sped-up moment and becomes an
 * unwatchable blur, and the file is usually short enough by then that the saving no longer matters.
 */
val SPEED_OPTIONS = listOf(1f, 1.5f, 2f, 3f, 4f)

/**
 * The trim editor, presented over the card rather than as its own screen.
 *
 * A full navigation push would tear down the deck and lose its position, so trimming would feel like
 * leaving the task. As an overlay it reads as a detour: the card stays visible behind, and confirming
 * returns you to exactly where you were.
 *
 * Built as a plain overlay rather than a ModalBottomSheet on purpose — a sheet brings its own drag
 * and scrim handling, and this screen's entire interaction budget is already spent on gestures.
 */
@Composable
fun TrimSheet(
    item: MediaItem,
    player: ExoPlayer,
    strip: List<Bitmap>,
    onGrabFrame: (Long) -> Unit,
    onConfirm: (TrimConfirmation) -> Unit,
    onDismiss: () -> Unit,
    /** Space the navigation bar takes at the foot of the screen. */
    bottomInset: Dp,
) {
    val duration = item.durationMs ?: 0L
    var range by remember(item.id) { mutableStateOf(TrimRange.full(duration)) }
    var dragging by remember(item.id) { mutableStateOf(false) }
    /** Which handle is under the finger, for the floating timestamp. Null when not dragging. */
    var activeHandle by remember(item.id) { mutableStateOf<Boolean?>(null) }
    var replaceOriginal by remember { mutableStateOf(true) }
    var speed by remember(item.id) { mutableFloatStateOf(1f) }
    var targetShortSide by remember(item.id) { mutableStateOf<Int?>(null) }

    val plan = VideoExportPlan(
        range = range,
        speed = speed,
        targetShortSide = targetShortSide,
        sourceBytes = item.sizeBytes,
        sourceWidth = item.width,
        sourceHeight = item.height,
    )

    /**
     * Where playback actually is, polled while the sheet is open.
     *
     * ExoPlayer has no position callback — `currentPosition` is a value you read, so a playhead has
     * to sample it. 50 ms is about 20 updates a second, which is smooth for a 2dp line and costs
     * nothing next to the video decode already running. It follows seeks too, so dragging a handle
     * moves the playhead with it.
     */
    var playheadMs by remember(item.id) { mutableLongStateOf(0L) }
    var playing by remember(item.id) { mutableStateOf(true) }
    LaunchedEffect(item.id) {
        while (true) {
            playheadMs = player.currentPosition.coerceIn(0L, duration.coerceAtLeast(0L))
            delay(50)
        }
    }

    /**
     * Loops the selected range by polling rather than by clipping the media item.
     *
     * Clipping would be tidier, but it also prevents seeking outside the clip — which is exactly
     * what dragging a handle needs to do. Re-preparing the player on every handle release to switch
     * between clipped and unclipped costs a visible hitch. A 100 ms poll overshoots the end point by
     * at most a frame or two on a preview, which nobody can perceive, and it never re-prepares.
     */
    LaunchedEffect(range.startMs, range.endMs, dragging, playing, item.id) {
        if (dragging || !playing) return@LaunchedEffect

        // Jump to the start of the selection only when the playhead is outside it.
        //
        // This effect restarts whenever `playing` flips, so an unconditional seek here meant every
        // press of play rewound to the beginning of the range — resume became restart. Seeking only
        // when the position is genuinely out of bounds covers the cases that need it (the range
        // moved under the playhead, or a new clip loaded) and leaves an ordinary resume alone.
        val position = player.currentPosition
        if (position < range.startMs || position >= range.endMs) {
            player.seekTo(range.startMs)
        }
        player.play()

        while (true) {
            delay(100)
            if (player.currentPosition >= range.endMs) player.seekTo(range.startMs)
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = Corner.sheet, topEnd = Corner.sheet))
            .background(PicSiftColors.SurfaceContainer)
            .padding(start = 20.dp, end = 20.dp, top = Spacing.md, bottom = bottomInset + Spacing.md),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundButton(
                icon = if (playing) PicSiftIcons.Pause else PicSiftIcons.Play,
                description = if (playing) "Pause" else "Play",
                onClick = {
                    playing = !playing
                    if (playing) player.play() else player.pause()
                },
            )
            // Position against total length, the readout you want while scrubbing.
            Row(Modifier.weight(1f).padding(start = Spacing.xs)) {
                Text(
                    text = formatTime(playheadMs),
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    color = PicSiftColors.Paper,
                    modifier = Modifier.alignByBaseline(),
                )
                Text(
                    text = " / ${formatTime(duration)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = PicSiftColors.OnSurfaceVariant,
                    modifier = Modifier.alignByBaseline(),
                )
            }
            RoundButton(
                icon = PicSiftIcons.Frame,
                description = "Save this frame as a photo",
                // Stops on the frame being saved. It also leaves the decoder to the frame grab, which
                // gives up on a slow phone when the clip keeps playing next to it.
                onClick = {
                    playing = false
                    player.pause()
                    onGrabFrame(player.currentPosition)
                },
            )
            RoundButton(PicSiftIcons.Close, "Close the editor", onDismiss)
        }

        Spacer(Modifier.height(Spacing.md))
        Scrubber(
            strip = strip,
            range = range,
            playheadFraction = if (duration > 0L) playheadMs.toFloat() / duration else 0f,
            activeHandleStart = activeHandle,
            onSeek = { fraction ->
                // Scrubbing pauses, the way dragging a handle does. Playback resuming under your
                // finger while you are trying to find a frame is fighting you.
                player.pause()
                playing = false
                player.seekTo((fraction.coerceIn(0f, 1f) * duration).toLong())
            },
            onScrub = { fraction, movingStart, isDragging ->
                val atMs = (fraction.coerceIn(0f, 1f) * duration).toLong()
                val next = if (movingStart) {
                    TrimRange.of(atMs, range.endMs, duration, movingStart = true)
                } else {
                    TrimRange.of(range.startMs, atMs, duration, movingStart = false)
                }
                range = next
                dragging = isDragging
                activeHandle = if (isDragging) movingStart else null
                if (isDragging) {
                    // Live seek: the handle you are holding shows the exact frame it has landed
                    // on, so you can see where the dead air ends instead of scrubbing blind.
                    player.pause()
                    player.seekTo(if (movingStart) next.startMs else next.endMs)
                }
            },
        )

        Spacer(Modifier.height(Spacing.md))
        SettingRow("Speed") {
            SegmentedControl(
                options = SPEED_OPTIONS.map(::formatSpeed),
                selectedIndex = SPEED_OPTIONS.indexOf(speed),
                onSelect = { speed = SPEED_OPTIONS[it] },
                thumb = PicSiftColors.Trim,
                selectedText = PicSiftColors.Ink,
            )
        }

        // Only sizes that would shrink this clip, and nothing at all for one that is already small.
        val sizes = remember(item.id) { VideoExportPlan.optionsFor(item.width, item.height) }
        if (sizes.isNotEmpty()) {
            Spacer(Modifier.height(Spacing.sm))
            SettingRow("Size") {
                SegmentedControl(
                    options = listOf("${minOf(item.width, item.height)}p") + sizes.map { "${it}p" },
                    selectedIndex = targetShortSide?.let { sizes.indexOf(it) + 1 } ?: 0,
                    onSelect = { targetShortSide = sizes.getOrNull(it - 1) },
                    thumb = PicSiftColors.Trim,
                    selectedText = PicSiftColors.Ink,
                )
            }
        }

        Spacer(Modifier.height(Spacing.xs))
        ToggleRow(
            // Marked, not deleted: it goes through the same review as everything else, and only once
            // the new file exists.
            label = "Mark the original to delete",
            checked = replaceOriginal,
            onToggle = { replaceOriginal = !replaceOriginal },
            onColor = PicSiftColors.Delete,
        )

        Spacer(Modifier.height(Spacing.sm))
        val confirmation = TrimConfirmation(item, range, replaceOriginal, speed, targetShortSide)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Outcome(plan, item, Modifier.weight(1f))
            MainButton(
                label = "Save edit",
                onClick = { onConfirm(confirmation) },
                enabled = confirmation.changesAnything,
                color = PicSiftColors.Trim,
            )
        }
    }
}

@Composable
private fun SettingRow(label: String, control: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = PicSiftColors.OnSurfaceVariant,
            modifier = Modifier.width(64.dp),
        )
        control()
    }
}

/**
 * What the edit leaves you with, next to what you have now.
 *
 * Sizes are approximations and say so. Bitrate does not track pixel count exactly, and an encoder
 * spends proportionally more on a small frame — quoting an exact figure would be a number the app
 * cannot honour, and one wrong estimate teaches people to ignore every estimate afterwards.
 */
@Composable
private fun Outcome(plan: VideoExportPlan, item: MediaItem, modifier: Modifier) {
    val before = "${formatTime(item.durationMs ?: 0L)}, ${formatBytes(item.sizeBytes)}"
    Column(modifier) {
        Text(
            text = if (plan.changesAnything) {
                "${formatTime(plan.keptMs)}, about ${formatBytes(plan.estimatedBytes)}"
            } else {
                before
            },
            style = MaterialTheme.typography.labelLarge,
            color = PicSiftColors.Paper,
        )
        Text(
            text = if (plan.changesAnything) "instead of $before" else "Drag an end to cut",
            style = MaterialTheme.typography.labelSmall,
            color = PicSiftColors.OnSurfaceVariant,
        )
    }
}

/**
 * Dual handles over a strip of extracted frames.
 *
 * The frames are the point. A bare timestamp slider makes you scrub blind, guessing where the dead
 * air is; seeing twelve frames means you can spot the moment the interesting part starts and put the
 * handle there directly.
 */
@Composable
private fun Scrubber(
    strip: List<Bitmap>,
    range: TrimRange,
    playheadFraction: Float,
    activeHandleStart: Boolean?,
    onScrub: (fraction: Float, movingStart: Boolean, isDragging: Boolean) -> Unit,
    onSeek: (fraction: Float) -> Unit,
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    val density = LocalDensity.current
    val handleWidth = 18.dp
    val handleWidthPx = with(density) { handleWidth.toPx() }

    // Read through rememberUpdatedState inside the gesture. This is the whole reason the handles
    // did not move before: a pointerInput keyed on a constant is set up exactly once and captures
    // whatever its lambdas closed over at that moment. Every drag was therefore computed against
    // the range as it stood on first composition, so the handle recomputed the same position and
    // appeared welded to the ends.
    val currentRange by rememberUpdatedState(range)
    val currentScrub by rememberUpdatedState(onScrub)
    val currentSeek by rememberUpdatedState(onSeek)
    val currentWidth by rememberUpdatedState(widthPx)

    // How close a touch must land to count as grabbing a handle rather than scrubbing. Roughly a
    // fingertip: generous enough that the handles stay easy to catch, tight enough that the rest of
    // the bar is free for seeking.
    val grabRadiusPx = with(density) { 26.dp.toPx() }

    Box(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(Corner.small))
            .background(PicSiftColors.SurfaceHigh)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            // The handles start at the screen edges, where Android would take the drag for its back
            // gesture and leave the month.
            .systemGestureExclusion()
            // One gesture for the whole strip rather than one per handle. Picking whichever handle
            // is nearer to the touch turns two 18dp slivers into a full-width target, and tracking
            // the finger's absolute position instead of accumulating deltas means the handle cannot
            // drift out of step with where you are actually touching.
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val width = currentWidth.coerceAtLeast(1f)
                    val startX = currentRange.startFraction * width
                    val endX = currentRange.endFraction * width
                    val toStart = abs(down.position.x - startX)
                    val toEnd = abs(down.position.x - endX)

                    var lastX = down.position.x

                    if (minOf(toStart, toEnd) <= grabRadiusPx) {
                        // Near a handle: move it, as before.
                        val movingStart = toStart <= toEnd
                        currentScrub(lastX / width, movingStart, true)
                        horizontalDrag(down.id) { change ->
                            lastX = change.position.x
                            currentScrub(lastX / width, movingStart, true)
                        }
                        currentScrub(lastX / width, movingStart, false)
                    } else {
                        // Anywhere else: scrub the video. The bar showing where playback is should
                        // also be the bar you use to get somewhere, which is what every video player
                        // does — reserving the whole strip for the two handles made the most obvious
                        // gesture on the screen do nothing.
                        currentSeek(lastX / width)
                        horizontalDrag(down.id) { change ->
                            lastX = change.position.x
                            currentSeek(lastX / width)
                        }
                    }
                }
            },
    ) {
        if (strip.isEmpty()) {
            // A codec the device cannot decode: degrade to a plain bar rather than an empty hole.
            Box(Modifier.fillMaxWidth().fillMaxHeight().background(PicSiftColors.SurfaceContainer))
        } else {
            Row(Modifier.fillMaxWidth().fillMaxHeight()) {
                strip.forEach { frame ->
                    Image(
                        bitmap = frame.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        }

        // Everything outside the selection dims, so the kept portion is unmistakable. Guarded
        // because fillMaxWidth rejects a zero fraction, and an untrimmed range produces exactly
        // that at both ends.
        if (range.startFraction > 0f) {
            Box(
                Modifier
                    .fillMaxWidth(range.startFraction)
                    .fillMaxHeight()
                    .background(PicSiftColors.Surface.copy(alpha = 0.75f)),
            )
        }
        val tailFraction = 1f - range.endFraction
        if (tailFraction > 0f) {
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxWidth(tailFraction)
                    .fillMaxHeight()
                    .background(PicSiftColors.Surface.copy(alpha = 0.75f)),
            )
        }

        // The playhead, drawn above the dimming so it stays visible in the trimmed-away regions —
        // seeing where playback is *outside* the selection is exactly how you judge where to put a
        // handle. Below the handles, so it never obscures the thing you are dragging.
        val headX = playheadFraction.coerceIn(0f, 1f) * widthPx
        val headOffset = with(density) {
            // Centred on the position rather than starting at it, and kept inside the strip so the
            // line never hangs off either end.
            val half = 1.5.dp.toPx()
            (headX - half).coerceIn(0f, (widthPx - 2 * half).coerceAtLeast(0f)).toDp()
        }
        Box(
            Modifier
                .offset(x = headOffset)
                .width(3.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(2.dp))
                .background(PicSiftColors.Paper),
        )

        // Handles are purely visual: the gesture lives on the parent, so these need no pointer
        // input of their own and cannot fight the parent for events.
        Handle(
            offsetPx = range.startFraction * widthPx,
            width = handleWidth,
            active = activeHandleStart == true,
        )
        Handle(
            offsetPx = range.endFraction * widthPx - handleWidthPx,
            width = handleWidth,
            active = activeHandleStart == false,
        )

        // The precise timestamp of whichever handle is held, floating above it.
        //
        // This replaces the fixed 0.1s nudge buttons. On a 300px strip covering a minute, one pixel
        // is roughly 200 ms, so a bare handle is imprecise -- but the answer is better feedback, not
        // arbitrary step buttons. With the exact time on screen and the live frame behind it, you can
        // see precisely where the cut lands and adjust until it reads right.
        if (activeHandleStart != null) {
            val fraction = if (activeHandleStart) range.startFraction else range.endFraction
            val atMs = if (activeHandleStart) range.startMs else range.endMs
            val labelWidthPx = with(density) { 58.dp.toPx() }
            val labelX = (fraction * widthPx - labelWidthPx / 2f)
                .coerceIn(0f, (widthPx - labelWidthPx).coerceAtLeast(0f))
            Box(
                Modifier
                    .offset(x = with(density) { labelX.toDp() })
                    .padding(top = 2.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(PicSiftColors.Trim)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(
                    text = formatTime(atMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = PicSiftColors.Surface,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun Handle(offsetPx: Float, width: Dp, active: Boolean) {
    val density = LocalDensity.current
    Box(
        Modifier
            .offset(x = with(density) { offsetPx.coerceAtLeast(0f).toDp() })
            .width(width)
            .fillMaxHeight()
            // Clipped by the handle itself, not left to the parent.
            //
            // This is why they looked rectangular once moved: the only rounding came from the
            // scrubber's own rounded clip, so a handle appeared rounded at the extreme ends and
            // squared off everywhere in between. Its own clip makes it consistent at every position.
            .clip(RoundedCornerShape(9.dp))
            .background(if (active) PicSiftColors.Paper else PicSiftColors.Trim),
        contentAlignment = Alignment.Center,
    ) {
        // A grip mark, so the bar reads as something you grab rather than a divider.
        Box(
            Modifier
                .width(2.dp)
                .height(if (active) 26.dp else 20.dp)
                .background(PicSiftColors.Surface.copy(alpha = 0.85f)),
        )
    }
}

private fun formatSpeed(speed: Float): String =
    if (speed == speed.toInt().toFloat()) "${speed.toInt()}x" else "${speed}x"

private fun formatTime(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    val tenths = (ms % 1000) / 100
    return String.format(Locale.US, "%d:%02d.%d", minutes, seconds, tenths)
}
