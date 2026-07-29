package com.raef.picsift.feature.months

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.raef.picsift.core.designsystem.PicSiftColors
import com.raef.picsift.core.designsystem.Spacing
import com.raef.picsift.core.permission.MediaAccess
import com.raef.picsift.data.MediaScanner
import com.raef.picsift.domain.model.MediaItem
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun MonthsScreen(
    access: MediaAccess,
    state: MonthsUiState,
    onRequestPermission: () -> Unit,
    onToggleCompleted: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PicSiftColors.Surface),
    ) {
        if (access != MediaAccess.Full) {
            AccessGate(
                access = access,
                onRequestPermission = onRequestPermission,
                modifier = Modifier.padding(Spacing.md),
            )
            return@Column
        }

        Header(state = state, onToggleCompleted = onToggleCompleted, onRefresh = onRefresh)

        when {
            state.error != null -> Message(
                title = "Scan failed",
                body = state.error,
                titleColor = PicSiftColors.Delete,
            )

            state.loading && state.cards.isEmpty() -> Message(
                title = "Reading your gallery…",
                body = "This is a single pass over MediaStore and normally takes a moment.",
            )

            state.cards.isEmpty() -> Message(
                title = "No photos or videos found",
                body = "Either the gallery is empty, or MediaStore has not indexed it yet.",
            )

            state.visibleCards.isEmpty() -> Message(
                title = "Every month is done",
                body = "Nothing left to sift. Turn completed months back on to revisit them.",
                titleColor = PicSiftColors.Accent,
            )

            else -> LazyVerticalGrid(
                // Explicit weight rather than relying on how Column happens to propagate its
                // remaining height to a lazy child.
                modifier = Modifier.weight(1f),
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(
                    start = Spacing.md,
                    end = Spacing.md,
                    bottom = Spacing.xl,
                ),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                items(state.visibleCards, key = { it.key }) { card ->
                    // Not clickable yet, on purpose: the sweep screen is the next build, and an
                    // inert tap target reads as a bug rather than as "coming soon".
                    MonthTile(card = card)
                }
            }
        }
    }
}

@Composable
private fun Header(
    state: MonthsUiState,
    onToggleCompleted: () -> Unit,
    onRefresh: () -> Unit,
) {
    Column(Modifier.padding(horizontal = Spacing.md)) {
        Spacer(Modifier.height(Spacing.lg))
        Text(
            text = "PicSift",
            style = MaterialTheme.typography.displaySmall,
            color = PicSiftColors.OnSurface,
        )
        Text(
            text = "${state.totalItems} items · ${formatBytes(state.totalBytes)} · " +
                "${state.cards.size} months",
            style = MaterialTheme.typography.bodyMedium,
            color = PicSiftColors.OnSurfaceVariant,
        )

        Spacer(Modifier.height(Spacing.md))
        ProgressBar(
            progress = state.overallProgress,
            track = PicSiftColors.SurfaceHigh,
            fill = PicSiftColors.Accent,
            height = 6.dp,
        )
        Spacer(Modifier.height(Spacing.sm))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "${(state.overallProgress * 100).toInt()}% reviewed",
                style = MaterialTheme.typography.labelSmall,
                color = PicSiftColors.Accent,
            )
            if (state.reclaimableBytes > 0) {
                Text(
                    text = "  ·  ${formatBytes(state.reclaimableBytes)} pending deletion",
                    style = MaterialTheme.typography.labelSmall,
                    color = PicSiftColors.Delete,
                )
            }
        }

        Spacer(Modifier.height(Spacing.md))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            SmallButton(
                label = if (state.showCompleted) "Hide completed" else "Show completed",
                onClick = onToggleCompleted,
            )
            SmallButton(
                label = if (state.loading) "Scanning…" else "Rescan",
                onClick = onRefresh,
                enabled = !state.loading,
            )
        }
        Spacer(Modifier.height(Spacing.md))
    }
}

@Composable
private fun MonthTile(card: MonthCard) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(PicSiftColors.SurfaceContainer)
            // A finished month stays visible but recedes, so the eye lands on what is left
            // to do. Removing it outright would hide the sense of progress.
            .alpha(if (card.isComplete) 0.55f else 1f),
    ) {
        PreviewCollage(
            previews = card.previews,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.35f),
        )

        Column(Modifier.padding(Spacing.md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = card.label(),
                    style = MaterialTheme.typography.titleMedium,
                    color = PicSiftColors.OnSurface,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (card.isComplete) {
                    Text(
                        text = "  ✓",
                        style = MaterialTheme.typography.titleMedium,
                        color = PicSiftColors.Accent,
                    )
                }
            }

            Spacer(Modifier.height(2.dp))
            Text(
                text = "${card.totalCount} items · ${formatBytes(card.totalBytes)}",
                style = MaterialTheme.typography.bodyMedium,
                color = PicSiftColors.OnSurfaceVariant,
            )

            Spacer(Modifier.height(Spacing.sm))
            ProgressBar(
                progress = card.progress,
                track = PicSiftColors.SurfaceHigh,
                fill = if (card.isUndated) PicSiftColors.Skip else PicSiftColors.Accent,
                height = 4.dp,
            )
            Spacer(Modifier.height(Spacing.xs))
            Text(
                text = when {
                    card.isComplete && card.pendingDelete > 0 ->
                        "${card.pendingDelete} to delete"
                    card.isComplete -> "Done"
                    card.decided == 0 -> "Not started"
                    else -> "${card.remaining} left"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (card.pendingDelete > 0) PicSiftColors.Delete
                else PicSiftColors.OnSurfaceVariant,
            )
        }
    }
}

