package com.evernerve.picsift.feature.videos

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.evernerve.picsift.core.designsystem.Corner
import com.evernerve.picsift.core.designsystem.MainButton
import com.evernerve.picsift.core.designsystem.Motion
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.PicSiftIcons
import com.evernerve.picsift.core.designsystem.RoundButton
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.core.designsystem.formatBytes
import com.evernerve.picsift.core.designsystem.rememberHaptics
import com.evernerve.picsift.core.designsystem.takenAt
import com.evernerve.picsift.domain.ShrinkOption
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.feature.piles.CommitBar
import com.evernerve.picsift.feature.piles.MarkTile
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
    onLeaveLeftovers: () -> Unit,
    onShrink: (MediaItem, ShrinkOption) -> Unit,
    onClose: () -> Unit,
    insets: PaddingValues,
    modifier: Modifier = Modifier,
) {
    var watching by remember { mutableStateOf<MediaItem?>(null) }
    var shrinking by remember { mutableStateOf<MediaItem?>(null) }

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
                    MarkTile(
                        item = item,
                        marked = marked,
                        onTap = { if (marked) onTakeBack(item.id) else onMark(item) },
                        onHold = { watching = item },
                        onHoldLabel = "Watch it",
                    )
                }
            }
            AnimatedVisibility(
                visible = state.marked.isNotEmpty(),
                enter = expandVertically(Motion.quick()) + fadeIn(Motion.quick()),
                exit = shrinkVertically(Motion.quick()) + fadeOut(Motion.quick()),
            ) {
                CommitBar(state.toDelete, state.committing, onCommit, state.lastResult, onLeaveLeftovers, state.error)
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
                    onShrink = { shrinking = item }.takeIf {
                        item.id !in state.shrinking && state.shrinkOptions(item).isNotEmpty()
                    },
                    onClose = { watching = null },
                    insets = insets,
                )
            }
        }
        shrinking?.let { item ->
            ShrinkScreen(
                item = item,
                options = state.shrinkOptions(item),
                onShrink = { option ->
                    shrinking = null
                    watching = null
                    onShrink(item, option)
                },
                onClose = { shrinking = null },
                insets = insets,
            )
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
                state.shrinking.isNotEmpty() ->
                    if (state.shrinking.size == 1) "Making a smaller copy. You can leave, it carries on."
                    else "Making ${state.shrinking.size} smaller copies. You can leave, it carries on."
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

/** One video at a time, down the list from the one that was opened. */
@Composable
private fun Watching(
    item: MediaItem,
    /** How many are still undecided, this one included. */
    left: Int,
    onKeep: () -> Unit,
    onDelete: () -> Unit,
    onTakeBack: (MediaItem) -> Unit,
    /** Null when a copy would not be much smaller. */
    onShrink: (() -> Unit)?,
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
            if (onShrink != null) {
                RoundButton(PicSiftIcons.Shrink, "Keep a smaller copy", onShrink, size = 56.dp, tint = PicSiftColors.Trim)
            }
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
