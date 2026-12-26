package com.evernerve.picsift.feature.sweep

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.ExoPlayer
import coil3.compose.AsyncImage
import com.evernerve.picsift.core.designsystem.Motion
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.PrivacyBrightness
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.data.MediaScanner
import com.evernerve.picsift.domain.SweepPhase
import com.evernerve.picsift.domain.SweepState
import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.EditKind
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.domain.model.MediaType
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun SweepScreen(
    month: YearMonth?,
    state: SweepState,
    privacy: Boolean,
    onDecide: (MediaItem, Decision) -> Unit,
    onUndo: () -> Unit,
    onFocus: (MediaItem) -> Unit,
    onReview: () -> Unit,
    onClose: () -> Unit,
    onTogglePrivacy: () -> Unit,
    onResetMonth: () -> Unit,
    strip: List<Bitmap>,
    notice: String?,
    onOpenTrim: (MediaItem) -> Unit,
    onCloseTrim: () -> Unit,
    onGrabFrame: (MediaItem, Long) -> Unit,
    onConfirmTrim: (TrimConfirmation) -> Unit,
    collage: List<MediaItem>,
    onToggleCollage: (MediaItem) -> Unit,
    onBuildCollage: () -> Unit,
    onClearCollage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var intent by remember { mutableStateOf(SwipeIntent()) }
    var trimming by remember { mutableStateOf(false) }
    val current = state.current
    val player = rememberSweepPlayer()

    PrivacyBrightness(enabled = privacy)

    // Release the decoder as soon as the top card is not a video: some devices allow only a handful
    // of concurrent hardware decoders, and holding one through a run of photos wastes a scarce one.
    LaunchedEffect(current?.id, current?.type) {
        if (current == null || current.type != MediaType.VIDEO) {
            player.stop()
            player.clearMediaItems()
        }
    }

    // The sheet belongs to one specific video. If the card changes underneath it, close rather than
    // silently retarget to a different clip.
    LaunchedEffect(current?.id) {
        if (trimming) {
            trimming = false
            onCloseTrim()
        }
    }

    // Back closes the sheet first, not the whole month.
    BackHandler(enabled = trimming) {
        trimming = false
        onCloseTrim()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PicSiftColors.Surface),
    ) {
        TopBar(
            month = month,
            state = state,
            privacy = privacy,
            onTogglePrivacy = onTogglePrivacy,
            onClose = onClose,
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            when {
                state.totalCount == 0 -> Message("This month is empty.", PicSiftColors.OnSurfaceVariant)

                current == null -> MonthComplete(
                    state = state,
                    onReview = onReview,
                    onClose = onClose,
                    onResetMonth = onResetMonth,
                )

                else -> {
                    CardDeck(
                        state = state,
                        current = current,
                        player = player,
                        swipeEnabled = !trimming,
                        privacy = privacy,
                        intent = intent,
                        onIntentChange = { intent = it },
                        onDecided = { decision ->
                            intent = SwipeIntent()
                            onDecide(current, decision)
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            // Room at the bottom for the orbs to overlap into, so the card can be
                            // taller than it was when a solid button bar sat beneath it.
                            .padding(start = Spacing.md, end = Spacing.md, bottom = 40.dp),
                    )

                    // Orbs float over the card's lower edge rather than below it.
                    //
                    // A plain `if` rather than AnimatedVisibility: this sits in a Box nested inside
                    // a Column, so the enclosing ColumnScope is still a visible implicit receiver
                    // and overload resolution picks AnimatedVisibility's ColumnScope variant, which
                    // then cannot bind. The orbs animate themselves on appearance anyway.
                    if (!trimming) {
                        ActionOrbs(
                            enabled = true,
                            isVideo = current.type == MediaType.VIDEO,
                            canUndo = state.decidedCount > 0 || state.skipped.isNotEmpty(),
                            activeIntent = intent.decision,
                            onDecide = { decision -> onDecide(current, decision) },
                            onUndo = onUndo,
                            onTrim = {
                                trimming = true
                                onOpenTrim(current)
                            },
                            isPhoto = current.type == MediaType.IMAGE,
                            inCollage = collage.any { it.id == current.id },
                            onCollage = { onToggleCollage(current) },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = notice != null,
            enter = fadeIn(Motion.quick()) + slideInVertically(Motion.arrive()) { it },
            exit = fadeOut(Motion.quick()),
        ) {
            Text(
                text = notice.orEmpty(),
                style = MaterialTheme.typography.labelSmall,
                color = PicSiftColors.Trim,
                modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs),
            )
        }

        AnimatedVisibility(
            visible = trimming && current != null,
            enter = slideInVertically(Motion.arrive()) { it } + fadeIn(Motion.quick()),
            exit = slideOutVertically(Motion.exit()) { it } + fadeOut(Motion.exit()),
        ) {
            if (current != null) {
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
            }
        }

        AnimatedVisibility(
            visible = collage.isNotEmpty() && !trimming,
            enter = fadeIn(Motion.quick()) + slideInVertically(Motion.arrive()) { it },
            exit = fadeOut(Motion.quick()) + slideOutVertically(Motion.quick()) { it },
        ) {
            CollageTray(
                count = collage.size,
                onBuild = onBuildCollage,
                onClear = onClearCollage,
            )
        }

        AnimatedVisibility(
            visible = !trimming && current != null,
            enter = fadeIn(Motion.quick()),
            exit = fadeOut(Motion.quick()),
        ) {
            Column {
                if (state.phase == SweepPhase.SKIPS) {
                    Text(
                        text = "REVISITING ${state.skipped.size} SKIPPED",
                        style = MaterialTheme.typography.labelSmall,
                        color = PicSiftColors.Skip,
                        modifier = Modifier.padding(horizontal = Spacing.lg),
                    )
                    Spacer(Modifier.height(Spacing.xs))
                }
                Filmstrip(state = state, current = current, onFocus = onFocus)
                Spacer(Modifier.height(Spacing.sm))
            }
        }
    }
}

/**
 * The pending-collage bar.
 *
 * Two photos is the floor: one "collage" is just a copy of a photo, and offering to build it would
 * waste an export and confuse anyone who tried. Below that the button explains what is missing
 * rather than sitting greyed out with no reason given.
 */
@Composable
private fun CollageTray(count: Int, onBuild: () -> Unit, onClear: () -> Unit) {
    val ready = count >= 2
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs)
            .clip(RoundedCornerShape(16.dp))
            .background(PicSiftColors.SurfaceContainer)
            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "COLLAGE",
            style = MaterialTheme.typography.labelSmall,
            color = PicSiftColors.Accent,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.width(Spacing.sm))
        Text(
            text = if (ready) "$count photos" else "$count photo · add one more",
            style = MaterialTheme.typography.labelSmall,
            color = PicSiftColors.OnSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))

        Text(
            text = "Clear",
            style = MaterialTheme.typography.labelSmall,
            color = PicSiftColors.OnSurfaceVariant,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onClear)
                .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
        )
        Spacer(Modifier.width(Spacing.xs))
        Box(
            Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(if (ready) PicSiftColors.Accent else PicSiftColors.SurfaceHigh)
                .then(if (ready) Modifier.clickable(onClick = onBuild) else Modifier)
                .padding(horizontal = Spacing.md, vertical = 7.dp),
        ) {
            Text(
                text = "Create",
                style = MaterialTheme.typography.labelSmall,
                color = if (ready) PicSiftColors.Surface else PicSiftColors.OnSurfaceVariant,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun TopBar(
    month: YearMonth?,
    state: SweepState,
    privacy: Boolean,
    onTogglePrivacy: () -> Unit,
    onClose: () -> Unit,
) {
    Column(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlyphButton(glyph = "✕", onClick = onClose)
            Spacer(Modifier.width(Spacing.sm))

            Column(Modifier.weight(1f)) {
                Text(
                    text = month.label(),
                    style = MaterialTheme.typography.headlineSmall,
                    color = PicSiftColors.OnSurface,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AnimatedCount(value = state.currentPosition)
                    Text(
                        text = " / ${state.totalCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = PicSiftColors.OnSurfaceVariant,
                    )
                    if (state.markedForDeletion.isNotEmpty()) {
                        Text(
                            text = "  ·  ${state.markedForDeletion.size} to delete",
                            style = MaterialTheme.typography.labelSmall,
                            color = PicSiftColors.Delete,
                        )
                    }
                }
            }

            GlyphButton(
                glyph = if (privacy) "◑" else "◯",
                tint = if (privacy) PicSiftColors.Accent else PicSiftColors.OnSurfaceVariant,
                onClick = onTogglePrivacy,
            )
        }

        Spacer(Modifier.height(Spacing.sm))
        ProgressTrack(progress = state.progress, height = 5.dp)
    }
}

/** A counter that rolls rather than jumping, so progress feels continuous. */
@Composable
private fun AnimatedCount(value: Int) {
    val animated by animateFloatAsState(
        targetValue = value.toFloat(),
        animationSpec = Motion.settle(),
        label = "count",
    )
    Text(
        text = animated.roundToInt().toString(),
        style = MaterialTheme.typography.labelSmall,
        color = PicSiftColors.Accent,
        fontWeight = FontWeight.Bold,
    )
}

@Composable
private fun ProgressTrack(progress: Float, height: Dp) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = Motion.settle(),
        label = "progress",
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
                    // A gradient rather than a flat fill: the bar reads as having direction, and the
                    // leading edge stays bright as it advances.
                    .background(
                        Brush.horizontalGradient(
                            listOf(PicSiftColors.Accent.copy(alpha = 0.65f), PicSiftColors.Accent)
                        )
                    ),
            )
        }
    }
}

