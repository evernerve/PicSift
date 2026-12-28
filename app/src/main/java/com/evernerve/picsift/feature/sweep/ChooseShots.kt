package com.evernerve.picsift.feature.sweep

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.evernerve.picsift.core.designsystem.MainButton
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.PicSiftIcons
import com.evernerve.picsift.core.designsystem.QuietButton
import com.evernerve.picsift.core.designsystem.RoundButton
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.core.designsystem.formatBytes
import com.evernerve.picsift.core.designsystem.rememberHaptics
import com.evernerve.picsift.domain.ShotGroup
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.feature.piles.CloserLook
import com.evernerve.picsift.feature.piles.MarkTile

/** Every shot of a group side by side. Starts from the suggestion, and a tap changes it. */
@Composable
fun ChooseShots(
    group: ShotGroup,
    onDone: (keep: Set<Long>) -> Unit,
    onClose: () -> Unit,
    insets: PaddingValues,
) {
    val haptics = rememberHaptics()
    var keep by remember(group) { mutableStateOf(group.keep.map { it.id }.toSet()) }
    var closer by remember { mutableStateOf<MediaItem?>(null) }
    val bin = group.photos.filter { it.id !in keep }
    BackHandler(onBack = onClose)

    Box(Modifier.fillMaxSize().background(PicSiftColors.Surface)) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = insets.calculateTopPadding(), bottom = insets.calculateBottomPadding()),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Spacing.md, vertical = Spacing.sm),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundButton(PicSiftIcons.Back, "Back to the group", onClose)
                if (bin.isNotEmpty()) {
                    QuietButton(
                        "Select all to keep",
                        { keep = group.photos.map { it.id }.toSet() },
                        color = PicSiftColors.Paper,
                    )
                }
            }
            LazyVerticalGrid(
                modifier = Modifier.weight(1f),
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = Spacing.md, end = Spacing.md, bottom = Spacing.lg),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                item(key = "headline", span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.padding(start = Spacing.sm, top = Spacing.md, bottom = 20.dp)) {
                        Text(
                            "Keep ${keep.size} of ${group.photos.size}",
                            style = MaterialTheme.typography.displayLarge,
                            color = PicSiftColors.Paper,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Tap to keep or bin. Hold one for a closer look.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = PicSiftColors.OnSurfaceVariant,
                        )
                    }
                }
                items(group.photos, key = { it.id }) { item ->
                    MarkTile(
                        item = item,
                        marked = item.id !in keep,
                        onTap = { keep = if (item.id in keep) keep - item.id else keep + item.id },
                        onHold = { closer = item },
                        onHoldLabel = "Closer look",
                        showKept = true,
                    )
                }
            }
            MainButton(
                label = when {
                    bin.isEmpty() -> "Keep all ${keep.size}"
                    keep.isEmpty() -> "Bin all ${bin.size}  ·  ${formatBytes(bin.sumOf { it.sizeBytes })}"
                    else -> "Keep ${keep.size}, bin ${bin.size}  ·  ${formatBytes(bin.sumOf { it.sizeBytes })}"
                },
                onClick = {
                    haptics.confirm()
                    onDone(keep)
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.md, vertical = 12.dp),
            )
        }
        CloserLook(closer, onClose = { closer = null }, insets = insets)
    }
}
