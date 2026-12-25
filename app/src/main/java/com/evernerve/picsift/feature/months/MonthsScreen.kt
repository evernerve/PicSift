package com.evernerve.picsift.feature.months

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.evernerve.picsift.core.designsystem.Motion
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.PrivacyBrightness
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.data.MediaScanner
import com.evernerve.picsift.domain.model.MediaFilter
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.domain.model.MonthSort
import kotlinx.coroutines.delay
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun MonthsScreen(
    state: MonthsUiState,
    onToggleCompleted: () -> Unit,
    onRefresh: () -> Unit,
    onSetFilter: (MediaFilter) -> Unit,
    onCycleSort: () -> Unit,
    onTogglePrivacy: () -> Unit,
    onOpenMonth: (MonthCard) -> Unit,
    /**
     * Hoisted so the scroll position survives opening a month.
     *
     * Held by the caller rather than remembered here: this composable leaves the composition
     * entirely while you are sweeping, which would destroy any state it owned. Scrolling back to
     * find your place every single time is the kind of small tax that makes an app tiring.
     */
    gridState: LazyGridState,
    /** False once the tiles have staggered in, so returning from a month does not replay it. */
    animateEntry: Boolean,
    onEntryAnimated: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PrivacyBrightness(enabled = state.privacy)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PicSiftColors.Surface),
    ) {
        Header(
            state = state,
            onToggleCompleted = onToggleCompleted,
            onRefresh = onRefresh,
            onSetFilter = onSetFilter,
            onCycleSort = onCycleSort,
            onTogglePrivacy = onTogglePrivacy,
        )

        // Retire the entry animation once it has had time to play, so it happens on the first look
        // at the grid and never again while navigating in and out of months.
        if (animateEntry && state.visibleCards.isNotEmpty()) {
            LaunchedEffect(Unit) {
                delay(Motion.STAGGER_MAX_MS + 400L)
                onEntryAnimated()
            }
        }

        when {
            state.error != null -> Notice("Scan failed", state.error, PicSiftColors.Delete)

            // A skeleton rather than a spinner. It shows the shape of what is coming, so the screen
            // does not visibly jump from "message" to "grid", and on a large library the wait reads
            // as the app filling in rather than the app thinking.
            state.loading && state.cards.isEmpty() -> LoadingSkeleton(Modifier.weight(1f))

            state.cards.isEmpty() -> Notice(
                "Nothing here",
                if (state.filter == MediaFilter.ALL) {
                    "No photos or videos found."
                } else {
                    "No ${state.filter.label.lowercase()} in your gallery."
                },
            )

            state.visibleCards.isEmpty() -> Notice(
                "Every month is done",
                "Turn completed months back on to revisit them.",
                PicSiftColors.Accent,
            )

            else -> LazyVerticalGrid(
                state = gridState,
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
                itemsIndexed(state.visibleCards, key = { _, card -> card.key }) { index, card ->
                    MonthTile(
                        card = card,
                        privacy = state.privacy,
                        index = index,
                        animateEntry = animateEntry,
                        onClick = { onOpenMonth(card) },
                    )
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
    onSetFilter: (MediaFilter) -> Unit,
    onCycleSort: () -> Unit,
    onTogglePrivacy: () -> Unit,
) {
    Column(Modifier.padding(horizontal = Spacing.md)) {
        Spacer(Modifier.height(Spacing.lg))

        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "PicSift",
                    style = MaterialTheme.typography.displaySmall,
                    color = PicSiftColors.OnSurface,
                )
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RollingNumber(state.totalItems)
                    Text(
                        text = " items · ${formatBytes(state.totalBytes)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = PicSiftColors.OnSurfaceVariant,
                    )
                }
            }
            IconPill(
                glyph = if (state.privacy) "◑" else "◯",
                tint = if (state.privacy) PicSiftColors.Accent else PicSiftColors.OnSurfaceVariant,
                onClick = onTogglePrivacy,
            )
        }

        Spacer(Modifier.height(Spacing.md))

        // Progress and reclaimable space, the two numbers worth glancing at.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "${(state.overallProgress * 100).roundToInt()}%",
                style = MaterialTheme.typography.headlineSmall,
                color = PicSiftColors.Accent,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "  reviewed  ·  ${state.completedCount}/${state.cards.size} months",
                style = MaterialTheme.typography.labelSmall,
                color = PicSiftColors.OnSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            if (state.reclaimableBytes > 0) {
                Text(
                    text = "${formatBytes(state.reclaimableBytes)} pending",
                    style = MaterialTheme.typography.labelSmall,
                    color = PicSiftColors.Delete,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Spacer(Modifier.height(Spacing.sm))
        ProgressTrack(state.overallProgress)
        Spacer(Modifier.height(Spacing.md))

        // Filter is a segmented control, not a menu: three options that change what the whole screen
        // means deserve to be visible rather than hidden behind a tap.
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            MediaFilter.entries.forEach { filter ->
                FilterChip(
                    label = filter.label,
                    selected = state.filter == filter,
                    modifier = Modifier.weight(1f),
                    onClick = { onSetFilter(filter) },
                )
            }
        }

        Spacer(Modifier.height(Spacing.xs))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            TextPill(
                label = when (state.sort) {
                    MonthSort.NEWEST -> "↓ Recent"
                    MonthSort.LARGEST -> "↓ Largest"
                },
                onClick = onCycleSort,
                modifier = Modifier.weight(1f),
            )
            TextPill(
                label = if (state.showCompleted) "Hide done" else "Show done",
                onClick = onToggleCompleted,
                modifier = Modifier.weight(1f),
            )
            TextPill(
                label = if (state.loading) "Scanning…" else "Rescan",
                onClick = onRefresh,
                enabled = !state.loading,
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(Modifier.height(Spacing.md))
    }
}

/**
 * A month tile.
 *
 * Staggered in on first appearance: each tile rises and fades a beat after the one before it, so the
 * grid assembles rather than snapping into place. The delay is capped, because past a quarter of a
 * second the last tile just feels late.
 */
@Composable
private fun MonthTile(
    card: MonthCard,
    privacy: Boolean,
    index: Int,
    animateEntry: Boolean,
    onClick: () -> Unit,
) {
    // Starts already shown when the entry animation is over, so tiles do not replay their arrival
    // every time you come back from sweeping a month.
    var shown by remember(card.key) { mutableStateOf(!animateEntry) }
    LaunchedEffect(card.key) {
        if (shown) return@LaunchedEffect
        delay((index * Motion.STAGGER_STEP_MS).coerceAtMost(Motion.STAGGER_MAX_MS).toLong())
        shown = true
    }

    val appear by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = Motion.arrive(),
        label = "tileAppear",
    )

    // Colour carries state: an untouched month is neutral, one in progress leans mint, one holding
    // condemned items leans rose. You can read the grid's status without reading any of the text.
    val accent = when {
        card.pendingDelete > 0 -> PicSiftColors.Delete
        card.isComplete -> PicSiftColors.Accent
        card.isStarted -> PicSiftColors.Accent
        else -> PicSiftColors.Outline
    }
    val borderColor by animateColorAsState(
        targetValue = accent.copy(alpha = if (card.isStarted || card.isComplete) 0.55f else 0.35f),
        animationSpec = Motion.quick(),
        label = "tileBorder",
    )

    Column(
        modifier = Modifier
            .graphicsLayer {
                alpha = appear
                translationY = (1f - appear) * 40f
                scaleX = 0.94f + 0.06f * appear
                scaleY = 0.94f + 0.06f * appear
            }
            .clip(RoundedCornerShape(22.dp))
            .background(PicSiftColors.SurfaceContainer)
            .border(1.dp, borderColor, RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .alpha(if (card.isComplete) 0.62f else 1f),
    ) {
        Box {
            PreviewCollage(
                previews = card.previews,
                privacy = privacy,
                modifier = Modifier.fillMaxWidth().aspectRatio(1.25f),
            )
            // A scrim under the label so text stays legible over any photo.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, PicSiftColors.SurfaceContainer)
                        )
                    ),
            )
            if (card.isComplete) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(Spacing.sm)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(PicSiftColors.Accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "✓",
                        style = MaterialTheme.typography.labelSmall,
                        color = PicSiftColors.Surface,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        Column(Modifier.padding(start = Spacing.md, end = Spacing.md, bottom = Spacing.md)) {
            Text(
                text = card.label(),
                style = MaterialTheme.typography.titleMedium,
                color = PicSiftColors.OnSurface,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "${card.totalCount} · ${formatBytes(card.totalBytes)}" +
                    if (card.videoCount > 0) "  ·  ${card.videoCount}▶" else "",
                style = MaterialTheme.typography.labelSmall,
                color = PicSiftColors.OnSurfaceVariant,
            )

            Spacer(Modifier.height(Spacing.sm))
            ProgressTrack(
                progress = card.progress,
                fill = if (card.isUndated) PicSiftColors.Skip else PicSiftColors.Accent,
                height = 4.dp,
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = when {
                    card.pendingDelete > 0 -> "${card.pendingDelete} to delete"
                    card.isComplete -> "Done"
                    card.decided == 0 -> "Not started"
                    else -> "${card.remaining} left"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (card.pendingDelete > 0) PicSiftColors.Delete else PicSiftColors.OnSurfaceVariant,
                fontWeight = if (card.pendingDelete > 0) FontWeight.Bold else FontWeight.Normal,
            )
        }
    }
}

/**
 * Placeholder tiles that breathe while the gallery is read.
 *
 * Deliberately the same shape and spacing as the real grid, so when the data lands nothing moves —
 * the placeholders simply become content. A centred spinner would give no sense of what is loading
 * and would make the arrival feel like a jump cut.
 */
@Composable
private fun LoadingSkeleton(modifier: Modifier = Modifier) {
    val pulse = rememberInfiniteTransition(label = "skeleton")
    val alpha by pulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.7f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "skeletonAlpha",
    )

    Column(
        modifier = modifier.padding(horizontal = Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        repeat(3) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                repeat(2) {
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(22.dp))
                            .background(PicSiftColors.SurfaceContainer.copy(alpha = alpha)),
                    ) {
                        Box(Modifier.fillMaxWidth().aspectRatio(1.25f))
                        Box(
                            Modifier
                                .padding(Spacing.md)
                                .fillMaxWidth(0.6f)
                                .height(12.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(PicSiftColors.SurfaceHigh),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewCollage(previews: List<MediaItem>, privacy: Boolean, modifier: Modifier = Modifier) {
    Row(modifier.background(PicSiftColors.SurfaceHigh)) {
        if (previews.isEmpty()) return@Row
        Thumb(previews.first(), privacy, Modifier.weight(2f).fillMaxHeight())
        val rest = previews.drop(1)
        if (rest.isNotEmpty()) {
            Spacer(Modifier.width(2.dp))
            Column(Modifier.weight(1f).fillMaxHeight()) {
                rest.forEachIndexed { index, item ->
                    if (index > 0) Spacer(Modifier.height(2.dp))
                    Thumb(item, privacy, Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun Thumb(item: MediaItem, privacy: Boolean, modifier: Modifier = Modifier) {
    AsyncImage(
        model = MediaScanner.uriFor(item).toString(),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .background(PicSiftColors.SurfaceHigh)
            // Thumbnails stay visible in privacy mode; at 8% brightness they are shapes, not
            // pictures, and hiding them entirely would leave nothing to navigate by.
            .alpha(if (privacy) 0.75f else 1f),
    )
}

@Composable
private fun ProgressTrack(
    progress: Float,
    fill: Color = PicSiftColors.Accent,
    height: Dp = 6.dp,
) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = Motion.settle(),
        label = "progressTrack",
    )
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(PicSiftColors.SurfaceHigh),
    ) {
        if (animated > 0f) {
            Box(
                Modifier
                    .fillMaxWidth(animated)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(height / 2))
                    .background(
                        Brush.horizontalGradient(listOf(fill.copy(alpha = 0.6f), fill))
                    ),
            )
        }
    }
}

/** A number that counts up rather than appearing, so a finished scan feels like an arrival. */
@Composable
private fun RollingNumber(value: Int) {
    val animated by animateFloatAsState(
        targetValue = value.toFloat(),
        animationSpec = Motion.settle(),
        label = "rolling",
    )
    Text(
        text = animated.roundToInt().toString(),
        style = MaterialTheme.typography.bodyMedium,
        color = PicSiftColors.OnSurface,
        fontWeight = FontWeight.Bold,
    )
}

@Composable
private fun FilterChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) PicSiftColors.Accent else PicSiftColors.SurfaceContainer,
        animationSpec = Motion.quick(),
        label = "chipBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) PicSiftColors.Surface else PicSiftColors.OnSurfaceVariant,
        animationSpec = Motion.quick(),
        label = "chipFg",
    )
    val scale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.97f,
        animationSpec = Motion.arrive(),
        label = "chipScale",
    )

    Box(
        modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun TextPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(PicSiftColors.SurfaceContainer)
            .alpha(if (enabled) 1f else 0.45f)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = PicSiftColors.OnSurfaceVariant,
        )
    }
}

@Composable
private fun IconPill(glyph: String, tint: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(PicSiftColors.SurfaceContainer)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, style = MaterialTheme.typography.titleMedium, color = tint)
    }
}

@Composable
private fun Notice(title: String, body: String, color: Color = PicSiftColors.OnSurface) {
    Column(Modifier.padding(horizontal = Spacing.md)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = color)
        Spacer(Modifier.height(Spacing.xs))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = PicSiftColors.OnSurfaceVariant)
    }
}

private fun MonthCard.label(): String {
    val ym = month ?: return "Undated"
    return "${ym.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())} ${ym.year}"
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000_000L -> String.format(Locale.US, "%.1f GB", bytes / 1_000_000_000.0)
    bytes >= 1_000_000L -> String.format(Locale.US, "%.0f MB", bytes / 1_000_000.0)
    bytes >= 1_000L -> String.format(Locale.US, "%.0f KB", bytes / 1_000.0)
    else -> "$bytes B"
}
