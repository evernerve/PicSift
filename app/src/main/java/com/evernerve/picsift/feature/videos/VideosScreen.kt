package com.evernerve.picsift.feature.videos

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.evernerve.picsift.core.designsystem.Corner
import com.evernerve.picsift.core.designsystem.IconBadge
import com.evernerve.picsift.core.designsystem.MainButton
import com.evernerve.picsift.core.designsystem.Motion
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.PicSiftIcons
import com.evernerve.picsift.core.designsystem.RoundButton
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.core.designsystem.formatBytes
import com.evernerve.picsift.core.designsystem.formatDuration
import com.evernerve.picsift.core.designsystem.pressable
import com.evernerve.picsift.core.designsystem.rememberHaptics
import com.evernerve.picsift.core.designsystem.takenAt
import com.evernerve.picsift.data.MediaScanner
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.feature.sweep.VideoPreview
import com.evernerve.picsift.feature.sweep.rememberSweepPlayer

/**
 * Every video at once, largest first, because a handful of them usually holds most of the space.
 *
 * Two speeds. A tap marks a video that is recognisable from its picture; holding one opens it, and
 * from there Keep and Delete lead straight to the next.
 */
@Composable
fun VideosScreen(
    state: VideosUiState,
    onMark: (MediaItem) -> Unit,
    onKeep: (MediaItem) -> Unit,
    onTakeBack: (Long) -> Unit,
    onCommit: () -> Unit,
    onClose: () -> Unit,
    insets: PaddingValues,
    modifier: Modifier = Modifier,
) {
    var watching by remember { mutableStateOf<MediaItem?>(null) }

    Box(modifier.fillMaxSize().background(PicSiftColors.Surface)) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = insets.calculateTopPadding(), bottom = insets.calculateBottomPadding()),
        ) {
            Box(Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm)) {
                RoundButton(PicSiftIcons.Back, "Back to all months", onClose)
            }
            LazyVerticalGrid(
                modifier = Modifier.weight(1f),
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = Spacing.md, end = Spacing.md, bottom = Spacing.lg),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                item(key = "headline", span = { GridItemSpan(maxLineSpan) }) { Headline(state) }
                items(state.videos, key = { it.id }) { item ->
                    val marked = item.id in state.marked
                    VideoTile(
                        item = item,
                        marked = marked,
                        onTap = { if (marked) onTakeBack(item.id) else onMark(item) },
                        onHold = { watching = item },
                    )
                }
            }
            AnimatedVisibility(
                visible = state.marked.isNotEmpty(),
                enter = expandVertically(Motion.quick()) + fadeIn(Motion.quick()),
                exit = shrinkVertically(Motion.quick()) + fadeOut(Motion.quick()),
            ) {
                CommitBar(state, onCommit)
            }
        }

        // Keeps the last video on screen while the view fades out.
        var shown by remember { mutableStateOf(watching) }
        if (watching != null) shown = watching
        AnimatedVisibility(
            visible = watching != null,
            enter = fadeIn(Motion.quick()) + scaleIn(Motion.quick(), initialScale = 0.92f),
            exit = fadeOut(Motion.exit()) + scaleOut(Motion.exit(), targetScale = 0.96f),
        ) {
            shown?.let { item ->
                Watching(
                    item = item,
                    left = state.videos.count { it.id !in state.marked },
                    onKeep = {
                        watching = state.nextAfter(item.id)
                        onKeep(item)
                    },
                    onDelete = {
                        watching = state.nextAfter(item.id)
                        onMark(item)
                    },
                    onTakeBack = { previous ->
                        watching = previous
                        onTakeBack(previous.id)
                    },
                    onClose = { watching = null },
                    insets = insets,
                )
            }
        }
    }
}

