package com.evernerve.picsift.feature.trash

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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.evernerve.picsift.core.designsystem.MainButton
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.PicSiftIcons
import com.evernerve.picsift.core.designsystem.QuietButton
import com.evernerve.picsift.core.designsystem.RoundButton
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.core.designsystem.itemCount
import com.evernerve.picsift.domain.TrashDays
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.feature.piles.CloserLook
import com.evernerve.picsift.feature.piles.MarkLook
import com.evernerve.picsift.feature.piles.MarkTile

@Composable
fun TrashScreen(
    state: TrashUiState,
    onToggle: (MediaItem) -> Unit,
    onMarkAll: () -> Unit,
    onBringBack: () -> Unit,
    onClose: () -> Unit,
    insets: PaddingValues,
) {
    var closer by remember { mutableStateOf<MediaItem?>(null) }
    val now = remember(state.items) { System.currentTimeMillis() }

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
                RoundButton(PicSiftIcons.Back, "Back", onClose)
                if (state.items.isNotEmpty()) {
                    val all = state.marked.size == state.items.size
                    QuietButton(if (all) "Clear marks" else "Mark all", onMarkAll, color = PicSiftColors.Paper)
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
                        Text("Trash", style = MaterialTheme.typography.displayLarge, color = PicSiftColors.Paper)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = when {
                                state.loading -> ""
                                state.items.isEmpty() -> "Android's trash is empty."
                                else -> "${itemCount(state.items.size)} in Android's trash, with the days left. " +
                                    "Tap what should come back."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = PicSiftColors.OnSurfaceVariant,
                        )
                    }
                }
                items(state.items, key = { it.id }) { item ->
                    MarkTile(
                        item = item,
                        marked = item.id in state.marked,
                        onTap = { onToggle(item) },
                        onHold = { closer = item },
                        onHoldLabel = "Closer look",
                        look = MarkLook.BringBack,
                        note = item.expiresSec?.let { TrashDays.label(it, now) },
                    )
                }
            }
            if (state.message != null) {
                Text(
                    state.message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = PicSiftColors.Paper,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.md, vertical = 12.dp),
                )
            }
            if (state.marked.isNotEmpty()) {
                MainButton(
                    "Bring back ${state.marked.size}",
                    onBringBack,
                    Modifier.fillMaxWidth().padding(horizontal = Spacing.md, vertical = 12.dp),
                    icon = PicSiftIcons.Undo,
                )
            }
        }
        CloserLook(closer, onClose = { closer = null }, insets = insets)
    }
}
