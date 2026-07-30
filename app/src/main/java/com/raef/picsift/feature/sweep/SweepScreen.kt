package com.raef.picsift.feature.sweep

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.ExoPlayer
import coil3.compose.AsyncImage
import com.raef.picsift.core.designsystem.PicSiftColors
import com.raef.picsift.core.designsystem.Spacing
import com.raef.picsift.data.MediaScanner
import com.raef.picsift.domain.SweepPhase
import com.raef.picsift.domain.SweepState
import com.raef.picsift.domain.model.Decision
import com.raef.picsift.domain.model.MediaItem
import com.raef.picsift.domain.model.MediaType
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun SweepScreen(
    month: YearMonth?,
    state: SweepState,
    onDecide: (MediaItem, Decision) -> Unit,
    onUndo: () -> Unit,
    onFocus: (MediaItem) -> Unit,
    onReview: () -> Unit,
    onClose: () -> Unit,
    strip: List<Bitmap>,
    notice: String?,
    onOpenTrim: (MediaItem) -> Unit,
    onCloseTrim: () -> Unit,
    onGrabFrame: (MediaItem, Long) -> Unit,
    onConfirmTrim: (TrimConfirmation) -> Unit,
    modifier: Modifier = Modifier,
) {
    var intent by remember { mutableStateOf(SwipeIntent()) }
    var trimming by remember { mutableStateOf(false) }
    val current = state.current
    val player = rememberSweepPlayer()

    // The sheet belongs to one specific video. If the card changes underneath it -- an undo, a
    // filmstrip jump -- the sheet must close rather than silently retarget to a different clip.
    LaunchedEffect(current?.id) {
        if (trimming) {
            trimming = false
            onCloseTrim()
        }
    }

    // Release the decoder as soon as the top card is not a video. Leaving a prepared player holding
    // a codec while the user swipes through a run of photos wastes a scarce hardware resource --
    // some devices allow only a handful of concurrent decoders.
    LaunchedEffect(current?.id, current?.type) {
        if (current == null || current.type != MediaType.VIDEO) {
            player.stop()
            player.clearMediaItems()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PicSiftColors.Surface),
    ) {
        TopBar(
            month = month,
            state = state,
            onUndo = onUndo,
            onClose = onClose,
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = Spacing.md, vertical = Spacing.sm),
            contentAlignment = Alignment.Center,
        ) {
            when {
                state.totalCount == 0 -> Text(
                    "This month is empty.",
                    style = MaterialTheme.typography.titleMedium,
                    color = PicSiftColors.OnSurfaceVariant,
                )

                current == null -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Month complete",
                        style = MaterialTheme.typography.headlineSmall,
                        color = PicSiftColors.Accent,
                    )
                    Spacer(Modifier.height(Spacing.sm))
                    Text(
                        text = "${state.markedForDeletion.size} marked for deletion · " +
                            formatBytes(state.markedForDeletion.sumOf { it.sizeBytes }) +
                            " reclaimable",
                        style = MaterialTheme.typography.bodyMedium,
                        color = PicSiftColors.OnSurfaceVariant,
                    )
                    Spacer(Modifier.height(Spacing.lg))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (state.markedForDeletion.isEmpty()) {
                                    PicSiftColors.SurfaceContainer
                                } else {
                                    PicSiftColors.Delete
                                }
                            )
                            .clickable(onClick = if (state.markedForDeletion.isEmpty()) onClose else onReview)
                            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                    ) {
                        Text(
                            text = if (state.markedForDeletion.isEmpty()) {
                                "Back to months"
                            } else {
                                "Review what gets deleted"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = if (state.markedForDeletion.isEmpty()) {
                                PicSiftColors.OnSurface
                            } else {
                                PicSiftColors.Surface
                            },
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Spacer(Modifier.height(Spacing.sm))
                    Text(
                        text = "Nothing has been deleted yet.",
                        style = MaterialTheme.typography.labelSmall,
                        color = PicSiftColors.OnSurfaceVariant,
                    )
                }

                else -> CardDeck(
                    state = state,
                    current = current,
                    player = player,
                    // The card must not be swipeable while the sheet is open. Deciding the card
                    // from underneath an editor that is targeting it is incoherent, and it would
                    // yank the sheet away mid-edit.
                    swipeEnabled = !trimming,
                    intent = intent,
                    onIntentChange = { intent = it },
                    onDecided = { decision ->
                        intent = SwipeIntent()
                        onDecide(current, decision)
                    },
                )
            }
        }

        if (state.phase == SweepPhase.SKIPS) {
            Text(
                text = "REVISITING ${state.skipped.size} SKIPPED",
                style = MaterialTheme.typography.labelSmall,
                color = PicSiftColors.Skip,
                modifier = Modifier.padding(horizontal = Spacing.md),
            )
            Spacer(Modifier.height(Spacing.xs))
        }

        if (trimming && current != null) {
            TrimSheet(
                item = current,
                player = player,
                strip = strip,
                onGrabFrame = { atMs -> onGrabFrame(current, atMs) },
                notice = notice,
                onConfirm = { confirmation ->
                    trimming = false
                    onCloseTrim()
                    onConfirmTrim(confirmation)
                },
                onDismiss = {
                    trimming = false
                    onCloseTrim()
                },
            )
        } else {
            if (notice != null) {
                Text(
                    text = notice,
                    style = MaterialTheme.typography.labelSmall,
                    color = PicSiftColors.Trim,
                    modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.xs),
                )
            }

            Filmstrip(
                state = state,
                current = current,
                onFocus = onFocus,
            )

            ActionBar(
                enabled = current != null,
                isVideo = current?.type == MediaType.VIDEO,
                activeIntent = intent.decision,
                onDecide = { decision -> current?.let { onDecide(it, decision) } },
                onTrim = {
                    current?.let {
                        trimming = true
                        onOpenTrim(it)
                    }
                },
            )
        }
    }
}