@Composable
private fun CardDeck(
    state: SweepState,
    current: MediaItem,
    player: ExoPlayer,
    swipeEnabled: Boolean,
    privacy: Boolean,
    intent: SwipeIntent,
    onIntentChange: (SwipeIntent) -> Unit,
    onDecided: (Decision) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Three deep: the third barely peeks out, but rendering it means Coil has already decoded it by
    // the time it reaches the top, so promotion is a cache hit rather than a fresh decode.
    val behind = state.upcoming(3)

    Box(modifier, contentAlignment = Alignment.Center) {
        behind.asReversed().forEachIndexed { index, item ->
            val depth = behind.size - index
            val scale by animateFloatAsState(
                targetValue = 1f - 0.05f * depth,
                animationSpec = Motion.arrive(),
                label = "deckScale$depth",
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationY = 20f * depth
                    }
                    .clip(RoundedCornerShape(26.dp))
                    .background(PicSiftColors.SurfaceContainer)
                    .border(1.dp, PicSiftColors.Outline.copy(alpha = 0.6f), RoundedCornerShape(26.dp))
                    .alpha(if (depth == 1) 0.9f else 0.45f),
            ) {
                MediaCardContent(item = item, showMeta = false, player = null, privacy = privacy)
            }
        }

        SwipeCard(
            key = current.id,
            enabled = swipeEnabled,
            onIntentChange = onIntentChange,
            onDecided = onDecided,
            modifier = Modifier.fillMaxSize(),
        ) {
            MediaCardContent(item = current, showMeta = true, player = player, privacy = privacy)
            DecisionWash(intent = intent)
        }
    }
}

