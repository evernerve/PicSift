package com.evernerve.picsift.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A tap target that gives way under the finger.
 *
 * Used instead of the Material ripple everywhere, so every control answers a touch the same way and
 * on the same frame. Put it first in the chain: the scale applies to whatever is drawn after it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.pressable(
    onClick: () -> Unit,
    enabled: Boolean = true,
    role: Role = Role.Button,
    pressedScale: Float = 0.95f,
    onClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = Motion.press(),
        label = "press",
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .combinedClickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            onClickLabel = onClickLabel,
            role = role,
            onLongClickLabel = onLongClickLabel,
            onLongClick = onLongClick,
            onClick = onClick,
        )
}

/** The one thing to do on a screen. Paper by default; coral only for the step that deletes. */
@Composable
fun MainButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    color: Color = PicSiftColors.Paper,
) {
    val background by animateColorAsState(
        targetValue = if (enabled) color else PicSiftColors.SurfaceHigh,
        animationSpec = Motion.quick(),
        label = "mainButton",
    )
    val content = if (enabled) PicSiftColors.Ink else PicSiftColors.OnSurfaceVariant
    Row(
        modifier
            .pressable(onClick = onClick, enabled = enabled, pressedScale = 0.97f)
            .height(56.dp)
            .clip(CircleShape)
            .background(background)
            .padding(horizontal = Spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
        Text(label, style = MaterialTheme.typography.titleMedium, color = content, maxLines = 1)
    }
}

/** Anything that matters less than the main button. Text only, with a full-size touch target. */
@Composable
fun QuietButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = PicSiftColors.OnSurfaceVariant,
) {
    Box(
        modifier
            .pressable(onClick = onClick)
            .height(48.dp)
            .padding(horizontal = Spacing.md),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1)
    }
}

/** A round icon button. [description] is what a screen reader says, so it is not optional. */
@Composable
fun RoundButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    iconSize: Dp = 22.dp,
    tint: Color = PicSiftColors.Paper,
    background: Color = PicSiftColors.Paper.copy(alpha = 0.10f),
    enabled: Boolean = true,
) {
    Box(
        modifier
            .pressable(onClick = onClick, enabled = enabled, pressedScale = 0.88f)
            .size(size)
            .clip(CircleShape)
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (enabled) tint else tint.copy(alpha = 0.28f),
            modifier = Modifier.size(iconSize),
        )
    }
}

/** Turns privacy mode on and off, from the month grid and from the sweep. */
@Composable
fun PrivacyButton(privacy: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    RoundButton(
        icon = if (privacy) PicSiftIcons.EyeOff else PicSiftIcons.Eye,
        description = if (privacy) "Turn privacy mode off" else "Turn privacy mode on",
        onClick = onToggle,
        modifier = modifier,
        tint = if (privacy) PicSiftColors.Ink else PicSiftColors.Paper,
        background = if (privacy) PicSiftColors.Paper else PicSiftColors.Paper.copy(alpha = 0.10f),
    )
}

/** A few options, all visible, with a thumb that slides to the chosen one. */
@Composable
fun SegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    thumb: Color = PicSiftColors.Paper.copy(alpha = 0.16f),
    selectedText: Color = PicSiftColors.Paper,
) {
    val haptics = rememberHaptics()
    val position by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = Motion.quick(),
        label = "segment",
    )
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(CircleShape)
            .background(PicSiftColors.Paper.copy(alpha = 0.07f))
            .padding(4.dp),
    ) {
        val segment = maxWidth / options.size
        Box(
            Modifier
                .offset(x = segment * position)
                .width(segment)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(thumb),
        )
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { index, label ->
                val chosen = index == selectedIndex
                val color by animateColorAsState(
                    targetValue = if (chosen) selectedText else PicSiftColors.OnSurfaceVariant,
                    animationSpec = Motion.quick(),
                    label = "segmentText",
                )
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .semantics { selected = chosen }
                        .pressable(
                            role = Role.Tab,
                            onClick = {
                                if (!chosen) {
                                    haptics.tick()
                                    onSelect(index)
                                }
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun ProgressTrack(
    progress: Float,
    modifier: Modifier = Modifier,
    fill: Color = PicSiftColors.Keep,
    height: Dp = 4.dp,
) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = Motion.settle(),
        label = "progress",
    )
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(PicSiftColors.Paper.copy(alpha = 0.16f)),
    ) {
        // fillMaxWidth rejects a zero fraction.
        if (animated > 0f) {
            Box(
                Modifier
                    .fillMaxWidth(animated.coerceAtMost(1f))
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(fill),
            )
        }
    }
}

/** A small solid mark: a white-on-colour verdict or state, readable without the colour. */
@Composable
fun IconBadge(
    icon: ImageVector,
    color: Color,
    description: String?,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(color)
            .then(
                if (description == null) Modifier
                else Modifier.semantics { contentDescription = description }
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = PicSiftColors.Ink, modifier = Modifier.size(size * 0.62f))
    }
}

/** A setting that is on or off. The whole row is the target, not just the switch. */
@Composable
fun ToggleRow(
    label: String,
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    onColor: Color = PicSiftColors.Keep,
) {
    val haptics = rememberHaptics()
    val position by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = Motion.quick(),
        label = "toggle",
    )
    Row(
        modifier
            .semantics { toggleableState = ToggleableState(checked) }
            .pressable(
                role = Role.Switch,
                pressedScale = 0.98f,
                onClick = {
                    haptics.tick()
                    onToggle()
                },
            )
            .fillMaxWidth()
            .height(56.dp),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            color = PicSiftColors.Paper,
            modifier = Modifier.weight(1f),
        )
        Box(
            Modifier
                .size(width = 50.dp, height = 30.dp)
                .clip(CircleShape)
                .background(lerp(PicSiftColors.Outline, onColor, position.coerceIn(0f, 1f)))
                .padding(4.dp),
        ) {
            Box(
                Modifier
                    .offset(x = 20.dp * position)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(PicSiftColors.Paper),
            )
        }
    }
}
