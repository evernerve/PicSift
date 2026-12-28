package com.evernerve.picsift.feature.months

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.evernerve.picsift.core.designsystem.AmbientLight
import com.evernerve.picsift.core.designsystem.Corner
import com.evernerve.picsift.core.designsystem.IconBadge
import com.evernerve.picsift.core.designsystem.Motion
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.PicSiftIcons
import com.evernerve.picsift.core.designsystem.PrivacyButton
import com.evernerve.picsift.core.designsystem.ProgressTrack
import com.evernerve.picsift.core.designsystem.RoundButton
import com.evernerve.picsift.core.designsystem.SegmentedControl
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.core.designsystem.formatBytes
import com.evernerve.picsift.core.designsystem.itemCount
import com.evernerve.picsift.core.designsystem.monthAndYear
import com.evernerve.picsift.core.designsystem.monthName
import com.evernerve.picsift.core.designsystem.pressable
import com.evernerve.picsift.data.MediaScanner
import com.evernerve.picsift.domain.model.MediaFilter
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.domain.model.MonthSort
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * The home screen: one large card for the month to do next, then every other month.
 *
 * The large card is the answer to "where do I start", which a grid of equal tiles leaves to the
 * user. Everything adjustable apart from the media filter lives in one sheet, so nothing stands
 * between opening the app and the first photo.
 */
@Composable
fun MonthsScreen(
    state: MonthsUiState,
    onOpenOptions: () -> Unit,
    onSetFilter: (MediaFilter) -> Unit,
    onTogglePrivacy: () -> Unit,
    onOpenMonth: (MonthCard) -> Unit,
    onOpenVideos: () -> Unit,
    onOpenDaily: () -> Unit,
    onOpenSimilar: () -> Unit,
    onOpenPiles: () -> Unit,
    onOpenSearch: () -> Unit,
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
    insets: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val nextUp = state.nextUp
    val others = state.visibleCards.filterNot { it.key == nextUp?.key }

    // Retire the entry animation once it has had time to play, so it happens on the first look
    // at the grid and never again while navigating in and out of months.
    if (animateEntry && state.visibleCards.isNotEmpty()) {
        LaunchedEffect(Unit) {
            delay(Motion.STAGGER_MAX_MS + 400L)
            onEntryAnimated()
        }
    }

    Box(modifier.fillMaxSize().background(PicSiftColors.Surface)) {
        AmbientLight(
            item = nextUp?.cover,
            strength = if (state.privacy) 0.2f else 0.5f,
            modifier = Modifier
                .fillMaxWidth()
                .height(460.dp)
                // Moves away with the content, so it stays the light of the card it belongs to.
                .graphicsLayer {
                    alpha = if (gridState.firstVisibleItemIndex > 0) 0f
                    else 1f - (gridState.firstVisibleItemScrollOffset / 900f).coerceIn(0f, 1f)
                },
        )

        LazyVerticalGrid(
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(
                start = Spacing.md,
                end = Spacing.md,
                top = insets.calculateTopPadding() + Spacing.md,
                bottom = insets.calculateBottomPadding() + Spacing.xl,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            wide("header") {
                Header(state, onOpenSearch, onOpenOptions, onSetFilter, onTogglePrivacy)
            }

            when {
                state.error != null -> wide("notice") {
                    Notice("The scan did not work", state.error)
                }

                // A skeleton rather than a spinner. It shows the shape of what is coming, so the
                // screen does not visibly jump from "message" to "grid", and on a large library the
                // wait reads as the app filling in rather than the app thinking.
                state.loading && state.cards.isEmpty() -> wide("skeleton") { LoadingSkeleton() }

                state.cards.isEmpty() -> wide("notice") {
                    Notice(
                        "Nothing here yet",
                        if (state.filter == MediaFilter.ALL) {
                            "There are no photos or videos on this phone."
                        } else {
                            "There are no ${state.filter.label.lowercase()} on this phone."
                        },
                    )
                }

                else -> {
                    if (nextUp != null) {
                        wide("next") {
                            Arriving(index = 0, animate = animateEntry) {
                                NextUpCard(nextUp, state.privacy, onClick = { onOpenMonth(nextUp) })
                            }
                        }
                    } else {
                        wide("done") { AllDone(state) }
                    }
                    state.insights?.let { insights ->
                        wide("insights") {
                            Arriving(index = 1, animate = animateEntry) {
                                Insights(insights, state.privacy, onOpenSimilar, onOpenPiles)
                            }
                        }
                    }
                    if (state.daily != null || state.videos != null) {
                        wide("shortcuts") {
                            Arriving(index = 1, animate = animateEntry) {
                                Shortcuts(state, onOpenDaily, onOpenVideos)
                            }
                        }
                    }

                    // Years only help when there is more than one, and only in date order.
                    val years = others.map { it.month?.year }.distinct()
                    if (state.sort == MonthSort.NEWEST && years.size > 1) {
                        years.forEach { year ->
                            wide("year-$year") { YearLabel(year?.toString() ?: "Undated") }
                            tiles(others.filter { it.month?.year == year }, state, animateEntry, onOpenMonth)
                        }
                    } else {
                        tiles(others, state, animateEntry, onOpenMonth)
                    }
                }
            }
        }
    }
}

private fun LazyGridScope.wide(key: String, content: @Composable () -> Unit) {
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }
}

