package com.evernerve.picsift.feature.summary

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.data.MediaScanner
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.domain.model.MediaType
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun SummaryScreen(
    month: YearMonth?,
    state: SummaryUiState,
    onRescue: (MediaItem) -> Unit,
    onCommit: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PicSiftColors.Surface),
    ) {
        Header(month = month, state = state, onClose = onClose)

        when {
            state.error != null -> Notice(
                title = "Something went wrong",
                body = state.error,
                color = PicSiftColors.Delete,
            )

            state.isEmpty && state.lastResult != null -> Notice(
                title = "Moved to trash",
                body = buildString {
                    append("${state.lastResult.trashed} items are now in your system trash, ")
                    append("recoverable there for 30 days.")
                    if (state.lastResult.partial) {
                        append(" ${state.lastResult.keptBack} were kept back.")
                    }
                },
                color = PicSiftColors.Accent,
            )

            state.isEmpty -> Notice(
                title = "Nothing marked for deletion",
                body = "Sweep this month and anything you swipe left will collect here for review.",
            )

            else -> {
                LazyVerticalGrid(
                    modifier = Modifier.weight(1f),
                    columns = GridCells.Adaptive(minSize = 104.dp),
                    contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(state.condemned, key = { it.id }) { item ->
                        CondemnedTile(item = item, onRescue = { onRescue(item) })
                    }
                }

                CommitBar(state = state, onCommit = onCommit)
            }
        }
    }
}

@Composable
private fun Header(month: YearMonth?, state: SummaryUiState, onClose: () -> Unit) {
    Column(Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "✕",
                style = MaterialTheme.typography.titleMedium,
                color = PicSiftColors.OnSurfaceVariant,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onClose)
                    .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
            )
            Spacer(Modifier.width(Spacing.sm))
            Column {
                Text(
                    text = month.label(),
                    style = MaterialTheme.typography.titleMedium,
                    color = PicSiftColors.OnSurface,
                )
                Text(
                    text = "REVIEW BEFORE DELETING",
                    style = MaterialTheme.typography.labelSmall,
                    color = PicSiftColors.Delete,
                )
            }
        }

        if (!state.isEmpty) {
            Spacer(Modifier.height(Spacing.md))
            Text(
                text = "${state.condemned.size} items · ${formatBytes(state.totalBytes)}",
                style = MaterialTheme.typography.displaySmall,
                color = PicSiftColors.OnSurface,
            )
            Text(
                text = "Tap any item to keep it instead.",
                style = MaterialTheme.typography.bodyMedium,
                color = PicSiftColors.OnSurfaceVariant,
            )
            Spacer(Modifier.height(Spacing.sm))
        }
    }
}

/**
 * A condemned item. Tapping rescues it, which is the whole reason this screen exists: a swipe made
 * at speed gets one unhurried second look before anything is irreversible.
 */
@Composable
private fun CondemnedTile(item: MediaItem, onRescue: () -> Unit) {
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(12.dp))
            .background(PicSiftColors.SurfaceContainer)
            .clickable(onClick = onRescue),
    ) {
        AsyncImage(
            model = MediaScanner.uriFor(item).toString(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().alpha(0.55f),
        )

        // A rose wash, so the pile reads as condemned at a glance rather than looking like an album.
        Box(
            Modifier
                .fillMaxSize()
                .background(PicSiftColors.Delete.copy(alpha = 0.22f)),
        )

        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(5.dp)
                .size(20.dp)
                .clip(CircleShape)
                .background(PicSiftColors.Delete),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "✕",
                style = MaterialTheme.typography.labelSmall,
                color = PicSiftColors.Surface,
                fontWeight = FontWeight.Bold,
            )
        }

        if (item.type == MediaType.VIDEO) {
            Text(
                text = "▶",
                style = MaterialTheme.typography.labelSmall,
                color = PicSiftColors.Trim,
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
            )
        }

        Text(
            text = formatBytes(item.sizeBytes),
            style = MaterialTheme.typography.labelSmall,
            color = PicSiftColors.OnSurface,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(4.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(PicSiftColors.Surface.copy(alpha = 0.7f))
                .padding(horizontal = 5.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun CommitBar(state: SummaryUiState, onCommit: () -> Unit) {
    Column(Modifier.padding(Spacing.md)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(PicSiftColors.Delete)
                .then(if (state.committing) Modifier else Modifier.clickable(onClick = onCommit))
                .alpha(if (state.committing) 0.5f else 1f),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (state.committing) {
                    "Moving…"
                } else {
                    "Move ${state.condemned.size} items to Trash"
                },
                style = MaterialTheme.typography.titleMedium,
                color = PicSiftColors.Surface,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(Spacing.xs))
        Text(
            // Said plainly, because the difference between this and a permanent delete is the
            // single most reassuring fact about the app.
            text = "Goes to Android's trash, recoverable for 30 days. " +
                "You'll get one system confirmation.",
            style = MaterialTheme.typography.labelSmall,
            color = PicSiftColors.OnSurfaceVariant,
        )
    }
}

@Composable
private fun Notice(title: String, body: String, color: Color = PicSiftColors.OnSurface) {
    Column(Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = color)
        Spacer(Modifier.height(Spacing.xs))
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = PicSiftColors.OnSurfaceVariant,
        )
    }
}

private fun YearMonth?.label(): String {
    val ym = this ?: return "Undated"
    return "${ym.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${ym.year}"
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000_000L -> String.format(Locale.US, "%.1f GB", bytes / 1_000_000_000.0)
    bytes >= 1_000_000L -> String.format(Locale.US, "%.0f MB", bytes / 1_000_000.0)
    bytes >= 1_000L -> String.format(Locale.US, "%.0f KB", bytes / 1_000.0)
    else -> "$bytes B"
}