/**
 * Drag feedback: a tint from the screen edge, never over the photo, so you are always judging the
 * actual image rather than a coloured version of it.
 */
@Composable
private fun DecisionWash(intent: SwipeIntent) {
    val decision = intent.decision ?: return
    val color = when (decision) {
        Decision.KEEP -> PicSiftColors.Keep
        Decision.DELETE -> PicSiftColors.Delete
        Decision.SKIP -> PicSiftColors.Skip
    }
    val strength = (intent.fraction * 0.5f).coerceIn(0f, 0.5f)

    Box(
        Modifier
            .fillMaxSize()
            .background(
                when (decision) {
                    Decision.KEEP -> Brush.horizontalGradient(
                        listOf(Color.Transparent, color.copy(alpha = strength))
                    )
                    Decision.DELETE -> Brush.horizontalGradient(
                        listOf(color.copy(alpha = strength), Color.Transparent)
                    )
                    Decision.SKIP -> Brush.verticalGradient(
                        listOf(color.copy(alpha = strength), Color.Transparent)
                    )
                }
            ),
    ) {
        val badgeScale = 0.5f + 0.5f * intent.fraction.coerceIn(0f, 1f)
        Box(
            Modifier
                .align(
                    when (decision) {
                        Decision.KEEP -> Alignment.CenterEnd
                        Decision.DELETE -> Alignment.CenterStart
                        Decision.SKIP -> Alignment.TopCenter
                    }
                )
                .padding(Spacing.xl)
                .graphicsLayer {
                    scaleX = badgeScale
                    scaleY = badgeScale
                    // Tilts into place as it commits, so the badge feels stamped rather than drawn.
                    rotationZ = (1f - intent.fraction.coerceIn(0f, 1f)) * -14f
                }
                .size(84.dp)
                .clip(CircleShape)
                .background(color.copy(alpha = 0.94f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = when (decision) {
                    Decision.KEEP -> "✓"
                    Decision.DELETE -> "✕"
                    Decision.SKIP -> "↑"
                },
                style = MaterialTheme.typography.displaySmall,
                color = PicSiftColors.Surface,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun MediaCardContent(
    item: MediaItem,
    showMeta: Boolean,
    player: ExoPlayer?,
    privacy: Boolean,
) {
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
            Chip(
                text = "▶ ${formatDuration(item.durationMs)}  ·  ${formatBytes(item.sizeBytes)}" +
                    (resolutionLabel(item)?.let { "  ·  $it" } ?: ""),
                tint = PicSiftColors.Trim,
                modifier = Modifier.align(Alignment.TopStart).padding(Spacing.md),
            )
        }

        // Privacy mode hides the text a shoulder-surfer could actually read and remember. The photo
        // itself is unreadable at 8% brightness; a filename is not.
        if (showMeta && !privacy) {
            Chip(
                text = if (item.type == MediaType.VIDEO) {
                    item.displayName
                } else {
                    "${item.displayName}  ·  ${formatBytes(item.sizeBytes)}" +
                        (resolutionLabel(item)?.let { "  ·  $it" } ?: "")
                },
                tint = PicSiftColors.OnSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = Spacing.md, bottom = 56.dp),
            )
        }
    }
}

@Composable
private fun Chip(text: String, tint: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(PicSiftColors.Surface.copy(alpha = 0.66f))
            .padding(horizontal = Spacing.sm, vertical = 3.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun MonthComplete(
    state: SweepState,
    onReview: () -> Unit,
    onClose: () -> Unit,
    onResetMonth: () -> Unit,
) {
    // Two taps, not a dialog. Resetting throws away every decision in the month and undo only
    // reverses one at a time, so it needs a deliberate second press — but a modal for something
    // this peripheral would be heavier than the action deserves. Tapping anything else abandons it.
    var confirmingReset by remember { mutableStateOf(false) }
    val condemned = state.markedForDeletion
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }

    val scale by animateFloatAsState(
        targetValue = if (appeared) 1f else 0.6f,
        animationSpec = Motion.bouncy(),
        label = "completeScale",
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(Spacing.lg),
    ) {
        Box(
            Modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .size(96.dp)
                .clip(CircleShape)
                .background(PicSiftColors.Accent.copy(alpha = 0.16f))
                .border(2.dp, PicSiftColors.Accent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "✓",
                style = MaterialTheme.typography.displaySmall,
                color = PicSiftColors.Accent,
                fontWeight = FontWeight.Bold,
            )
        }

        Spacer(Modifier.height(Spacing.lg))
        Text(
            text = "Month complete",
            style = MaterialTheme.typography.displaySmall,
            color = PicSiftColors.OnSurface,
        )
        Spacer(Modifier.height(Spacing.xs))
        Text(
            text = if (condemned.isEmpty()) {
                "Nothing marked for deletion."
            } else {
                "${condemned.size} marked · ${formatBytes(condemned.sumOf { it.sizeBytes })} reclaimable"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = PicSiftColors.OnSurfaceVariant,
        )

        Spacer(Modifier.height(Spacing.xl))
        Box(
            Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(
                    if (condemned.isEmpty()) PicSiftColors.SurfaceContainer else PicSiftColors.Delete
                )
                .clickable(onClick = if (condemned.isEmpty()) onClose else onReview)
                .padding(horizontal = Spacing.xl, vertical = Spacing.md),
        ) {
            Text(
                text = if (condemned.isEmpty()) "Back to months" else "Review what gets deleted",
                style = MaterialTheme.typography.titleMedium,
                color = if (condemned.isEmpty()) PicSiftColors.OnSurface else PicSiftColors.Surface,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(Spacing.sm))
        Text(
            text = "Nothing has been deleted yet.",
            style = MaterialTheme.typography.labelSmall,
            color = PicSiftColors.OnSurfaceVariant,
        )

        Spacer(Modifier.height(Spacing.xl))
        Box(
            Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(
                    if (confirmingReset) PicSiftColors.Skip.copy(alpha = 0.18f) else Color.Transparent
                )
                .border(
                    1.dp,
                    if (confirmingReset) PicSiftColors.Skip else PicSiftColors.Outline,
                    RoundedCornerShape(14.dp),
                )
                .clickable {
                    if (confirmingReset) {
                        confirmingReset = false
                        onResetMonth()
                    } else {
                        confirmingReset = true
                    }
                }
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        ) {
            Text(
                text = if (confirmingReset) {
                    "Tap again to clear ${state.totalCount} decisions"
                } else {
                    "Sweep this month again"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (confirmingReset) PicSiftColors.Skip else PicSiftColors.OnSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
            )
        }

        if (confirmingReset) {
            Spacer(Modifier.height(Spacing.xs))
            Text(
                // Said plainly, because this is the one action in the app that undo cannot walk back.
                text = "Photos already moved to trash stay there. This only clears your choices.",
                style = MaterialTheme.typography.labelSmall,
                color = PicSiftColors.OnSurfaceVariant,
            )
        }
    }
}

/**
 * Previous and upcoming items. Tapping a previous thumbnail jumps back to change its decision —
 * the main thing Sponge lacks, where a swipe is instantly final.
 */
@Composable
private fun Filmstrip(state: SweepState, current: MediaItem?, onFocus: (MediaItem) -> Unit) {
    val history = state.history(8).asReversed()
    val upcoming = state.upcoming(6).filter { it.id != current?.id }
    val listState = rememberLazyListState()

    LaunchedEffect(current?.id, history.size) {
        listState.animateScrollToItem((history.size - 2).coerceAtLeast(0))
    }

    LazyRow(
        state = listState,
        modifier = Modifier.fillMaxWidth().height(76.dp),
        contentPadding = PaddingValues(horizontal = Spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(history, key = { "h${it.first.id}" }) { (item, decision) ->
            // onClick named explicitly: StripThumb's last parameter is `dim`, so a trailing lambda
            // would silently bind there instead.
            StripThumb(
                item = item,
                badge = decision,
                edit = state.editFor(item.id),
                isCurrent = item.id == current?.id,
                onClick = { onFocus(item) },
            )
        }
        if (current != null) {
            item(key = "c${current.id}") {
                StripThumb(item = current, badge = null, edit = null, isCurrent = true, onClick = null)
            }
        }
        items(upcoming, key = { "u${it.id}" }) { item ->
            // Dimmed so the eye is not pulled forward past the decision at hand.
            StripThumb(
                item = item,
                badge = null,
                edit = null,
                isCurrent = false,
                onClick = null,
                dim = true,
            )
        }
    }
}

@Composable
private fun StripThumb(
    item: MediaItem,
    badge: Decision?,
    edit: EditKind?,
    isCurrent: Boolean,
    onClick: (() -> Unit)?,
    dim: Boolean = false,
) {
    val size by animateDpAsState(
        targetValue = if (isCurrent) 64.dp else 50.dp,
        animationSpec = Motion.arrive(),
        label = "thumbSize",
    )
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(PicSiftColors.SurfaceContainer)
            .then(
                if (isCurrent) {
                    Modifier.border(2.dp, PicSiftColors.Accent, RoundedCornerShape(12.dp))
                } else {
                    Modifier
                }
            )
            .alpha(if (dim) 0.38f else 1f)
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
            modifier = Modifier.align(Alignment.BottomStart).padding(3.dp),
        )

        badge?.let { decision ->
            // Colour carries the verdict, glyph carries the detail. An edited clip that is also
            // being replaced shows a rose badge with scissors: destined for the bin, and shortened
            // on the way. Two facts in one mark, which is all a 50dp thumbnail has room for.
            val color = when (decision) {
                Decision.KEEP -> PicSiftColors.Keep
                Decision.DELETE -> PicSiftColors.Delete
                Decision.SKIP -> PicSiftColors.Skip
            }
            val glyph = edit?.glyph ?: when (decision) {
                Decision.KEEP -> "✓"
                Decision.DELETE -> "✕"
                Decision.SKIP -> "↑"
            }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .height(18.dp)
                    .widthIn(min = 18.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(color)
                    .padding(horizontal = if (edit == null) 0.dp else 4.dp),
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
 * Marks each thumbnail as photo or video. Deliberately asymmetric: video is the exceptional case and
 * the one that changes how you handle a card, so it gets a filled violet chip. Photos are the
 * overwhelming majority and get a dim outline echoing the app icon — a badge as loud as the video one
 * on every thumbnail would be noise, not information.
 */
@Composable
private fun TypeBadge(item: MediaItem, modifier: Modifier = Modifier) {
    if (item.type == MediaType.VIDEO) {
        Box(
            modifier.size(15.dp).clip(RoundedCornerShape(5.dp)).background(PicSiftColors.Trim),
            contentAlignment = Alignment.Center,
        ) {
            Text("▶", style = MaterialTheme.typography.labelSmall, color = PicSiftColors.Surface)
        }
    } else {
        Box(
            modifier
                .size(15.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(PicSiftColors.Surface.copy(alpha = 0.5f))
                .border(1.dp, PicSiftColors.OnSurfaceVariant.copy(alpha = 0.65f), RoundedCornerShape(5.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(4.dp).clip(CircleShape).background(PicSiftColors.OnSurfaceVariant))
        }
    }
}

@Composable
private fun GlyphButton(
    glyph: String,
    tint: Color = PicSiftColors.OnSurfaceVariant,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(PicSiftColors.SurfaceContainer)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, style = MaterialTheme.typography.titleMedium, color = tint)
    }
}

@Composable
private fun Message(text: String, color: Color) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = color)
}

private fun YearMonth?.label(): String {
    val ym = this ?: return "Undated"
    return "${ym.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${ym.year}"
}

/**
 * Human resolution rather than raw pixels: "1080p" means something at a glance in a way that
 * "1920x1080" does not, and the numbers are frequently rotated anyway.
 */
private fun resolutionLabel(item: MediaItem): String? {
    if (item.width <= 0 || item.height <= 0) return null
    val shortEdge = minOf(item.width, item.height)
    return when {
        shortEdge >= 2160 -> "4K"
        shortEdge >= 1440 -> "1440p"
        shortEdge >= 1080 -> "1080p"
        shortEdge >= 720 -> "720p"
        shortEdge >= 480 -> "480p"
        else -> "${item.width}x${item.height}"
    }
}

private fun formatDuration(ms: Long?): String {
    if (ms == null || ms <= 0L) return "video"
    val totalSeconds = (ms / 1000.0).roundToInt()
    return String.format(Locale.US, "%d:%02d", totalSeconds / 60, totalSeconds % 60)
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000_000L -> String.format(Locale.US, "%.1f GB", bytes / 1_000_000_000.0)
    bytes >= 1_000_000L -> String.format(Locale.US, "%.0f MB", bytes / 1_000_000.0)
    bytes >= 1_000L -> String.format(Locale.US, "%.0f KB", bytes / 1_000.0)
    else -> "$bytes B"
}
