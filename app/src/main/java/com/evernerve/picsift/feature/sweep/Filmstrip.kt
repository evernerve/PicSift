package com.evernerve.picsift.feature.sweep

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.evernerve.picsift.core.designsystem.Corner
import com.evernerve.picsift.core.designsystem.IconBadge
import com.evernerve.picsift.core.designsystem.Motion
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.PicSiftIcons
import com.evernerve.picsift.core.designsystem.RoundButton
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.core.designsystem.pressable
import com.evernerve.picsift.data.MediaScanner
import com.evernerve.picsift.domain.ShotGroup
import com.evernerve.picsift.domain.SweepState
import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.EditKind
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.domain.model.MediaType

/** Shared by the filmstrip and the collage tray, which take turns in the same place. */
val StripHeight = 64.dp

/**
 * Previous and upcoming items. Tapping a previous thumbnail jumps back to change its decision —
 * the main thing Sponge lacks, where a swipe is instantly final.
 */
@Composable
fun Filmstrip(state: SweepState, current: MediaItem, onFocus: (MediaItem) -> Unit) {
    val upcoming = state.upcoming(6)
    // A reopened or put-off item still has its old decision, so it would be in the history as well.
    val shownAhead = upcoming.map { it.id } + current.id
    val history = state.history(8).asReversed().filterNot { it.first.id in shownAhead }
    val listState = rememberLazyListState()

    LaunchedEffect(current.id, history.size) {
        listState.animateScrollToItem((history.size - 2).coerceAtLeast(0))
    }

    LazyRow(
        state = listState,
        modifier = Modifier.fillMaxWidth().height(StripHeight),
        contentPadding = PaddingValues(horizontal = Spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(history, key = { it.first.id }) { (item, decision) ->
            Thumb(item, decision, state.editFor(item.id), onClick = { onFocus(item) })
        }
        item(key = current.id) { Thumb(current, isCurrent = true) }
        // Dimmed so the eye is not pulled forward past the decision at hand.
        items(upcoming, key = { it.id }) { item -> Thumb(item, dim = true) }
    }
}

@Composable
private fun Thumb(
    item: MediaItem,
    decision: Decision? = null,
    edit: EditKind? = null,
    isCurrent: Boolean = false,
    dim: Boolean = false,
    onClick: (() -> Unit)? = null,
    outline: Color = PicSiftColors.Paper,
    outlined: Boolean = isCurrent,
    description: String? = null,
) {
    val size by animateDpAsState(
        targetValue = if (isCurrent) 60.dp else 48.dp,
        animationSpec = Motion.quick(),
        label = "thumbSize",
    )
    val shape = RoundedCornerShape(Corner.small)
    Box(
        Modifier
            .then(if (onClick != null) Modifier.pressable(onClick) else Modifier)
            .size(size)
            .then(if (outlined) Modifier.border(2.dp, outline, shape).padding(4.dp) else Modifier),
    ) {
        AsyncImage(
            model = MediaScanner.uriFor(item).toString(),
            contentDescription = description,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .clip(if (outlined) RoundedCornerShape(11.dp) else shape)
                .background(PicSiftColors.SurfaceContainer)
                .alpha(if (dim) 0.45f else 1f),
        )
        // Video is the exception and changes how you handle a card, so it is the one that is marked.
        if (item.type == MediaType.VIDEO) {
            Icon(
                PicSiftIcons.Play,
                contentDescription = "Video",
                tint = PicSiftColors.Paper,
                modifier = Modifier.align(Alignment.BottomStart).padding(5.dp).size(12.dp),
            )
        }
        if (decision != null) {
            // The colour carries the verdict, the icon the detail: a coral badge with scissors is a
            // clip that was shortened and whose original is on its way out.
            IconBadge(
                icon = when (edit) {
                    null -> decision.icon
                    EditKind.SPEED -> PicSiftIcons.Speed
                    else -> PicSiftIcons.Trim
                },
                color = decision.color,
                description = listOfNotNull(decision.word, edit?.label).joinToString(", "),
                size = 18.dp,
                modifier = Modifier.align(Alignment.TopEnd).padding(3.dp),
            )
        }
    }
}

/**
 * The shots of a group in place of the filmstrip. The ones that would stay are outlined, and a tap
 * shows one large.
 */
@Composable
fun GroupStrip(group: ShotGroup, shown: MediaItem, onShow: (MediaItem) -> Unit) {
    val keep = group.keep
    LazyRow(
        modifier = Modifier.fillMaxWidth().height(StripHeight),
        contentPadding = PaddingValues(horizontal = Spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        itemsIndexed(group.photos, key = { _, item -> item.id }) { index, item ->
            Thumb(
                item = item,
                isCurrent = item.id == shown.id,
                outlined = item.id == shown.id || item in keep,
                dim = item.id != shown.id && item !in keep,
                onClick = { onShow(item) },
                outline = if (item in keep) PicSiftColors.Keep else PicSiftColors.Paper,
                description = "Shot ${index + 1} of ${group.photos.size}",
            )
        }
    }
}

/**
 * The photos picked for a collage, in place of the filmstrip while there are any.
 *
 * Two photos is the floor: one "collage" is just a copy of a photo. Below that the tray says what is
 * missing rather than showing a button that does nothing.
 */
@Composable
fun CollageTray(items: List<MediaItem>, onBuild: () -> Unit, onClear: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(StripHeight)
            .padding(horizontal = Spacing.md)
            .clip(CircleShape)
            .background(PicSiftColors.Paper.copy(alpha = 0.08f))
            .padding(Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton(PicSiftIcons.Close, "Clear the collage", onClear)
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy((-14).dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.takeLast(4).forEach { item ->
                AsyncImage(
                    model = MediaScanner.uriFor(item).toString(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .border(2.dp, PicSiftColors.Ink, CircleShape),
                )
            }
        }
        if (items.size < 2) {
            Text(
                "Add one more photo",
                style = MaterialTheme.typography.labelLarge,
                color = PicSiftColors.OnSurfaceVariant,
                modifier = Modifier.padding(end = Spacing.md),
            )
        } else {
            Box(
                Modifier
                    .pressable(onBuild)
                    .height(48.dp)
                    .clip(CircleShape)
                    .background(PicSiftColors.Paper)
                    .padding(horizontal = Spacing.md),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Create collage of ${items.size}",
                    style = MaterialTheme.typography.labelLarge,
                    color = PicSiftColors.Ink,
                )
            }
        }
    }
}
