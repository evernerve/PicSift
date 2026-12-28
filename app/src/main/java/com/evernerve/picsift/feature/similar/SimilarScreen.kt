package com.evernerve.picsift.feature.similar

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.evernerve.picsift.core.designsystem.Corner
import com.evernerve.picsift.core.designsystem.MainButton
import com.evernerve.picsift.core.designsystem.Motion
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.PicSiftIcons
import com.evernerve.picsift.core.designsystem.ProgressTrack
import com.evernerve.picsift.core.designsystem.QuietButton
import com.evernerve.picsift.core.designsystem.RoundButton
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.core.designsystem.formatBytes
import com.evernerve.picsift.core.designsystem.pressable
import com.evernerve.picsift.core.designsystem.rememberHaptics
import com.evernerve.picsift.core.designsystem.takenAt
import com.evernerve.picsift.data.MediaScanner
import com.evernerve.picsift.data.repository.ScanProgress
import com.evernerve.picsift.domain.GroupChoice
import com.evernerve.picsift.domain.ShotGroup
import com.evernerve.picsift.domain.model.MediaItem

/** Every group of similar shots at a glance, to pick the one to sift. */
@Composable
fun SimilarScreen(
    /** Null until they have been read. */
    groups: List<GroupChoice>?,
    progress: ScanProgress,
    /** With the groups to go through: the one that was tapped, or all that are left. */
    onSift: (List<ShotGroup>) -> Unit,
    onKeepAll: (ShotGroup) -> Unit,
    onTakeBack: (ShotGroup) -> Unit,
    onReview: (List<MediaItem>) -> Unit,
    onClose: () -> Unit,
    /** Kept outside, so coming back from a group finds the list where it was. */
    listState: LazyListState,
    insets: PaddingValues,
) {
    val open = groups.orEmpty().filter { !it.done }.map { it.group }
    val going = groups.orEmpty().flatMap { it.toDelete }

    Column(
        Modifier
            .fillMaxSize()
            .background(PicSiftColors.Surface)
            .padding(top = insets.calculateTopPadding(), bottom = insets.calculateBottomPadding()),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Spacing.md, vertical = Spacing.sm),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            RoundButton(PicSiftIcons.Back, "Back to all months", onClose)
            // With groups left the button below goes on with those, so this is the way to the trash.
            if (going.isNotEmpty() && open.isNotEmpty()) {
                RoundButton(PicSiftIcons.Trash, "Review what is marked", { onReview(going) }, tint = PicSiftColors.Delete)
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = Spacing.md, end = Spacing.md, bottom = Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "headline") { Headline(groups, open, going, progress) }
            items(groups.orEmpty(), key = { it.group.best.id }) { choice ->
                GroupCard(
                    choice = choice,
                    onOpen = { onSift(listOf(choice.group)) },
                    onKeepAll = { onKeepAll(choice.group) },
                    onTakeBack = { onTakeBack(choice.group) },
                )
            }
        }
        val button = Modifier.fillMaxWidth().padding(horizontal = Spacing.md, vertical = 12.dp)
        if (open.size > 1) {
            MainButton("Sift all ${open.size}", { onSift(open) }, button)
        } else if (open.isEmpty() && going.isNotEmpty()) {
            MainButton("Review and delete", { onReview(going) }, button)
        }
    }
}

@Composable
private fun Headline(
    groups: List<GroupChoice>?,
    open: List<ShotGroup>,
    going: List<MediaItem>,
    progress: ScanProgress,
) {
    Column(Modifier.padding(start = Spacing.sm, top = Spacing.md, bottom = Spacing.sm)) {
        Text(
            text = when {
                groups == null -> "Similar shots"
                open.isEmpty() -> "All sorted."
                open.size == 1 -> "1 group"
                else -> "${open.size} groups"
            },
            style = MaterialTheme.typography.displayLarge,
            color = PicSiftColors.Paper,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = when {
                going.isNotEmpty() -> "${going.size} to delete, ${formatBytes(going.sumOf { it.sizeBytes })}. Nothing has left yet."
                open.isNotEmpty() -> "Tap the one you want to sift."
                else -> ""
            },
            style = MaterialTheme.typography.bodyMedium,
            color = PicSiftColors.OnSurfaceVariant,
        )
        if (progress.running) {
            Spacer(Modifier.height(Spacing.md))
            ProgressTrack(progress.done.toFloat() / progress.total, height = 3.dp)
            Spacer(Modifier.height(Spacing.sm))
            Text(
                "Still looking: ${progress.done} of ${progress.total} seen.",
                style = MaterialTheme.typography.labelMedium,
                color = PicSiftColors.OnSurfaceVariant,
            )
        }
    }
}