/**
 * One large preview plus up to three stacked slivers. Videos render a decoded frame rather
 * than a placeholder, which is what coil-video's VideoFrameDecoder buys us.
 */
@Composable
private fun PreviewCollage(previews: List<MediaItem>, modifier: Modifier = Modifier) {
    Row(modifier.background(PicSiftColors.SurfaceHigh)) {
        if (previews.isEmpty()) return@Row

        Thumb(previews.first(), Modifier.weight(2f).fillMaxHeight())

        val rest = previews.drop(1)
        if (rest.isNotEmpty()) {
            Spacer(Modifier.width(2.dp))
            Column(Modifier.weight(1f).fillMaxHeight()) {
                rest.forEachIndexed { index, item ->
                    if (index > 0) Spacer(Modifier.height(2.dp))
                    Thumb(item, Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun Thumb(item: MediaItem, modifier: Modifier = Modifier) {
    AsyncImage(
        // Passed as a string rather than an android.net.Uri: Coil resolves a content:// string
        // through the same fetcher, and it keeps this composable free of platform types.
        model = MediaScanner.uriFor(item).toString(),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.background(PicSiftColors.SurfaceHigh),
    )
}

@Composable
private fun ProgressBar(progress: Float, track: Color, fill: Color, height: Dp) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(track),
    ) {
        val clamped = progress.coerceIn(0f, 1f)
        if (clamped > 0f) {
            Box(
                Modifier
                    .fillMaxWidth(clamped)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(height / 2))
                    .background(fill),
            )
        }
    }
}

@Composable
private fun SmallButton(label: String, onClick: () -> Unit, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = PicSiftColors.SurfaceHigh,
            contentColor = PicSiftColors.Accent,
            disabledContainerColor = PicSiftColors.SurfaceContainer,
            disabledContentColor = PicSiftColors.OnSurfaceVariant,
        ),
        contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.sm),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun AccessGate(
    access: MediaAccess,
    onRequestPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val partial = access == MediaAccess.Partial
    Column(modifier) {
        Spacer(Modifier.height(Spacing.xl))
        Text("PicSift", style = MaterialTheme.typography.displaySmall, color = PicSiftColors.OnSurface)
        Spacer(Modifier.height(Spacing.lg))
        Text(
            text = if (partial) "Only part of your gallery is visible"
            else "PicSift needs to read your gallery",
            style = MaterialTheme.typography.headlineSmall,
            color = PicSiftColors.OnSurface,
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            text = if (partial) {
                "You granted access to a hand-picked selection, so every month count would " +
                    "be incomplete and misleading. PicSift needs the whole library to tell " +
                    "you what a month actually holds."
            } else {
                "Photos and videos are read on-device only. This app has no network " +
                    "permission at all, so nothing can leave your phone."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = PicSiftColors.OnSurfaceVariant,
        )
        Spacer(Modifier.height(Spacing.lg))
        Button(
            onClick = onRequestPermission,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (partial) PicSiftColors.Skip else PicSiftColors.Accent,
                contentColor = PicSiftColors.Surface,
            ),
        ) {
            Text(
                text = if (partial) "Grant full access" else "Grant access",
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun Message(title: String, body: String, titleColor: Color = PicSiftColors.OnSurface) {
    Column(Modifier.padding(horizontal = Spacing.md)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = titleColor)
        Spacer(Modifier.height(Spacing.xs))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = PicSiftColors.OnSurfaceVariant)
    }
}

private fun MonthCard.label(): String {
    val ym = month ?: return "Undated"
    return "${ym.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${ym.year}"
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000_000L -> String.format(Locale.US, "%.1f GB", bytes / 1_000_000_000.0)
    bytes >= 1_000_000L -> String.format(Locale.US, "%.0f MB", bytes / 1_000_000.0)
    bytes >= 1_000L -> String.format(Locale.US, "%.0f KB", bytes / 1_000.0)
    else -> "$bytes B"
}
