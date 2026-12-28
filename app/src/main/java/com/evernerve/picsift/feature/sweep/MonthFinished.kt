package com.evernerve.picsift.feature.sweep

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.evernerve.picsift.core.designsystem.Corner
import com.evernerve.picsift.core.designsystem.MainButton
import com.evernerve.picsift.core.designsystem.Motion
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.QuietButton
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.core.designsystem.formatBytes
import com.evernerve.picsift.core.designsystem.monthName
import com.evernerve.picsift.data.MediaScanner
import com.evernerve.picsift.domain.SweepState
import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.MediaItem
import java.time.YearMonth

/** The end of a month: what stays, what would go, and the one sensible next step. */
@Composable
fun MonthFinished(
    month: YearMonth?,
    state: SweepState,
    /** Name of the next month with work left, or null when there is none. */
    nextMonth: String?,
    onReview: () -> Unit,
    onNextMonth: () -> Unit,
    onClose: () -> Unit,
    onResetMonth: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Two taps, not a dialog. Resetting throws away every decision in the month and undo only
    // reverses one at a time, so it needs a deliberate second press — but a modal for something
    // this peripheral would be heavier than the action deserves. Tapping anything else abandons it.
    var confirmingReset by remember { mutableStateOf(false) }
    val condemned = state.markedForDeletion
    val kept = state.items.filter { state.decisionFor(it.id) == Decision.KEEP }

    Column(
        modifier.fillMaxSize().padding(horizontal = Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Fan(
            // What was kept, because that is what the month now is.
            photos = kept.ifEmpty { state.items }.take(3),
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )

        Text(
            text = "${month.monthName()}, sifted.",
            style = MaterialTheme.typography.displayLarge,
            color = PicSiftColors.Paper,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(Spacing.lg))
        if (condemned.isEmpty()) {
            Text(
                "Everything stays.",
                style = MaterialTheme.typography.bodyMedium,
                color = PicSiftColors.OnSurfaceVariant,
            )
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Figure("${kept.size}", "kept", PicSiftColors.Keep)
                Figure("${condemned.size}", "to delete", PicSiftColors.Delete)
                Figure(formatBytes(condemned.sumOf { it.sizeBytes }), "to free up", PicSiftColors.Paper)
            }
        }
        Spacer(Modifier.height(Spacing.xl))

        val wide = Modifier.fillMaxWidth()
        when {
            condemned.isNotEmpty() -> {
                MainButton("Review ${condemned.size} to delete", onReview, wide)
                Spacer(Modifier.height(12.dp))
                Note("Nothing has been deleted yet.")
            }
            nextMonth != null -> MainButton("Next: $nextMonth", onNextMonth, wide)
            else -> MainButton("All months", onClose, wide)
        }
        Spacer(Modifier.height(Spacing.xs))
        QuietButton(
            label = if (confirmingReset) "Tap again to clear every choice" else "Start this month over",
            onClick = {
                if (confirmingReset) {
                    confirmingReset = false
                    onResetMonth()
                } else {
                    confirmingReset = true
                }
            },
            color = if (confirmingReset) PicSiftColors.Delete else PicSiftColors.OnSurfaceVariant,
        )
        // Said plainly, because this is the one action in the app that undo cannot walk back.
        if (confirmingReset) Note("Photos already in the trash stay there.")
        Spacer(Modifier.height(Spacing.sm))
    }
}

@Composable
internal fun Figure(value: String, label: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.displaySmall, color = color, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelMedium, color = PicSiftColors.OnSurfaceVariant)
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = PicSiftColors.OnSurfaceVariant)
}

/** Three photos that open like a hand of cards. */
@Composable
internal fun Fan(photos: List<MediaItem>, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { open = true }
    val spread by animateFloatAsState(if (open) 1f else 0f, Motion.arrive(), label = "fan")

    Box(modifier.padding(vertical = Spacing.lg), contentAlignment = Alignment.Center) {
        // The first photo goes in the middle and on top.
        listOf(1 to -1f, 2 to 1f, 0 to 0f).forEach { (index, side) ->
            val item = photos.getOrNull(index) ?: return@forEach
            AsyncImage(
                model = MediaScanner.uriFor(item).toString(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .graphicsLayer {
                        val size = (0.8f + 0.2f * spread) * if (side == 0f) 1f else 0.9f
                        scaleX = size
                        scaleY = size
                        translationX = side * 0.46f * this.size.width * spread
                        translationY = if (side == 0f) 0f else 14.dp.toPx() * spread
                        rotationZ = side * 11f * spread
                    }
                    .heightIn(max = 236.dp)
                    .fillMaxHeight()
                    .aspectRatio(0.75f, matchHeightConstraintsFirst = true)
                    .clip(RoundedCornerShape(Corner.card))
                    .background(PicSiftColors.SurfaceContainer)
                    .border(3.dp, PicSiftColors.Surface, RoundedCornerShape(Corner.card)),
            )
        }
    }
}