@Composable
private fun TopBar(
    month: YearMonth?,
    state: SweepState,
    onUndo: () -> Unit,
    onClose: () -> Unit,
) {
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
            Column(Modifier.weight(1f)) {
                Text(
                    text = month.label(),
                    style = MaterialTheme.typography.titleMedium,
                    color = PicSiftColors.OnSurface,
                )
                Text(
                    text = "${state.currentPosition} / ${state.totalCount} · " +
                        "${state.remaining} left",
                    style = MaterialTheme.typography.labelSmall,
                    color = PicSiftColors.OnSurfaceVariant,
                )
            }
            if (state.decidedCount > 0 || state.skipped.isNotEmpty()) {
                Text(
                    text = "UNDO",
                    style = MaterialTheme.typography.labelSmall,
                    color = PicSiftColors.Accent,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onUndo)
                        .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                )
            }
        }

        Spacer(Modifier.height(Spacing.sm))
        val animated by animateFloatAsState(
            targetValue = state.progress,
            animationSpec = spring(dampingRatio = 0.8f, stiffness = 300f),
            label = "sweepProgress",
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(PicSiftColors.SurfaceHigh),
        ) {
            if (animated > 0f) {
                Box(
                    Modifier
                        .fillMaxWidth(animated.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(2.dp))
                        .background(PicSiftColors.Accent),
                )
            }
        }
    }
}

@Composable
private fun CardDeck(
    state: SweepState,
    current: MediaItem,
    player: ExoPlayer,
    swipeEnabled: Boolean,
    intent: SwipeIntent,
    onIntentChange: (SwipeIntent) -> Unit,
    onDecided: (Decision) -> Unit,
) {
    // Three deep rather than two. The third barely peeks out from the stack, but rendering it
    // means Coil has already decoded it by the time it reaches the top, so promotion is a memory
    // cache hit instead of a fresh decode -- part of the stall between cards.
    val behind = state.upcoming(3)

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // Drawn back to front. Each card behind is smaller and lower, so the stack reads as depth
        // without any shadow work -- which on a true-black surface would be invisible anyway.
        behind.asReversed().forEachIndexed { index, item ->
            val depth = behind.size - index
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val scale = 1f - 0.06f * depth
                        scaleX = scale
                        scaleY = scale
                        translationY = 18f * depth
                    }
                    .clip(RoundedCornerShape(22.dp))
                    .background(PicSiftColors.SurfaceContainer)
                    // Only lightly dimmed. At 0.6 the next card read as "greyed out and not
                    // ready", which combined with the exit delay made the app feel unresponsive.
                    // The scale and offset already convey depth; the alpha was doing harm.
                    .alpha(if (depth == 1) 0.88f else 0.5f),
            ) {
                // Background cards never play. Only one card is being judged at a time, and a
                // second decoder for something the user cannot properly see is pure waste.
                MediaCardContent(item = item, showMeta = false, player = null)
            }
        }

        SwipeCard(
            key = current.id,
            enabled = swipeEnabled,
            onIntentChange = onIntentChange,
            onDecided = onDecided,
            modifier = Modifier.fillMaxSize(),
        ) {
            MediaCardContent(item = current, showMeta = true, player = player)
            DecisionWash(intent = intent)
        }
    }
}

/**
 * The drag feedback. A tint at the screen edge rather than over the photo, so the user is always
 * judging the actual image and never a coloured version of it.
 */