private fun LazyGridScope.tiles(
    cards: List<MonthCard>,
    state: MonthsUiState,
    animateEntry: Boolean,
    onOpenMonth: (MonthCard) -> Unit,
) {
    itemsIndexed(cards, key = { _, card -> card.key }) { index, card ->
        Arriving(index = index + 1, animate = animateEntry) {
            MonthTile(
                card = card,
                // In date order the year label already says the year. By size, months from
                // different years sit side by side.
                label = if (state.sort == MonthSort.LARGEST) card.month.monthAndYear() else card.month.monthName(),
                privacy = state.privacy,
                onClick = { onOpenMonth(card) },
            )
        }
    }
}

@Composable
private fun Header(
    state: MonthsUiState,
    onOpenSearch: () -> Unit,
    onOpenOptions: () -> Unit,
    onSetFilter: (MediaFilter) -> Unit,
    onTogglePrivacy: () -> Unit,
) {
    Column(Modifier.padding(bottom = Spacing.sm)) {
        Row(
            Modifier.padding(start = Spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("PicSift", style = MaterialTheme.typography.displaySmall, color = PicSiftColors.Paper)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = when {
                        state.loading && state.cards.isEmpty() -> "Looking through your gallery"
                        state.completedCount == 0 -> "${itemCount(state.totalItems)}, ${formatBytes(state.totalBytes)}"
                        else -> "${(state.overallProgress * 100).roundToInt()}% sifted, " +
                            "${state.completedCount} of ${state.cards.size} months done"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = PicSiftColors.OnSurfaceVariant,
                )
            }
            RoundButton(PicSiftIcons.Search, "Search", onOpenSearch)
            PrivacyButton(state.privacy, onTogglePrivacy)
            RoundButton(PicSiftIcons.Tune, "View options", onOpenOptions)
        }

        Spacer(Modifier.height(Spacing.md))

        // Always visible, not in the sheet: these three change what the whole screen means.
        SegmentedControl(
            options = MediaFilter.entries.map { it.label },
            selectedIndex = state.filter.ordinal,
            onSelect = { onSetFilter(MediaFilter.entries[it]) },
        )
    }
}

