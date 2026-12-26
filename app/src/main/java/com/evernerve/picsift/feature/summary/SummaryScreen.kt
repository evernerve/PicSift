package com.evernerve.picsift.feature.summary

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.evernerve.picsift.core.designsystem.AmbientLight
import com.evernerve.picsift.core.designsystem.Corner
import com.evernerve.picsift.core.designsystem.IconBadge
import com.evernerve.picsift.core.designsystem.MainButton
import com.evernerve.picsift.core.designsystem.Motion
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.PicSiftIcons
import com.evernerve.picsift.core.designsystem.QuietButton
import com.evernerve.picsift.core.designsystem.RoundButton
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.core.designsystem.formatBytes
import com.evernerve.picsift.core.designsystem.monthAndYear
import com.evernerve.picsift.core.designsystem.pressable
import com.evernerve.picsift.core.designsystem.rememberHaptics
import com.evernerve.picsift.data.MediaScanner
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.domain.model.MediaType
import kotlinx.coroutines.delay
import java.time.YearMonth

/**
 * The second look. Everything swiped left, in full colour, before anything moves: a tap keeps a
 * photo after all, holding one shows it large.
 */
@Composable
fun SummaryScreen(
    month: YearMonth?,
    state: SummaryUiState,
    privacy: Boolean,
    /** Name of the next month with work left, or null when there is none. */
    nextMonth: String?,
    onRescue: (MediaItem) -> Unit,
    onCondemn: (MediaItem) -> Unit,
    onCommit: () -> Unit,
    onNextMonth: () -> Unit,
    onClose: () -> Unit,
    insets: PaddingValues,
    modifier: Modifier = Modifier,
) {
    var enlarged by remember { mutableStateOf<MediaItem?>(null) }
    var rescued by remember { mutableStateOf<MediaItem?>(null) }
    LaunchedEffect(rescued) {
        delay(4_000)
        rescued = null
    }
    val rescue = { item: MediaItem ->
        rescued = item
        onRescue(item)
    }

    Box(modifier.fillMaxSize().background(PicSiftColors.Surface)) {
        AmbientLight(
            item = state.condemned.firstOrNull(),
            strength = if (privacy) 0.15f else 0.4f,
            modifier = Modifier.fillMaxWidth().height(380.dp),
        )

        Column(
            Modifier
                .fillMaxSize()
                .padding(top = insets.calculateTopPadding(), bottom = insets.calculateBottomPadding()),
        ) {
            Row(
                Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundButton(PicSiftIcons.Back, "Back to all months", onClose)
                Text(
                    text = month.monthAndYear(),
                    style = MaterialTheme.typography.titleMedium,
                    color = PicSiftColors.Paper,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                // As wide as the button on the left, so the month sits in the middle of the screen.
                Spacer(Modifier.size(48.dp))
            }

            when {
                state.error != null -> Ending(
                    title = "That did not work.",
                    body = state.error,
                    nextMonth = null,
                    onNextMonth = onNextMonth,
                    onClose = onClose,
                    modifier = Modifier.weight(1f),
                )

                state.isEmpty && state.lastResult != null && state.lastResult.trashed > 0 -> Ending(
                    title = "${state.lastResult.trashed} moved to trash.",
                    body = "That is ${formatBytes(state.lastResult.bytes)}. Android keeps them for " +
                        "30 days, so you can still change your mind.",
                    nextMonth = nextMonth,
                    onNextMonth = onNextMonth,
                    onClose = onClose,
                    done = true,
                    modifier = Modifier.weight(1f),
                )

                state.isEmpty -> Ending(
                    title = "Nothing to delete.",
                    body = "Every photo in this month stays.",
                    nextMonth = nextMonth,
                    onNextMonth = onNextMonth,
                    onClose = onClose,
                    modifier = Modifier.weight(1f),
                )

                else -> {
                    Box(Modifier.weight(1f)) {
                        Pile(state, rescue, onEnlarge = { enlarged = it })
                        UndoPill(
                            visible = rescued != null,
                            onUndo = {
                                rescued?.let(onCondemn)
                                rescued = null
                            },
                            modifier = Modifier.align(Alignment.BottomCenter).padding(Spacing.md),
                        )
                    }
                    CommitBar(state, onCommit)
                }
            }

            // The last photo in the pile can be kept by mistake too.
            if (state.isEmpty && state.lastResult == null) {
                UndoPill(
                    visible = rescued != null,
                    onUndo = {
                        rescued?.let(onCondemn)
                        rescued = null
                    },
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = Spacing.md),
                )
            }
        }

        Enlarged(
            item = enlarged,
            insets = insets,
            onKeep = {
                rescue(it)
                enlarged = null
            },
            onClose = { enlarged = null },
        )
    }
}

@Composable
private fun Pile(state: SummaryUiState, onRescue: (MediaItem) -> Unit, onEnlarge: (MediaItem) -> Unit) {
    val haptics = rememberHaptics()
    LazyVerticalGrid(
        modifier = Modifier.fillMaxSize(),
        columns = GridCells.Adaptive(minSize = 108.dp),
        contentPadding = PaddingValues(start = Spacing.md, end = Spacing.md, bottom = Spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item(key = "headline", span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(start = Spacing.sm, top = Spacing.md, bottom = 20.dp)) {
                Text(
                    text = "${state.condemned.size} to delete",
                    style = MaterialTheme.typography.displayLarge,
                    color = PicSiftColors.Paper,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Tap one to keep it after all. Hold to see it large.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PicSiftColors.OnSurfaceVariant,
                )
            }
        }
        items(state.condemned, key = { it.id }) { item ->
            Tile(
                item = item,
                onTap = {
                    haptics.tick()
                    onRescue(item)
                },
                onHold = { onEnlarge(item) },
                modifier = Modifier.animateItem(),
            )
        }
    }
}