@Composable
private fun DecisionWash(intent: SwipeIntent) {
    val decision = intent.decision ?: return
    val color = when (decision) {
        Decision.KEEP -> PicSiftColors.Keep
        Decision.DELETE -> PicSiftColors.Delete
        Decision.SKIP -> PicSiftColors.Skip
    }
    val strength = (intent.fraction * 0.55f).coerceIn(0f, 0.55f)

    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = when (decision) {
                        Decision.KEEP -> listOf(Color.Transparent, color.copy(alpha = strength))
                        Decision.DELETE -> listOf(color.copy(alpha = strength), Color.Transparent)
                        Decision.SKIP -> listOf(color.copy(alpha = strength), Color.Transparent)
                    },
                )
            ),
    ) {
        Box(
            Modifier
                .align(
                    when (decision) {
                        Decision.KEEP -> Alignment.CenterEnd
                        Decision.DELETE -> Alignment.CenterStart
                        Decision.SKIP -> Alignment.TopCenter
                    }
                )
                .padding(Spacing.lg)
                .graphicsLayer {
                    val s = 0.6f + 0.4f * intent.fraction.coerceIn(0f, 1f)
                    scaleX = s
                    scaleY = s
                }
                .size(72.dp)
                .clip(CircleShape)
                .background(color.copy(alpha = 0.92f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = when (decision) {
                    Decision.KEEP -> "✓"
                    Decision.DELETE -> "✕"
                    Decision.SKIP -> "↑"
                },
                style = MaterialTheme.typography.headlineSmall,
                color = PicSiftColors.Surface,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/**
 * @param player non-null only for the card being judged. A null player means "render the still
 *   frame", which is what every background card wants.
 */
@Composable
private fun MediaCardContent(item: MediaItem, showMeta: Boolean, player: ExoPlayer?) {
    Box(Modifier.fillMaxSize().background(PicSiftColors.SurfaceHigh)) {
        if (item.type == MediaType.VIDEO && player != null) {
            VideoPreview(item = item, player = player, modifier = Modifier.fillMaxSize())
        } else {
            AsyncImage(
                model = MediaScanner.uriFor(item).toString(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (showMeta && item.type == MediaType.VIDEO) {
            // A still frame with no marking is indistinguishable from a photo, and the user needs
            // to know this is a video before deciding on it.
            Row(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(Spacing.sm)
                    .clip(RoundedCornerShape(8.dp))
                    .background(PicSiftColors.Surface.copy(alpha = 0.72f))
                    .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "▶ ${formatDuration(item.durationMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = PicSiftColors.Trim,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        if (showMeta) {
            Text(
                text = "${item.displayName}  ·  ${formatBytes(item.sizeBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = PicSiftColors.OnSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(Spacing.sm)
                    .clip(RoundedCornerShape(8.dp))
                    .background(PicSiftColors.Surface.copy(alpha = 0.72f))
                    .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
            )
        }
    }
}

/**
 * Previous and upcoming items.
 *
 * Tapping a previous thumbnail jumps back to it so its decision can be changed. That is the point
 * of the strip, and the main thing Sponge lacks — there, a swipe is instantly final.
 */
@Composable
private fun Filmstrip(
    state: SweepState,
    current: MediaItem?,
    onFocus: (MediaItem) -> Unit,
) {
    val history = state.history(8).asReversed()
    val upcoming = state.upcoming(6).filter { it.id != current?.id }
    val listState = rememberLazyListState()

    // Keep the current item centred as the deck advances, so the strip and the deck read as one
    // object rather than two lists that happen to be near each other.
    LaunchedEffect(current?.id, history.size) {
        val target = (history.size - 2).coerceAtLeast(0)
        listState.animateScrollToItem(target)
    }

    LazyRow(
        state = listState,
        modifier = Modifier
            .fillMaxWidth()
            .height(88.dp),
        contentPadding = PaddingValues(horizontal = Spacing.md),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(history, key = { "h${it.first.id}" }) { (item, decision) ->
            StripThumb(
                item = item,
                badge = decision,
                isCurrent = item.id == current?.id,
                onClick = { onFocus(item) },
            )
        }
        if (current != null) {
            item(key = "c${current.id}") {
                StripThumb(item = current, badge = null, isCurrent = true, onClick = null)
            }
        }
        items(upcoming, key = { "u${it.id}" }) { item ->
            // Dimmed so the eye is not pulled forward past the decision at hand.
            StripThumb(item = item, badge = null, isCurrent = false, onClick = null, dim = true)
        }
    }
}

@Composable
private fun StripThumb(
    item: MediaItem,
    badge: Decision?,
    isCurrent: Boolean,
    onClick: (() -> Unit)?,
    dim: Boolean = false,
) {
    val size = if (isCurrent) 68.dp else 56.dp
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(PicSiftColors.SurfaceContainer)
            .alpha(if (dim) 0.4f else 1f)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        AsyncImage(
            model = MediaScanner.uriFor(item).toString(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )

        TypeBadge(
            item = item,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 4.dp, bottom = if (isCurrent) 6.dp else 4.dp),
        )

        if (isCurrent) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .align(Alignment.BottomCenter)
                    .background(PicSiftColors.Accent),
            )
        }

        badge?.let {
            val (glyph, color) = when (it) {
                Decision.KEEP -> "✓" to PicSiftColors.Keep
                Decision.DELETE -> "✕" to PicSiftColors.Delete
                Decision.SKIP -> "↑" to PicSiftColors.Skip
            }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(color),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = glyph,
                    style = MaterialTheme.typography.labelSmall,
                    color = PicSiftColors.Surface,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/**
 * Marks each filmstrip thumbnail as photo or video, so you can see what is coming before it arrives.
 *
 * Deliberately asymmetric in weight. Video is the exceptional case and the one that changes how you
 * handle a card — it might need watching, or trimming — so it gets a filled violet chip. Photos are
 * the overwhelming majority, so their marker is a dim outline echoing the app icon's photo card. A
 * badge as loud as the video one on every single thumbnail would be noise, not information.
 */
@Composable
private fun TypeBadge(item: MediaItem, modifier: Modifier = Modifier) {
    if (item.type == MediaType.VIDEO) {
        Box(
            modifier
                .size(16.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(PicSiftColors.Trim),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "▶",
                style = MaterialTheme.typography.labelSmall,
                color = PicSiftColors.Surface,
                fontWeight = FontWeight.Bold,
            )
        }
    } else {
        Box(
            modifier
                .size(16.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(PicSiftColors.Surface.copy(alpha = 0.55f))
                .border(1.dp, PicSiftColors.OnSurfaceVariant.copy(alpha = 0.7f), RoundedCornerShape(5.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(PicSiftColors.OnSurfaceVariant),
            )
        }
    }
}

@Composable
private fun ActionBar(
    enabled: Boolean,
    isVideo: Boolean,
    activeIntent: Decision?,
    onDecide: (Decision) -> Unit,
    onTrim: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.md, vertical = Spacing.md),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ActionButton(
            glyph = "✕",
            color = PicSiftColors.Delete,
            active = activeIntent == Decision.DELETE,
            enabled = enabled,
            onClick = { onDecide(Decision.DELETE) },
            modifier = Modifier.weight(1f),
        )
        ActionButton(
            glyph = "↑",
            color = PicSiftColors.Skip,
            active = activeIntent == Decision.SKIP,
            enabled = enabled,
            onClick = { onDecide(Decision.SKIP) },
            modifier = Modifier.weight(1f),
        )
        if (isVideo) {
            ActionButton(
                glyph = "✂",
                color = PicSiftColors.Trim,
                active = false,
                enabled = enabled,
                onClick = onTrim,
                modifier = Modifier.weight(1f),
            )
        }
        ActionButton(
            glyph = "✓",
            color = PicSiftColors.Keep,
            active = activeIntent == Decision.KEEP,
            enabled = enabled,
            onClick = { onDecide(Decision.KEEP) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ActionButton(
    glyph: String,
    color: Color,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scale by animateFloatAsState(
        targetValue = if (active) 1.08f else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 500f),
        label = "actionScale",
    )
    Box(
        modifier
            .height(54.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(16.dp))
            .background(if (active) color.copy(alpha = 0.22f) else PicSiftColors.SurfaceContainer)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .alpha(if (enabled) 1f else 0.35f),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = glyph,
            style = MaterialTheme.typography.titleMedium,
            color = color,
            fontWeight = FontWeight.Bold,
        )
    }
}

private fun YearMonth?.label(): String {
    val ym = this ?: return "Undated"
    return "${ym.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${ym.year}"
}

private fun formatDuration(ms: Long?): String {
    if (ms == null || ms <= 0L) return "video"
    val totalSeconds = (ms / 1000.0).roundToInt()
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%d:%02d", minutes, seconds)
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000_000L -> String.format(Locale.US, "%.1f GB", bytes / 1_000_000_000.0)
    bytes >= 1_000_000L -> String.format(Locale.US, "%.0f MB", bytes / 1_000_000.0)
    bytes >= 1_000L -> String.format(Locale.US, "%.0f KB", bytes / 1_000.0)
    else -> "$bytes B"
}