@Composable
private fun Headline(state: VideosUiState) {
    val result = state.lastResult
    Column(Modifier.padding(start = Spacing.sm, top = Spacing.md, bottom = 20.dp)) {
        Text(
            text = when {
                result != null && result.trashed > 0 -> "${formatBytes(result.bytes)} cleared."
                state.loading -> "Big videos"
                state.videos.isEmpty() -> "No videos left."
                else -> "${formatBytes(state.videos.sumOf { it.sizeBytes })} of video"
            },
            style = MaterialTheme.typography.displayLarge,
            color = PicSiftColors.Paper,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = when {
                state.error != null -> state.error
                result != null && result.trashed > 0 ->
                    "${result.trashed} moved to trash. Android keeps them for 30 days."
                state.loading -> ""
                state.videos.isEmpty() -> "You have been through all of them."
                else -> "Largest first. Tap what can go, hold one to watch it."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = PicSiftColors.OnSurfaceVariant,
        )
    }
}

@Composable
private fun VideoTile(item: MediaItem, marked: Boolean, onTap: () -> Unit, onHold: () -> Unit) {
    val haptics = rememberHaptics()
    val mark by animateFloatAsState(if (marked) 1f else 0f, Motion.quick(), label = "mark")
    val shape = RoundedCornerShape(Corner.small)
    Box(
        Modifier
            .aspectRatio(1f)
            .semantics { selected = marked }
            .pressable(
                onClick = {
                    haptics.tick()
                    onTap()
                },
                onClickLabel = if (marked) "Do not delete" else "Mark to delete",
                onLongClick = onHold,
                onLongClickLabel = "Watch it",
            )
            .clip(shape)
            .background(PicSiftColors.SurfaceContainer)
            .border(3.dp, PicSiftColors.Delete.copy(alpha = mark.coerceIn(0f, 1f)), shape),
    ) {
        AsyncImage(
            model = MediaScanner.uriFor(item).toString(),
            contentDescription = "Video",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 1f - 0.5f * mark },
        )
        Row(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(listOf(Color.Transparent, PicSiftColors.Surface.copy(alpha = 0.8f)))
                )
                .padding(start = 14.dp, end = 14.dp, top = Spacing.xl, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                formatBytes(item.sizeBytes),
                style = MaterialTheme.typography.titleMedium,
                color = PicSiftColors.Paper,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Text(
                formatDuration(item.durationMs),
                style = MaterialTheme.typography.labelLarge,
                color = PicSiftColors.Paper,
                maxLines = 1,
            )
        }
        if (mark > 0f) {
            IconBadge(
                PicSiftIcons.Trash,
                PicSiftColors.Delete,
                description = "To delete",
                size = 34.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
                    .graphicsLayer {
                        scaleX = mark
                        scaleY = mark
                    },
            )
        }
    }
}

@Composable
private fun CommitBar(state: VideosUiState, onCommit: () -> Unit) {
    val haptics = rememberHaptics()
    val going = state.toDelete
    Column(
        Modifier.padding(horizontal = Spacing.md, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MainButton(
            label = if (state.committing) {
                "Moving to trash"
            } else {
                "Move ${going.size} to trash  ·  ${formatBytes(going.sumOf { it.sizeBytes })}"
            },
            onClick = {
                haptics.confirm()
                onCommit()
            },
            icon = PicSiftIcons.Trash,
            enabled = !state.committing,
            color = PicSiftColors.Delete,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "Android asks once more, then keeps them for 30 days.",
            style = MaterialTheme.typography.labelMedium,
            color = PicSiftColors.OnSurfaceVariant,
        )
    }
}

/** One video at a time, down the list from the one that was opened. */
@Composable
private fun Watching(
    item: MediaItem,
    /** How many are still undecided, this one included. */
    left: Int,
    onKeep: () -> Unit,
    onDelete: () -> Unit,
    onTakeBack: (MediaItem) -> Unit,
    onClose: () -> Unit,
    insets: PaddingValues,
) {
    val haptics = rememberHaptics()
    val player = rememberSweepPlayer()
    var decided by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    BackHandler(onBack = onClose)

    Column(
        Modifier.fillMaxSize().background(PicSiftColors.Surface).padding(insets),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundButton(PicSiftIcons.Close, "Back to the list", onClose)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    formatBytes(item.sizeBytes),
                    style = MaterialTheme.typography.titleMedium,
                    color = PicSiftColors.Paper,
                )
                Text(
                    "$left to go",
                    style = MaterialTheme.typography.labelMedium,
                    color = PicSiftColors.OnSurfaceVariant,
                )
            }
            RoundButton(
                icon = PicSiftIcons.Undo,
                description = "Undo the last choice",
                onClick = {
                    onTakeBack(decided.last())
                    decided = decided.dropLast(1)
                },
                enabled = decided.isNotEmpty(),
            )
        }

        Box(Modifier.weight(1f).fillMaxWidth().padding(Spacing.md), contentAlignment = Alignment.Center) {
            // A new surface for each video, so the last frame of one never shows under the next.
            key(item.id) {
                var aspect by remember { mutableStateOf(item.aspectRatio) }
                VideoPreview(
                    item = item,
                    player = player,
                    onAspect = { aspect = it },
                    modifier = Modifier
                        .then(aspect?.let { Modifier.aspectRatio(it) } ?: Modifier.fillMaxSize())
                        .clip(RoundedCornerShape(Corner.card))
                        .background(PicSiftColors.SurfaceContainer),
                )
            }
        }

        Text(
            text = item.takenAt().orEmpty(),
            style = MaterialTheme.typography.labelMedium,
            color = PicSiftColors.OnSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Row(Modifier.padding(Spacing.md), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MainButton(
                label = "Delete",
                onClick = {
                    haptics.confirm()
                    decided = decided + item
                    onDelete()
                },
                icon = PicSiftIcons.Close,
                color = PicSiftColors.Delete,
                modifier = Modifier.weight(1f),
            )
            MainButton(
                label = "Keep",
                onClick = {
                    haptics.confirm()
                    decided = decided + item
                    onKeep()
                },
                icon = PicSiftIcons.Check,
                color = PicSiftColors.Keep,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