/** The month to do next, large enough to be the only thing worth tapping. */
@Composable
private fun NextUpCard(card: MonthCard, privacy: Boolean, onClick: () -> Unit) {
    PhotoPanel(card.cover, privacy, onClick, Modifier.fillMaxWidth().aspectRatio(0.98f), Corner.sheet) {
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(22.dp),
        ) {
            Text(
                text = card.month.monthName(),
                style = MaterialTheme.typography.displayLarge,
                color = PicSiftColors.Paper,
                maxLines = 1,
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = when {
                        card.isComplete -> "${card.pendingDelete} to delete  ·  ${formatBytes(card.pendingDeleteBytes)}"
                        card.isStarted -> "${card.remaining} of ${card.totalCount} left"
                        else -> "${itemCount(card.totalCount)}  ·  ${formatBytes(card.totalBytes)}"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = PicSiftColors.Paper.copy(alpha = 0.78f),
                    modifier = Modifier.weight(1f),
                )
                Row(
                    Modifier
                        .height(44.dp)
                        .clip(CircleShape)
                        .background(PicSiftColors.Paper)
                        .padding(start = 18.dp, end = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = when {
                            card.isComplete -> "Review"
                            card.isStarted -> "Continue"
                            else -> "Start"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = PicSiftColors.Ink,
                    )
                    Icon(
                        PicSiftIcons.ArrowRight,
                        contentDescription = null,
                        tint = PicSiftColors.Ink,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (card.isStarted && !card.isComplete) {
                Spacer(Modifier.height(Spacing.md))
                ProgressTrack(card.progress)
            }
        }
    }
}

/** What the app has found by itself: shots of the same thing, and the easy wins. */
@Composable
private fun Insights(
    insights: InsightCards,
    privacy: Boolean,
    onOpenSimilar: () -> Unit,
    onOpenPiles: () -> Unit,
) {
    val progress = insights.progress
    val looking = if (progress.running) "Looking, ${progress.done * 100 / progress.total}%" else null
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Shortcut(
            icon = PicSiftIcons.Images,
            iconColor = PicSiftColors.Paper,
            title = "Similar shots",
            line = when {
                insights.groups > 0 ->
                    "${insights.groups} ${if (insights.groups == 1) "group" else "groups"}  ·  ${formatBytes(insights.groupBytes)}"
                else -> looking ?: "None left"
            },
            cover = insights.groupCover,
            privacy = privacy,
            onClick = { if (insights.groups > 0) onOpenSimilar() },
            modifier = Modifier.weight(1f),
        )
        Shortcut(
            icon = PicSiftIcons.Collage,
            iconColor = PicSiftColors.Paper,
            title = "Quick piles",
            line = if (insights.pileItems > 0) {
                "${insights.pileItems}  ·  ${formatBytes(insights.pileBytes)}"
            } else {
                looking ?: "All clear"
            },
            cover = insights.pileCover,
            privacy = privacy,
            onClick = onOpenPiles,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Two other ways in: a few for today, and the videos that take up the most space. */
@Composable
private fun Shortcuts(state: MonthsUiState, onOpenDaily: () -> Unit, onOpenVideos: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        state.daily?.let { daily ->
            Shortcut(
                icon = if (daily.done) PicSiftIcons.Check else PicSiftIcons.Sparkles,
                iconColor = if (daily.done) PicSiftColors.Keep else PicSiftColors.Paper,
                title = if (daily.done) "Done today" else "Today's ${daily.count}",
                line = when {
                    daily.streak >= 2 -> "${daily.streak} days in a row"
                    daily.done -> "See you tomorrow"
                    else -> daily.month.monthAndYear()
                },
                cover = daily.cover,
                privacy = state.privacy,
                onClick = onOpenDaily,
                modifier = Modifier.weight(1f),
            )
        }
        state.videos?.let { videos ->
            Shortcut(
                icon = PicSiftIcons.Film,
                iconColor = PicSiftColors.Paper,
                title = "Big videos",
                line = "${videos.count}  ·  ${formatBytes(videos.bytes)}",
                cover = videos.cover,
                privacy = state.privacy,
                onClick = onOpenVideos,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun Shortcut(
    icon: ImageVector,
    iconColor: Color,
    title: String,
    line: String,
    cover: MediaItem?,
    privacy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    PhotoPanel(cover, privacy, onClick, modifier.height(132.dp), Corner.card, photoAlpha = 0.6f) {
        IconBadge(icon, iconColor, description = null, size = 32.dp, modifier = Modifier.padding(14.dp))
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
                color = PicSiftColors.Paper,
                maxLines = 1,
            )
            Text(
                line,
                style = MaterialTheme.typography.labelMedium,
                color = PicSiftColors.Paper.copy(alpha = 0.78f),
                maxLines = 1,
            )
        }
    }
}

/** Every month that is not the next one. The photo is the tile; the text sits on it. */
@Composable
private fun MonthTile(card: MonthCard, label: String, privacy: Boolean, onClick: () -> Unit) {
    PhotoPanel(
        cover = card.cover,
        privacy = privacy,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().aspectRatio(0.86f),
        corner = Corner.card,
        // Finished months step back, so the ones still to do stand out without a legend.
        photoAlpha = if (card.isComplete && card.pendingDelete == 0) 0.45f else 1f,
    ) {
        when {
            card.pendingDelete > 0 -> Row(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
                    .height(28.dp)
                    .clip(CircleShape)
                    .background(PicSiftColors.Delete)
                    .padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    PicSiftIcons.Trash,
                    contentDescription = "To delete",
                    tint = PicSiftColors.Ink,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    card.pendingDelete.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    color = PicSiftColors.Ink,
                )
            }

            card.isComplete -> IconBadge(
                PicSiftIcons.Check,
                PicSiftColors.Keep,
                description = "Done",
                size = 28.dp,
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
            )
        }

        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(16.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.headlineSmall,
                color = PicSiftColors.Paper,
                maxLines = 1,
            )
            Text(
                text = if (card.isStarted && !card.isComplete) {
                    "${card.remaining} of ${card.totalCount} left"
                } else {
                    "${itemCount(card.totalCount)}  ·  ${formatBytes(card.totalBytes)}"
                },
                style = MaterialTheme.typography.labelMedium,
                color = PicSiftColors.Paper.copy(alpha = 0.72f),
                maxLines = 1,
            )
            if (card.isStarted && !card.isComplete) {
                Spacer(Modifier.height(10.dp))
                ProgressTrack(card.progress, height = 3.dp)
            }
        }
    }
}

/** A photo that is also a button, with a scrim at the foot so text on it stays readable. */
@Composable
private fun PhotoPanel(
    cover: MediaItem?,
    privacy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    corner: Dp,
    photoAlpha: Float = 1f,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier
            .pressable(onClick = onClick, pressedScale = 0.97f)
            .clip(RoundedCornerShape(corner))
            .background(PicSiftColors.SurfaceContainer),
    ) {
        AsyncImage(
            model = cover?.let { MediaScanner.uriFor(it).toString() },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                // Thumbnails stay visible in privacy mode; at 8% brightness they are shapes, not
                // pictures, and hiding them entirely would leave nothing to navigate by.
                .graphicsLayer { alpha = photoAlpha * if (privacy) 0.75f else 1f },
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.35f to Color.Transparent,
                        0.68f to PicSiftColors.Surface.copy(alpha = 0.5f),
                        1f to PicSiftColors.Surface.copy(alpha = 0.86f),
                    )
                ),
        )
        content()
    }
}

/**
 * Rises and fades in, a beat after the one before it, so the grid assembles rather than snapping
 * into place. The delay is capped: past a quarter of a second the last tile just feels late.
 */
@Composable
private fun Arriving(index: Int, animate: Boolean, content: @Composable () -> Unit) {
    var shown by remember { mutableStateOf(!animate) }
    LaunchedEffect(Unit) {
        if (shown) return@LaunchedEffect
        delay((index * Motion.STAGGER_STEP_MS).coerceAtMost(Motion.STAGGER_MAX_MS).toLong())
        shown = true
    }
    val appear by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = Motion.arrive(),
        label = "arrive",
    )
    Box(
        Modifier.graphicsLayer {
            alpha = appear.coerceIn(0f, 1f)
            translationY = (1f - appear) * 48f
        }
    ) { content() }
}