@Composable
private fun GroupCard(
    choice: GroupChoice,
    onOpen: () -> Unit,
    onKeepAll: () -> Unit,
    onTakeBack: () -> Unit,
) {
    val haptics = rememberHaptics()
    val group = choice.group
    val shade by animateFloatAsState(if (choice.done) 0.35f else 1f, Motion.quick(), label = "shade")
    Column(
        Modifier
            .pressable(
                onClick = onOpen,
                enabled = !choice.done,
                pressedScale = 0.98f,
                onClickLabel = "Sift this group",
            )
            .fillMaxWidth()
            .clip(RoundedCornerShape(Corner.card))
            .background(PicSiftColors.SurfaceContainer)
            .padding(12.dp),
    ) {
        Shots(group.photos, Modifier.graphicsLayer { alpha = shade })
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = when {
                        !choice.done -> "${group.photos.size} shots"
                        choice.toDelete.isEmpty() && choice.kept == 2 -> "Both stay"
                        choice.toDelete.isEmpty() -> "All ${choice.kept} stay"
                        else -> "${choice.kept} kept, ${choice.toDelete.size} to delete"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = PicSiftColors.Paper,
                    maxLines = 1,
                )
                Text(
                    text = listOfNotNull(
                        "Up to ${formatBytes(group.bin.sumOf { it.sizeBytes })}".takeIf { !choice.done },
                        group.best.takenAt(),
                    ).joinToString("  ·  "),
                    style = MaterialTheme.typography.labelMedium,
                    color = PicSiftColors.OnSurfaceVariant,
                    maxLines = 1,
                )
            }
            QuietButton(
                label = if (choice.done) "Undo" else "Keep all",
                onClick = {
                    haptics.tick()
                    if (choice.done) onTakeBack() else onKeepAll()
                },
                color = PicSiftColors.Paper,
            )
        }
    }
}

/** The best shot large, and up to four of the others beside it. */
@Composable
private fun Shots(photos: List<MediaItem>, modifier: Modifier) {
    val others = photos.drop(1)
    val gap = Arrangement.spacedBy(6.dp)
    Row(modifier.fillMaxWidth().height(168.dp), horizontalArrangement = gap) {
        Shot(photos.first(), Modifier.weight(1f))
        val columns = if (others.size > 2) others.take(4).chunked(2) else listOf(others)
        Row(Modifier.weight(1f), horizontalArrangement = gap) {
            columns.forEachIndexed { index, column ->
                Column(Modifier.weight(1f), verticalArrangement = gap) {
                    column.forEach { item ->
                        val isLast = index == columns.lastIndex && item == column.last()
                        Shot(item, Modifier.weight(1f), more = if (isLast) others.size - 4 else 0)
                    }
                }
            }
        }
    }
}

@Composable
private fun Shot(item: MediaItem, modifier: Modifier, /** How many there was no room for. */ more: Int = 0) {
    Box(
        modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .clip(RoundedCornerShape(Corner.small))
            .background(PicSiftColors.SurfaceHigh),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = MediaScanner.uriFor(item).toString(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (more > 0) {
            Box(Modifier.fillMaxSize().background(PicSiftColors.Surface.copy(alpha = 0.6f)), Alignment.Center) {
                Text("+$more", style = MaterialTheme.typography.titleMedium, color = PicSiftColors.Paper)
            }
        }
    }
}
