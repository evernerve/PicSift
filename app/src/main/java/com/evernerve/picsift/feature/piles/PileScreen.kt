package com.evernerve.picsift.feature.piles

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import com.evernerve.picsift.core.designsystem.Motion
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.PicSiftIcons
import com.evernerve.picsift.core.designsystem.QuietButton
import com.evernerve.picsift.core.designsystem.RoundButton
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.core.designsystem.formatBytes
import com.evernerve.picsift.core.designsystem.itemCount
import com.evernerve.picsift.domain.model.MediaItem

/** Everything in one pile. A tap marks what can go, and one button clears it. */
@Composable
fun PileScreen(
    title: String,
    line: String,
    state: PileUiState,
    onMark: (MediaItem) -> Unit,
    onMarkAll: (List<MediaItem>) -> Unit,
    onTakeBack: (List<MediaItem>) -> Unit,
    onCommit: () -> Unit,
    onLeaveLeftovers: () -> Unit,
    onClose: () -> Unit,
    insets: PaddingValues,
    modifier: Modifier = Modifier,
    /** The way on once everything has been dealt with, or null where the back button is enough. */
    doneLabel: String? = null,
) {
    var closer by remember { mutableStateOf<MediaItem?>(null) }

    Box(modifier.fillMaxSize().background(PicSiftColors.Surface)) {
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
                RoundButton(PicSiftIcons.Back, "Back", onClose)
                if (state.items.isNotEmpty() && !state.committing) {
                    val open = state.items.filter { it.id !in state.marked }
                    if (open.isEmpty()) {
                        QuietButton("Clear marks", { onTakeBack(state.items) }, color = PicSiftColors.Paper)
                    } else {
                        QuietButton("Mark all", { onMarkAll(open) }, color = PicSiftColors.Paper)
                    }
                }
            }
            LazyVerticalGrid(
                modifier = Modifier.weight(1f),
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = Spacing.md, end = Spacing.md, bottom = Spacing.lg),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                item(key = "headline", span = { GridItemSpan(maxLineSpan) }) { Headline(title, line, state) }
                items(state.items, key = { it.id }) { item ->
                    val marked = item.id in state.marked
                    MarkTile(
                        item = item,
                        marked = marked,
                        onTap = { if (marked) onTakeBack(listOf(item)) else onMark(item) },
                        onHold = { closer = item },
                        onHoldLabel = "Closer look",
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
        if (doneLabel != null && !state.loading && !state.committing && state.marked.isEmpty()) {
            MainButton(
                doneLabel,
                onClose,
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = insets.calculateBottomPadding())
                    .padding(horizontal = Spacing.md, vertical = 12.dp),
            )
        }
        CloserLook(closer, onClose = { closer = null }, insets = insets)
    }
}

@Composable
private fun Headline(title: String, line: String, state: PileUiState) {
    val result = state.lastResult?.takeIf { it.trashed > 0 }
    Column(Modifier.padding(start = Spacing.sm, top = Spacing.md, bottom = 20.dp)) {
        Text(
            text = if (result != null) "${formatBytes(result.bytes)} cleared." else title,
            style = MaterialTheme.typography.displayLarge,
            color = PicSiftColors.Paper,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = when {
                state.error != null -> state.error
                result != null -> "${itemCount(result.trashed)} moved to trash. Android keeps them for 30 days."
                state.loading -> ""
                state.items.isEmpty() -> "Nothing here."
                else -> "$line Tap what can go, hold one for a closer look."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = PicSiftColors.OnSurfaceVariant,
        )
    }
}
