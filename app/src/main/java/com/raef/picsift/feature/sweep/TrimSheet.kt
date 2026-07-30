package com.raef.picsift.feature.sweep

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.ExoPlayer
import com.raef.picsift.core.designsystem.PicSiftColors
import com.raef.picsift.core.designsystem.Spacing
import com.raef.picsift.domain.TrimRange
import com.raef.picsift.domain.model.MediaItem
import kotlinx.coroutines.delay
import java.util.Locale

/** What the trim sheet hands back when the user confirms. */
data class TrimConfirmation(val item: MediaItem, val range: TrimRange, val replaceOriginal: Boolean)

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
    notice: String?,
    onConfirm: (TrimConfirmation) -> Unit,
    onDismiss: () -> Unit,
) {
    val duration = item.durationMs ?: 0L
    var range by remember(item.id) { mutableStateOf(TrimRange.full(duration)) }
    var dragging by remember(item.id) { mutableStateOf(false) }
    var replaceOriginal by remember { mutableStateOf(true) }

    /**
     * Loops the selected range by polling rather than by clipping the media item.
     *
     * Clipping would be tidier, but it also prevents seeking outside the clip — which is exactly
     * what dragging a handle needs to do. Re-preparing the player on every handle release to switch
     * between clipped and unclipped costs a visible hitch. A 100 ms poll overshoots the end point by
     * at most a frame or two on a preview, which nobody can perceive, and it never re-prepares.
     */
    LaunchedEffect(range.startMs, range.endMs, dragging, item.id) {
        if (dragging) return@LaunchedEffect
        player.seekTo(range.startMs)
        player.play()
        while (true) {
            delay(100)
            if (player.currentPosition >= range.endMs) player.seekTo(range.startMs)
        }
    }

    Box(
        Modifier
            .fillMaxWidth()
            .background(PicSiftColors.SurfaceContainer)
            .padding(Spacing.md),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "TRIM",
                    style = MaterialTheme.typography.labelSmall,
                    color = PicSiftColors.Trim,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.width(Spacing.sm))
                Text(
                    text = "${formatTime(range.startMs)} → ${formatTime(range.endMs)}" +
                        "  ·  keeps ${formatTime(range.selectedMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = PicSiftColors.OnSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "✕",
                    style = MaterialTheme.typography.titleMedium,
                    color = PicSiftColors.OnSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = Spacing.sm, vertical = 2.dp),
                )
            }

            Spacer(Modifier.height(Spacing.sm))

            Scrubber(
                strip = strip,
                range = range,
                // movingStart comes from the callback rather than being inferred by comparing the
                // new range against the old one: `range` is reassigned on the line above, so any
                // such comparison would read the value it was just given.
                onRangeChange = { newRange, movingStart, isDragging ->
                    range = newRange
                    dragging = isDragging
                    if (isDragging) {
                        // Live seek: dragging a handle shows the exact frame it lands on, so you can
                        // see where the dead air ends instead of scrubbing blind.
                        player.pause()
                        player.seekTo(if (movingStart) newRange.startMs else newRange.endMs)
                    }
                },
            )

            Spacer(Modifier.height(Spacing.sm))
            NudgeRow(
                range = range,
                onRangeChange = { range = it },
                onSeek = { player.seekTo(it) },
            )

            Spacer(Modifier.height(Spacing.sm))
            Text(
                text = estimateLine(item, range),
                style = MaterialTheme.typography.labelSmall,
                color = if (range.isWholeClip) PicSiftColors.OnSurfaceVariant else PicSiftColors.Accent,
            )

            if (notice != null) {
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    text = notice,
                    style = MaterialTheme.typography.labelSmall,
                    color = PicSiftColors.Accent,
                )
            }

            Spacer(Modifier.height(Spacing.sm))
            Row(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { replaceOriginal = !replaceOriginal }
                    .padding(vertical = Spacing.xs, horizontal = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(16.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(
                            if (replaceOriginal) PicSiftColors.Delete else PicSiftColors.SurfaceHigh
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (replaceOriginal) {
                        Text(
                            "✓",
                            style = MaterialTheme.typography.labelSmall,
                            color = PicSiftColors.Surface,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Spacer(Modifier.width(Spacing.sm))
                Text(
                    text = "Mark the original for deletion once the trim succeeds",
                    style = MaterialTheme.typography.labelSmall,
                    color = PicSiftColors.OnSurfaceVariant,
                )
            }

            Spacer(Modifier.height(Spacing.sm))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                SheetButton(
                    label = "Save frame",
                    color = PicSiftColors.Accent,
                    filled = false,
                    modifier = Modifier.weight(1f),
                ) { onGrabFrame(player.currentPosition) }

                SheetButton(
                    label = if (range.isWholeClip) "Nothing trimmed" else "Trim in background",
                    color = PicSiftColors.Trim,
                    filled = true,
                    enabled = !range.isWholeClip,
                    modifier = Modifier.weight(1.4f),
                ) { onConfirm(TrimConfirmation(item, range, replaceOriginal)) }
            }
        }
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
    onRangeChange: (range: TrimRange, movingStart: Boolean, isDragging: Boolean) -> Unit,
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    val density = LocalDensity.current
    val handleWidth = 14.dp
    val handleWidthPx = with(density) { handleWidth.toPx() }

    fun msAt(fraction: Float): Long =
        (fraction.coerceIn(0f, 1f) * range.durationMs).toLong()

    Box(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(PicSiftColors.SurfaceHigh)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) },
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

        Handle(
            offsetPx = range.startFraction * widthPx,
            width = handleWidth,
            onDrag = { deltaPx, done ->
                val newStart = msAt((range.startFraction * widthPx + deltaPx) / widthPx)
                onRangeChange(
                    TrimRange.of(newStart, range.endMs, range.durationMs, movingStart = true),
                    true,
                    !done,
                )
            },
        )
        Handle(
            offsetPx = range.endFraction * widthPx - handleWidthPx,
            width = handleWidth,
            onDrag = { deltaPx, done ->
                val newEnd = msAt((range.endFraction * widthPx + deltaPx) / widthPx)
                onRangeChange(
                    TrimRange.of(range.startMs, newEnd, range.durationMs, movingStart = false),
                    false,
                    !done,
                )
            },
        )
    }
}