@Composable
private fun Tile(item: MediaItem, onTap: () -> Unit, onHold: () -> Unit, modifier: Modifier) {
    Box(
        modifier
            .aspectRatio(1f)
            .pressable(
                onClick = onTap,
                onClickLabel = "Keep it",
                onLongClick = onHold,
                onLongClickLabel = "See it large",
            )
            .clip(RoundedCornerShape(Corner.small))
            .background(PicSiftColors.SurfaceContainer),
    ) {
        AsyncImage(
            model = MediaScanner.uriFor(item).toString(),
            contentDescription = if (item.type == MediaType.VIDEO) "Video" else "Photo",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Row(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, PicSiftColors.Surface.copy(alpha = 0.7f))
                    )
                )
                .padding(start = 9.dp, end = 9.dp, top = 18.dp, bottom = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (item.type == MediaType.VIDEO) {
                Icon(PicSiftIcons.Play, null, tint = PicSiftColors.Paper, modifier = Modifier.size(12.dp))
            }
            Text(
                formatBytes(item.sizeBytes),
                style = MaterialTheme.typography.labelSmall,
                color = PicSiftColors.Paper,
            )
        }
    }
}

@Composable
private fun CommitBar(state: SummaryUiState, onCommit: () -> Unit) {
    val haptics = rememberHaptics()
    Column(
        Modifier.padding(horizontal = Spacing.md, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MainButton(
            label = if (state.committing) {
                "Moving to trash"
            } else {
                "Move ${state.condemned.size} to trash  ·  ${formatBytes(state.totalBytes)}"
            },
            onClick = {
                haptics.confirm()
                onCommit()
            },
            icon = PicSiftIcons.Trash,
            enabled = !state.committing,
            color = PicSiftColors.Delete,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            // Said plainly, because the difference between this and a permanent delete is the
            // single most reassuring fact about the app.
            text = "Android asks once more, then keeps them for 30 days.",
            style = MaterialTheme.typography.labelMedium,
            color = PicSiftColors.OnSurfaceVariant,
        )
    }
}

@Composable
private fun UndoPill(visible: Boolean, onUndo: () -> Unit, modifier: Modifier) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(Motion.quick()) + slideInVertically(Motion.quick()) { it },
        exit = fadeOut(Motion.quick()),
    ) {
        Row(
            Modifier
                .clip(CircleShape)
                .background(PicSiftColors.SurfaceHigh.copy(alpha = 0.96f))
                .padding(start = 20.dp, end = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Kept", style = MaterialTheme.typography.labelLarge, color = PicSiftColors.Paper)
            QuietButton("Undo", onUndo, color = PicSiftColors.Keep)
        }
    }
}

/** One photo from the pile at full size, to be sure before it goes. */
@Composable
private fun Enlarged(
    item: MediaItem?,
    insets: PaddingValues,
    onKeep: (MediaItem) -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(enabled = item != null, onBack = onClose)
    // Keeps the photo on screen while the view fades out.
    var shown by remember { mutableStateOf(item) }
    if (item != null) shown = item

    AnimatedVisibility(
        visible = item != null,
        enter = fadeIn(Motion.quick()) + scaleIn(Motion.quick(), initialScale = 0.92f),
        exit = fadeOut(Motion.exit()) + scaleOut(Motion.exit(), targetScale = 0.96f),
    ) {
        val photo = shown ?: return@AnimatedVisibility
        Column(
            Modifier
                .fillMaxSize()
                .background(PicSiftColors.Surface)
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClose)
                .padding(insets)
                .padding(Spacing.md),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                AsyncImage(
                    model = MediaScanner.uriFor(photo).toString(),
                    contentDescription = "Photo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .then(photo.aspectRatio?.let { Modifier.aspectRatio(it) } ?: Modifier.fillMaxSize())
                        .clip(RoundedCornerShape(Corner.card)),
                )
            }
            Spacer(Modifier.height(Spacing.md))
            MainButton("Keep this one", { onKeep(photo) }, Modifier.fillMaxWidth(), PicSiftIcons.Check)
            QuietButton("Close", onClose)
        }
    }
}

@Composable
private fun Ending(
    title: String,
    body: String,
    nextMonth: String?,
    onNextMonth: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
    done: Boolean = false,
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        if (done) {
            var landed by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { landed = true }
            AnimatedVisibility(landed, enter = scaleIn(Motion.bouncy()) + fadeIn(Motion.quick())) {
                IconBadge(PicSiftIcons.Check, PicSiftColors.Keep, description = null, size = 88.dp)
            }
            Spacer(Modifier.height(Spacing.xl))
        }
        Text(
            title,
            style = MaterialTheme.typography.displayLarge,
            color = PicSiftColors.Paper,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = PicSiftColors.OnSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.weight(1f))
        val wide = Modifier.fillMaxWidth()
        if (nextMonth != null) {
            MainButton("Next: $nextMonth", onNextMonth, wide)
            Spacer(Modifier.height(Spacing.xs))
            QuietButton("All months", onClose)
        } else {
            MainButton("All months", onClose, wide)
        }
        Spacer(Modifier.height(Spacing.md))
    }
}
