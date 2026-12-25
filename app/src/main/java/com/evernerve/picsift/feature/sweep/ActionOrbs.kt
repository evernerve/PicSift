package com.evernerve.picsift.feature.sweep

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.evernerve.picsift.core.designsystem.Motion
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.domain.model.Decision

/**
 * The action row: circular buttons floating over the bottom of the card.
 *
 * Overlapping the image rather than sitting in a bar below it is what buys the card its extra
 * height — the controls stop consuming a strip of screen and become part of the photo's frame. It
 * also puts them under your thumb rather than at the very bottom edge of a tall phone.
 *
 * Sizes are deliberately unequal. Keep and delete are pressed hundreds of times a session and get
 * large targets; undo, skip and trim are occasional and sit smaller between them. An even row would
 * look tidier and be worse to use.
 */
@Composable
fun ActionOrbs(
    enabled: Boolean,
    isVideo: Boolean,
    canUndo: Boolean,
    activeIntent: Decision?,
    onDecide: (Decision) -> Unit,
    onUndo: () -> Unit,
    onTrim: () -> Unit,
    isPhoto: Boolean,
    inCollage: Boolean,
    onCollage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Orb(
            glyph = "✕",
            color = PicSiftColors.Delete,
            size = 64.dp,
            filled = false,
            active = activeIntent == Decision.DELETE,
            enabled = enabled,
            onClick = { onDecide(Decision.DELETE) },
        )

        Orb(
            glyph = "↩",
            color = PicSiftColors.OnSurfaceVariant,
            size = 44.dp,
            filled = false,
            active = false,
            enabled = enabled && canUndo,
            // Undo's tint is grey, and grey at 14% over a photo is no circle at all. A solid neutral
            // disc gives it the same physical presence as its saturated neighbours.
            neutral = true,
            onClick = onUndo,
        )

        Orb(
            glyph = "↑",
            color = PicSiftColors.Skip,
            size = 44.dp,
            filled = false,
            active = activeIntent == Decision.SKIP,
            enabled = enabled,
            onClick = { onDecide(Decision.SKIP) },
        )

        // Collage is to photos what trim is to videos, so it occupies the same slot and follows the
        // same rule: present for the media type it applies to, absent for the other.
        AnimatedVisibility(
            visible = isPhoto,
            enter = scaleIn(Motion.arrive(), initialScale = 0.4f) + fadeIn(Motion.quick()),
            exit = scaleOut(Motion.quick(), targetScale = 0.4f) + fadeOut(Motion.quick()),
        ) {
            Orb(
                glyph = if (inCollage) "◉" else "⊕",
                color = PicSiftColors.Accent,
                size = 44.dp,
                filled = false,
                // Filled while this photo is already in the set, so the button reports state rather
                // than leaving you to remember what you have collected.
                active = inCollage,
                enabled = enabled,
                onClick = onCollage,
            )
        }

        AnimatedVisibility(
            visible = isVideo,
            enter = scaleIn(Motion.arrive(), initialScale = 0.4f) + fadeIn(Motion.quick()),
            exit = scaleOut(Motion.quick(), targetScale = 0.4f) + fadeOut(Motion.quick()),
        ) {
            Orb(
                glyph = "✂",
                color = PicSiftColors.Trim,
                size = 44.dp,
                filled = false,
                active = false,
                enabled = enabled,
                onClick = onTrim,
            )
        }

        Orb(
            glyph = "✓",
            color = PicSiftColors.Keep,
            size = 64.dp,
            filled = false,
            active = activeIntent == Decision.KEEP,
            enabled = enabled,
            onClick = { onDecide(Decision.KEEP) },
        )
    }
}

/**
 * One circular button.
 *
 * Three overlaid motions, each doing a specific job: it shrinks under the finger so a press is felt
 * before anything happens, it grows and fills when the matching drag crosses its threshold so the
 * gesture and the buttons speak the same language, and it carries a soft coloured halo so a dark
 * circle on a dark photo still reads.
 */
@Composable
private fun Orb(
    glyph: String,
    color: Color,
    size: Dp,
    filled: Boolean,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    neutral: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.88f
            active -> 1.14f
            else -> 1f
        },
        animationSpec = if (active) Motion.bouncy() else Motion.quick(),
        label = "orbScale",
    )
    val diameter by animateDpAsState(
        targetValue = size,
        animationSpec = Motion.arrive(),
        label = "orbSize",
    )
    val fillAlpha by animateFloatAsState(
        targetValue = if (active) 1f else if (filled) 0.9f else 0.14f,
        animationSpec = Motion.quick(),
        label = "orbFill",
    )

    Box(
        Modifier
            .size(diameter)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            // A translucent scrim under the tint, so the circle stays legible over a bright photo.
            .background(PicSiftColors.Surface.copy(alpha = 0.55f))
            .background(
                if (neutral) PicSiftColors.SurfaceHigh else color.copy(alpha = fillAlpha)
            )
            .border(
                1.5.dp,
                if (neutral) {
                    PicSiftColors.Outline
                } else {
                    color.copy(alpha = if (active) 1f else 0.5f)
                },
                CircleShape,
            )
            .alpha(if (enabled) 1f else 0.3f)
            .then(
                if (enabled) {
                    Modifier.clickableNoRipple(interaction, onClick)
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = glyph,
            style = if (size > 52.dp) {
                MaterialTheme.typography.headlineSmall
            } else {
                MaterialTheme.typography.titleMedium
            },
            color = if (active) PicSiftColors.Surface else color,
            fontWeight = FontWeight.Bold,
        )
    }
}

/**
 * Click without the Material ripple.
 *
 * The ripple is a rectangle-friendly effect that fights a circular button sitting on a photo; the
 * scale animation already gives clearer press feedback here.
 */
private fun Modifier.clickableNoRipple(
    interaction: MutableInteractionSource,
    onClick: () -> Unit,
): Modifier = this.clickable(
    interactionSource = interaction,
    indication = null,
    onClick = onClick,
)
