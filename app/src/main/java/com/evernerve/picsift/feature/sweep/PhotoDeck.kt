package com.evernerve.picsift.feature.sweep

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.ExoPlayer
import coil3.compose.AsyncImage
import com.evernerve.picsift.core.designsystem.Corner
import com.evernerve.picsift.core.designsystem.Motion
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.PicSiftIcons
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.core.designsystem.takenAt
import com.evernerve.picsift.data.MediaScanner
import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.domain.model.MediaType

/**
 * The photo being judged, with the next ones already waiting behind it.
 *
 * Each photo keeps its own shape: no grey box around it, nothing cropped. The next photo stays
 * invisible until the current one starts to move and then grows into place, so there is never
 * anything next to the photo you are looking at. It is composed all the same, which means it is
 * decoded by the time it is needed.
 */
@Composable
fun PhotoDeck(
    current: MediaItem,
    upcoming: List<MediaItem>,
    player: ExoPlayer,
    swipeEnabled: Boolean,
    intent: SwipeIntent,
    command: SwipeCommand?,
    enterFrom: Decision?,
    onIntentChange: (SwipeIntent) -> Unit,
    onDecided: (Decision) -> Unit,
    onZoomChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    // How far the next photo has come forward. It starts there after an undo, so the photo that was
    // on top is still visible while the old one slides back over it.
    val lift = remember(current.id) { Animatable(if (enterFrom == null) 0f else 1f) }
    LaunchedEffect(current.id, intent) {
        lift.animateTo(
            targetValue = intent.fraction.coerceIn(0f, 1f),
            animationSpec = if (intent.decision == null) Motion.settle() else Motion.press(),
        )
    }

    Box(modifier) {
        upcoming.asReversed().forEach { item ->
            val isNext = item.id == upcoming.first().id
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val scale = 0.9f + 0.1f * lift.value
                        scaleX = scale
                        scaleY = scale
                        alpha = if (isNext) lift.value.coerceIn(0f, 1f) else 0f
                    },
                contentAlignment = Alignment.Center,
            ) {
                Photo(item, player = null)
            }
        }

        SwipeCard(
            key = current.id,
            enabled = swipeEnabled,
            command = command,
            enterFrom = enterFrom,
            onIntentChange = onIntentChange,
            onDecided = onDecided,
            onZoomChange = onZoomChange,
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Photo(current, player, videoControls = swipeEnabled) { Stamp(intent) }
            }
        }
    }
}

/** One photo or video at its own proportions, as large as the space allows. */
@Composable
private fun Photo(
    item: MediaItem,
    player: ExoPlayer?,
    videoControls: Boolean = false,
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    // MediaStore's dimensions are only the opening guess: they are missing for some files and wrong
    // for others. The decoded picture has the last word.
    var aspect by remember(item.id) { mutableStateOf(item.aspectRatio) }
    Box(
        Modifier
            .then(aspect?.let { Modifier.aspectRatio(it) } ?: Modifier.fillMaxSize())
            .clip(RoundedCornerShape(Corner.card))
            .background(PicSiftColors.SurfaceContainer),
    ) {
        if (item.type == MediaType.VIDEO && player != null) {
            VideoPreview(
                item = item,
                player = player,
                onAspect = { aspect = it },
                modifier = Modifier.fillMaxSize(),
                controls = videoControls,
            )
        } else {
            AsyncImage(
                model = MediaScanner.uriFor(item).toString(),
                contentDescription = listOfNotNull(
                    if (item.type == MediaType.VIDEO) "Video" else "Photo",
                    item.takenAt(),
                ).joinToString(", "),
                contentScale = ContentScale.Fit,
                onSuccess = {
                    val size = it.painter.intrinsicSize
                    if (size.width > 0f && size.height > 0f) aspect = size.width / size.height
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        overlay()
    }
}

val Decision.color: Color
    get() = when (this) {
        Decision.KEEP -> PicSiftColors.Keep
        Decision.DELETE -> PicSiftColors.Delete
        Decision.SKIP -> PicSiftColors.Skip
    }

val Decision.icon: ImageVector
    get() = when (this) {
        Decision.KEEP -> PicSiftIcons.Check
        Decision.DELETE -> PicSiftIcons.Close
        Decision.SKIP -> PicSiftIcons.Later
    }

val Decision.word: String
    get() = when (this) {
        Decision.KEEP -> "Keep"
        Decision.DELETE -> "Delete"
        Decision.SKIP -> "Later"
    }

/**
 * What letting go would do. It sits in the corner that leaves the screen last, and it is the only
 * thing ever drawn over the photo: a tint would have you judging a coloured version of it.
 */
@Composable
private fun BoxScope.Stamp(intent: SwipeIntent) {
    val decision = intent.decision ?: return
    DecisionStamp(
        decision = decision,
        shown = intent.fraction.coerceIn(0f, 1f),
        modifier = Modifier.align(
            when (decision) {
                Decision.KEEP -> Alignment.TopStart
                Decision.DELETE -> Alignment.TopEnd
                Decision.SKIP -> Alignment.BottomCenter
            }
        ),
    )
}

/** A verdict as an icon and a word, growing in as [shown] goes from 0 to 1. */
@Composable
fun DecisionStamp(decision: Decision, shown: Float, modifier: Modifier = Modifier) {
    Row(
        modifier
            .padding(18.dp)
            .graphicsLayer {
                alpha = shown
                scaleX = 0.7f + 0.3f * shown
                scaleY = 0.7f + 0.3f * shown
            }
            .height(52.dp)
            .clip(CircleShape)
            .background(decision.color)
            .padding(start = 16.dp, end = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(decision.icon, null, tint = PicSiftColors.Ink, modifier = Modifier.size(26.dp))
        Text(decision.word, style = MaterialTheme.typography.headlineSmall, color = PicSiftColors.Ink)
    }
}

/** Light from the edge the photo is heading for. Drawn behind it, never over it. */
@Composable
fun BoxScope.EdgeGlow(intent: SwipeIntent) {
    val decision = intent.decision ?: return
    val color = decision.color
    // Eased by hand: an even ramp has a visible seam where it starts.
    val ramp = listOf(0f, 0.04f, 0.16f, 0.42f, 1f).map { color.copy(alpha = it) }
    Box(
        Modifier
            .align(
                when (decision) {
                    Decision.KEEP -> Alignment.CenterEnd
                    Decision.DELETE -> Alignment.CenterStart
                    Decision.SKIP -> Alignment.TopCenter
                }
            )
            .then(
                if (decision == Decision.SKIP) Modifier.fillMaxWidth().height(220.dp)
                else Modifier.fillMaxHeight().width(200.dp)
            )
            .graphicsLayer { alpha = 0.55f * intent.fraction.coerceIn(0f, 1f) }
            .background(
                when (decision) {
                    Decision.KEEP -> Brush.horizontalGradient(ramp)
                    Decision.DELETE -> Brush.horizontalGradient(ramp.asReversed())
                    Decision.SKIP -> Brush.verticalGradient(ramp.asReversed())
                }
            ),
    )
}