@Composable
private fun Handle(
    offsetPx: Float,
    width: Dp,
    onDrag: (deltaPx: Float, done: Boolean) -> Unit,
) {
    val density = LocalDensity.current
    Box(
        Modifier
            .offset(x = with(density) { offsetPx.coerceAtLeast(0f).toDp() })
            .width(width)
            .fillMaxHeight()
            .background(PicSiftColors.Trim)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = { onDrag(0f, true) },
                    onDragCancel = { onDrag(0f, true) },
                ) { _, delta -> onDrag(delta, false) }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .width(2.dp)
                .height(20.dp)
                .background(PicSiftColors.Surface.copy(alpha = 0.8f)),
        )
    }
}

/** Frame-accurate nudges, because a fingertip cannot resolve 100 ms on a 300 px strip. */
@Composable
private fun NudgeRow(
    range: TrimRange,
    onRangeChange: (TrimRange) -> Unit,
    onSeek: (Long) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        listOf(
            Triple("start −0.1s", true, -100L),
            Triple("start +0.1s", true, 100L),
            Triple("end −0.1s", false, -100L),
            Triple("end +0.1s", false, 100L),
        ).forEach { (label, isStart, deltaMs) ->
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(PicSiftColors.SurfaceHigh)
                    .clickable {
                        val next = if (isStart) {
                            TrimRange.of(
                                range.startMs + deltaMs,
                                range.endMs,
                                range.durationMs,
                                movingStart = true,
                            )
                        } else {
                            TrimRange.of(
                                range.startMs,
                                range.endMs + deltaMs,
                                range.durationMs,
                                movingStart = false,
                            )
                        }
                        onRangeChange(next)
                        onSeek(if (isStart) next.startMs else next.endMs)
                    }
                    .padding(vertical = Spacing.xs),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = PicSiftColors.OnSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SheetButton(
    label: String,
    color: Color,
    filled: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val scale by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.98f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 400f),
        label = "sheetButton",
    )
    Box(
        modifier
            .height(46.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (filled) color else PicSiftColors.SurfaceHigh)
            .alpha(if (enabled) scale else 0.4f)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (filled) PicSiftColors.Surface else color,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/**
 * Says what will be saved, and hedges honestly about speed.
 *
 * Users tolerate slow; they do not tolerate surprise. A trim-only edit on an MP4 can be written as an
 * edit list with no re-encoding — effectively instant and lossless — but whether that path is
 * available depends on the container and codec, and we cannot know until we try. So the wording
 * promises "usually", not "always". Overclaiming here would be worse than saying nothing.
 */
private fun estimateLine(item: MediaItem, range: TrimRange): String {
    if (range.isWholeClip) return "Drag the handles to choose what to keep."
    val saved = range.estimatedSavedBytes(item.sizeBytes)
    val cut = formatTime(range.removedMs)
    return "Cuts $cut · saves roughly ${formatBytes(saved)} · usually instant for MP4"
}

private fun formatTime(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    val tenths = (ms % 1000) / 100
    return String.format(Locale.US, "%d:%02d.%d", minutes, seconds, tenths)
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000_000L -> String.format(Locale.US, "%.1f GB", bytes / 1_000_000_000.0)
    bytes >= 1_000_000L -> String.format(Locale.US, "%.0f MB", bytes / 1_000_000.0)
    bytes >= 1_000L -> String.format(Locale.US, "%.0f KB", bytes / 1_000.0)
    else -> "$bytes B"
}
