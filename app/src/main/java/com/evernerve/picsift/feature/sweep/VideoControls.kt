package com.evernerve.picsift.feature.sweep

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.PicSiftIcons
import com.evernerve.picsift.core.designsystem.RoundButton
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.core.designsystem.formatDuration
import com.evernerve.picsift.core.designsystem.pressable

/**
 * Where the video is and how long it goes on, at the foot of the picture.
 *
 * Buttons rather than tap-anywhere: a tap detector over the video would compete with the swipe over
 * whether a short movement is a tap. On the one gesture the whole app depends on, that is not worth
 * a saved button.
 */
@Composable
fun VideoControls(
    playing: Boolean,
    fast: Boolean,
    muted: Boolean,
    positionMs: Long,
    durationMs: Long,
    onTogglePlay: () -> Unit,
    onToggleFast: () -> Unit,
    onToggleSound: () -> Unit,
    onScrubbing: (Boolean) -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = PicSiftColors.Surface.copy(alpha = 0.55f)
    Column(
        modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(listOf(Color.Transparent, PicSiftColors.Surface.copy(alpha = 0.72f)))
            )
            .padding(start = Spacing.sm, end = Spacing.sm, top = Spacing.xl),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            RoundButton(
                icon = if (playing) PicSiftIcons.Pause else PicSiftIcons.Play,
                description = if (playing) "Pause" else "Play",
                onClick = onTogglePlay,
                background = glass,
            )
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .semantics { contentDescription = if (fast) "Play at normal speed" else "Play twice as fast" }
                    .pressable(onClick = onToggleFast, pressedScale = 0.88f)
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (fast) PicSiftColors.Paper else glass),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "2x",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (fast) PicSiftColors.Ink else PicSiftColors.Paper,
                )
            }
            RoundButton(
                icon = if (muted) PicSiftIcons.SoundOff else PicSiftIcons.SoundOn,
                description = if (muted) "Turn sound on" else "Turn sound off",
                onClick = onToggleSound,
                background = glass,
            )
        }
        Row(
            Modifier.padding(horizontal = Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Time(positionMs)
            Timeline(positionMs, durationMs, onScrubbing, onSeek, Modifier.weight(1f))
            Time(durationMs)
        }
    }
}

@Composable
private fun Time(ms: Long) {
    Text(
        text = if (ms < 500L) "0:00" else formatDuration(ms),
        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
        color = PicSiftColors.Paper,
        maxLines = 1,
    )
}

/** Touch it anywhere to jump there, drag to look through the clip. */
@Composable
private fun Timeline(
    positionMs: Long,
    durationMs: Long,
    onScrubbing: (Boolean) -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier,
) {
    var held by remember { mutableStateOf(false) }
    val duration by rememberUpdatedState(durationMs)
    val scrubbing by rememberUpdatedState(onScrubbing)
    val seek by rememberUpdatedState(onSeek)
    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    Box(
        modifier
            .height(48.dp)
            .systemGestureExclusion()
            .semantics {
                contentDescription = "Position in the video"
                // Whole seconds: the bar moves twenty times a second, and each change is an event
                // for a screen reader.
                val second = positionMs / 1000 * 1000f
                progressBarRangeInfo =
                    ProgressBarRangeInfo((second / durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f), 0f..1f)
                setProgress { target ->
                    seek((target * duration).toLong())
                    true
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    // Taken from the first touch on, so the card underneath never starts to move.
                    down.consume()
                    fun seekTo(x: Float) = seek(((x / size.width).coerceIn(0f, 1f) * duration).toLong())
                    held = true
                    scrubbing(true)
                    try {
                        seekTo(down.position.x)
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            // Also where the finger lifts: after a quick drag that is further on
                            // than the last movement.
                            seekTo(change.position.x)
                            if (!change.pressed) break
                        }
                    } finally {
                        held = false
                        scrubbing(false)
                    }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(if (held) 10.dp else 5.dp)
                .clip(CircleShape)
                .background(PicSiftColors.Paper.copy(alpha = 0.3f)),
        ) {
            // fillMaxWidth rejects a zero fraction.
            if (progress > 0f) {
                Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(PicSiftColors.Paper))
            }
        }
    }
}