@Composable
private fun YearLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmall,
        color = PicSiftColors.Paper,
        modifier = Modifier.padding(start = Spacing.xs, top = Spacing.md, bottom = Spacing.xs),
    )
}

@Composable
private fun AllDone(state: MonthsUiState) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Corner.sheet))
            .background(PicSiftColors.SurfaceContainer)
            .padding(Spacing.lg),
    ) {
        IconBadge(PicSiftIcons.Check, PicSiftColors.Keep, description = null, size = 44.dp)
        Spacer(Modifier.height(Spacing.lg))
        Text("All sifted.", style = MaterialTheme.typography.displayLarge, color = PicSiftColors.Paper)
        Spacer(Modifier.height(Spacing.xs))
        Text(
            text = if (state.showCompleted) {
                "Every month is done. Open one to look through it again."
            } else {
                "Every month is done. Finished months are hidden, you can show them in the view options."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = PicSiftColors.OnSurfaceVariant,
        )
    }
}

/**
 * Placeholder tiles that breathe while the gallery is read.
 *
 * Deliberately the same shape and spacing as the real grid, so when the data lands nothing moves —
 * the placeholders simply become content.
 */
@Composable
private fun LoadingSkeleton() {
    val pulse = rememberInfiniteTransition(label = "skeleton")
    val alpha by pulse.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "skeletonAlpha",
    )
    Column(
        Modifier.graphicsLayer { this.alpha = alpha },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.98f)
                .clip(RoundedCornerShape(Corner.sheet))
                .background(PicSiftColors.SurfaceContainer),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(2) {
                Box(
                    Modifier
                        .weight(1f)
                        .aspectRatio(0.86f)
                        .clip(RoundedCornerShape(Corner.card))
                        .background(PicSiftColors.SurfaceContainer),
                )
            }
        }
    }
}

@Composable
private fun Notice(title: String, body: String) {
    Column(Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.lg)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = PicSiftColors.Paper)
        Spacer(Modifier.height(Spacing.xs))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = PicSiftColors.OnSurfaceVariant)
    }
}
