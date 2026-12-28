package com.evernerve.picsift.feature.sweep

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.evernerve.picsift.core.designsystem.Motion
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.PicSiftIcons
import com.evernerve.picsift.core.designsystem.RoundButton
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.domain.model.Decision

/**
 * Delete and keep, with everything occasional gathered between them.
 *
 * The sizes are deliberately unequal. Delete and keep are pressed hundreds of times a session and
 * are the only two with a colour; undo, later and collage or trim share one neutral group, so they
 * are there without competing with the photo.
 */
@Composable
fun DecisionBar(
    isVideo: Boolean,
    canUndo: Boolean,
    activeIntent: Decision?,
    inCollage: Boolean,
    onDecide: (Decision) -> Unit,
    onUndo: () -> Unit,
    onTrim: () -> Unit,
    onCollage: () -> Unit,
    modifier: Modifier = Modifier,
    /** Set for a group of similar shots, where choosing takes the place of the collage. */
    onChoose: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = Spacing.md),
        horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VerdictButton(
            icon = PicSiftIcons.Close,
            description = "Delete",
            color = PicSiftColors.Delete,
            active = activeIntent == Decision.DELETE,
            onClick = { onDecide(Decision.DELETE) },
        )

        Row(
            Modifier
                .clip(CircleShape)
                .background(PicSiftColors.Paper.copy(alpha = 0.08f))
                .padding(4.dp),
        ) {
            RoundButton(
                PicSiftIcons.Undo,
                "Undo",
                onUndo,
                enabled = canUndo,
                background = Color.Transparent,
            )
            val later = activeIntent == Decision.SKIP
            RoundButton(
                PicSiftIcons.Later,
                "Decide later",
                { onDecide(Decision.SKIP) },
                tint = if (later) PicSiftColors.Ink else PicSiftColors.Paper,
                background = if (later) PicSiftColors.Skip else Color.Transparent,
            )
            // Collage is to photos what trim is to videos, so the two share one place.
            if (onChoose != null) {
                RoundButton(PicSiftIcons.Images, "Choose yourself", onChoose, background = Color.Transparent)
            } else if (isVideo) {
                RoundButton(PicSiftIcons.Trim, "Trim video", onTrim, background = Color.Transparent)
            } else {
                RoundButton(
                    PicSiftIcons.Collage,
                    if (inCollage) "Remove from collage" else "Add to collage",
                    onCollage,
                    // Filled while this photo is in the set, so the button reports state rather than
                    // leaving you to remember what you have collected.
                    tint = if (inCollage) PicSiftColors.Ink else PicSiftColors.Paper,
                    background = if (inCollage) PicSiftColors.Paper else Color.Transparent,
                )
            }
        }

        VerdictButton(
            icon = PicSiftIcons.Check,
            description = "Keep",
            color = PicSiftColors.Keep,
            active = activeIntent == Decision.KEEP,
            onClick = { onDecide(Decision.KEEP) },
        )
    }
}

/** Fills with its colour when a drag has gone far enough, so gesture and button say the same. */
@Composable
private fun VerdictButton(
    icon: ImageVector,
    description: String,
    color: Color,
    active: Boolean,
    onClick: () -> Unit,
) {
    val scale by animateFloatAsState(
        targetValue = if (active) 1.1f else 1f,
        animationSpec = Motion.arrive(),
        label = "verdictScale",
    )
    val background by animateColorAsState(
        targetValue = if (active) color else color.copy(alpha = 0.18f),
        animationSpec = Motion.press(),
        label = "verdictFill",
    )
    RoundButton(
        icon = icon,
        description = description,
        onClick = onClick,
        size = 72.dp,
        iconSize = 32.dp,
        tint = if (active) PicSiftColors.Ink else color,
        background = background,
        modifier = Modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
    )
}
