package com.evernerve.picsift.feature.piles

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.evernerve.picsift.core.designsystem.Corner
import com.evernerve.picsift.core.designsystem.IconBadge
import com.evernerve.picsift.core.designsystem.MainButton
import com.evernerve.picsift.core.designsystem.Motion
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.PicSiftIcons
import com.evernerve.picsift.core.designsystem.RoundButton
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.core.designsystem.formatBytes
import com.evernerve.picsift.core.designsystem.formatDuration
import com.evernerve.picsift.core.designsystem.pressable
import com.evernerve.picsift.core.designsystem.rememberHaptics
import com.evernerve.picsift.core.designsystem.takenAt
import com.evernerve.picsift.data.MediaScanner
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.domain.model.MediaType
import com.evernerve.picsift.feature.summary.CommitResult
import com.evernerve.picsift.feature.sweep.VideoPreview
import com.evernerve.picsift.feature.sweep.rememberSweepPlayer

enum class MarkLook(
    val color: Color,
    val icon: ImageVector,
    val marked: String,
    val mark: String,
    val unmark: String,
) {
    Delete(PicSiftColors.Delete, PicSiftIcons.Trash, "To delete", "Mark to delete", "Do not delete"),
    BringBack(PicSiftColors.Keep, PicSiftIcons.Undo, "To bring back", "Mark to bring back", "Leave in the trash"),
}

/** A photo or video in a grid. A tap marks it to go, or takes the mark back. */
@Composable
fun MarkTile(
    item: MediaItem,
    marked: Boolean,
    onTap: () -> Unit,
    onHold: () -> Unit,
    onHoldLabel: String,
    modifier: Modifier = Modifier,
    /** Outlines what stays as well, for when the grid is a choice between the two. */
    showKept: Boolean = false,
    /** What a mark means, when it is not about deleting. */
    look: MarkLook = MarkLook.Delete,
    /** A word in the corner, in place of a video's size. */
    note: String? = null,
) {
    val haptics = rememberHaptics()
    val mark by animateFloatAsState(if (marked) 1f else 0f, Motion.quick(), label = "mark")
    val shape = RoundedCornerShape(Corner.small)
    val outline = when {
        marked || !showKept -> look.color.copy(alpha = mark.coerceIn(0f, 1f))
        else -> PicSiftColors.Keep
    }
    Box(
        modifier
            .aspectRatio(1f)
            .semantics { selected = marked }
            .pressable(
                onClick = {
                    haptics.tick()
                    onTap()
                },
                onClickLabel = if (marked) look.unmark else look.mark,
                onLongClick = onHold,
                onLongClickLabel = onHoldLabel,
            )
            .clip(shape)
            .background(PicSiftColors.SurfaceContainer)
            .border(3.dp, outline, shape),
    ) {
        AsyncImage(
            model = MediaScanner.uriFor(item).toString(),
            contentDescription = if (item.type == MediaType.VIDEO) "Video" else "Photo",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 1f - 0.5f * mark },
        )
        // The size is what a video is judged by. On a photo it would only be in the way.
        if (note != null || item.type == MediaType.VIDEO) {
            Row(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(listOf(Color.Transparent, PicSiftColors.Surface.copy(alpha = 0.8f)))
                    )
                    .padding(start = 14.dp, end = 14.dp, top = Spacing.xl, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    note ?: formatBytes(item.sizeBytes),
                    style = MaterialTheme.typography.titleMedium,
                    color = PicSiftColors.Paper,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                if (item.type == MediaType.VIDEO) {
                    Text(
                        formatDuration(item.durationMs),
                        style = MaterialTheme.typography.labelLarge,
                        color = PicSiftColors.Paper,
                        maxLines = 1,
                    )
                }
            }
        }
        val corner = Modifier.align(Alignment.TopEnd).padding(12.dp)
        if (mark > 0f) {
            IconBadge(
                look.icon,
                look.color,
                description = look.marked,
                size = 34.dp,
                modifier = corner.graphicsLayer {
                    scaleX = mark
                    scaleY = mark
                },
            )
        } else if (showKept) {
            IconBadge(PicSiftIcons.Check, PicSiftColors.Keep, description = "Stays", size = 34.dp, modifier = corner)
        }
    }
}

/** The button that hands everything marked to Android's trash, and what became of the last try. */
@Composable
fun CommitBar(
    going: List<MediaItem>,
    committing: Boolean,
    onCommit: () -> Unit,
    lastResult: CommitResult?,
    onLeaveLeftovers: () -> Unit,
    error: String? = null,
) {
    val haptics = rememberHaptics()
    Column(
        Modifier.padding(horizontal = Spacing.md, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Above the button and as the way on, because asking Android again rarely helps.
        val refused = lastResult?.refused == true && !committing
        val problem = (error ?: lastResult?.leftover).takeIf { !committing }
        if (problem != null) {
            Text(
                problem,
                style = MaterialTheme.typography.bodyLarge,
                color = PicSiftColors.Paper,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
        }
        if (refused) {
            MainButton(
                if (going.size == 1) "Leave it and go on" else "Leave them and go on",
                onLeaveLeftovers,
                Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Spacing.sm))
        }
        MainButton(
            label = if (committing) {
                "Moving to trash"
            } else {
                "Move ${going.size} to trash  ·  ${formatBytes(going.sumOf { it.sizeBytes })}"
            },
            onClick = {
                haptics.confirm()
                onCommit()
            },
            icon = PicSiftIcons.Trash,
            enabled = !committing,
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
            textAlign = TextAlign.Center,
        )
    }
}

/** One item on the whole screen, over the grid it came from. Null while there is none. */
@Composable
fun CloserLook(item: MediaItem?, onClose: () -> Unit, insets: PaddingValues) {
    // Keeps the last one on screen while the view fades out.
    var shown by remember { mutableStateOf(item) }
    if (item != null) shown = item
    AnimatedVisibility(
        visible = item != null,
        enter = fadeIn(Motion.quick()) + scaleIn(Motion.quick(), initialScale = 0.92f),
        exit = fadeOut(Motion.exit()) + scaleOut(Motion.exit(), targetScale = 0.96f),
    ) {
        BackHandler(onBack = onClose)
        val it = shown ?: return@AnimatedVisibility
        Column(Modifier.fillMaxSize().background(PicSiftColors.Surface).padding(insets)) {
            Row(
                Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundButton(PicSiftIcons.Close, "Back to the list", onClose)
                Text(
                    text = listOfNotNull(it.takenAt(), formatBytes(it.sizeBytes)).joinToString("  ·  "),
                    style = MaterialTheme.typography.labelLarge,
                    color = PicSiftColors.OnSurfaceVariant,
                    modifier = Modifier.padding(start = Spacing.md),
                )
            }
            Box(
                Modifier.weight(1f).fillMaxWidth().padding(Spacing.md),
                contentAlignment = Alignment.Center,
            ) {
                if (it.type == MediaType.VIDEO) {
                    var aspect by remember(it.id) { mutableStateOf(it.aspectRatio) }
                    VideoPreview(
                        item = it,
                        player = rememberSweepPlayer(),
                        onAspect = { new -> aspect = new },
                        modifier = Modifier
                            .then(aspect?.let { ratio -> Modifier.aspectRatio(ratio) } ?: Modifier.fillMaxSize())
                            .clip(RoundedCornerShape(Corner.card)),
                    )
                } else {
                    AsyncImage(
                        model = MediaScanner.uriFor(it).toString(),
                        contentDescription = "Photo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}
