package com.evernerve.picsift.feature.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.evernerve.picsift.core.designsystem.Motion
import com.evernerve.picsift.core.designsystem.PicSiftColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * The welcome animation: a card deck that sorts itself, endlessly.
 *
 * It shows the product rather than describing it — within about three seconds you have watched a
 * card get kept and another discarded, and you understand the app. That is worth more than any
 * amount of explanatory copy.
 *
 * The cards are abstract gradients, not photos, and that is not a compromise. This screen runs
 * *before* media permission has been granted, so there are no photos it could legitimately show.
 * Faking them with stock imagery would be both dishonest and worse-looking.
 */
@Composable
fun HeroDeck(modifier: Modifier = Modifier) {
    // Warm, saturated pairs that read as "photo" at a glance without pretending to be one.
    val palettes = remember {
        listOf(
            listOf(Color(0xFF1F6F5C), Color(0xFF0E3B33)),
            listOf(Color(0xFF6E4B8F), Color(0xFF2A1B3D)),
            listOf(Color(0xFFB5603F), Color(0xFF3A1E16)),
            listOf(Color(0xFF2C5C86), Color(0xFF12283A)),
            listOf(Color(0xFF8A7A2E), Color(0xFF2E2810)),
        )
    }

    var index by remember { mutableIntStateOf(0) }
    var keeping by remember { mutableStateOf(true) }
    val offsetX = remember { Animatable(0f) }
    val rotation = remember { Animatable(0f) }
    val badgeAlpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1_100)
            badgeAlpha.animateTo(1f, tween(180))
            delay(220)

            val direction = if (keeping) 1f else -1f
            launch { rotation.animateTo(direction * 15f, tween(380)) }
            offsetX.animateTo(direction * 1_100f, tween(380, easing = FastOutLinearInEasing))

            index += 1
            keeping = !keeping
            offsetX.snapTo(0f)
            rotation.snapTo(0f)
            badgeAlpha.snapTo(0f)
        }
    }

    Box(modifier, contentAlignment = Alignment.Center) {
        // A soft glow behind the stack. The only gradient in the app that exists purely to look
        // expensive, and this is the one screen where that is the job.
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            PicSiftColors.Accent.copy(alpha = 0.13f),
                            Color.Transparent,
                        ),
                    )
                )
        )

        // Two cards behind, drawn back to front.
        for (depth in 2 downTo 1) {
            Box(
                Modifier
                    .graphicsLayer {
                        val scale = 1f - 0.07f * depth
                        scaleX = scale
                        scaleY = scale
                        translationY = 26f * depth
                        alpha = if (depth == 1) 0.85f else 0.45f
                    }
                    .size(width = 188.dp, height = 244.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.verticalGradient(palettes[(index + depth) % palettes.size]))
                    .border(1.dp, PicSiftColors.Outline, RoundedCornerShape(24.dp))
            )
        }

        // The top card, the one being decided.
        Box(
            Modifier
                .graphicsLayer {
                    translationX = offsetX.value
                    transformOrigin = TransformOrigin(0.5f, 1.6f)
                    rotationZ = rotation.value
                }
                .size(width = 188.dp, height = 244.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.verticalGradient(palettes[index % palettes.size]))
                .border(1.5.dp, PicSiftColors.Outline, RoundedCornerShape(24.dp)),
            contentAlignment = Alignment.Center,
        ) {
            val tint = if (keeping) PicSiftColors.Keep else PicSiftColors.Delete
            Box(
                Modifier
                    .graphicsLayer {
                        alpha = badgeAlpha.value
                        val s = 0.7f + 0.3f * badgeAlpha.value
                        scaleX = s
                        scaleY = s
                    }
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(tint),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (keeping) "✓" else "✕",
                    style = MaterialTheme.typography.headlineSmall,
                    color = PicSiftColors.Surface,
                    fontWeight = FontWeight.Bold,
                )
            }

            // A tint from the edge the card is heading toward, matching how the real deck behaves.
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = (abs(offsetX.value) / 300f).coerceIn(0f, 0.55f) }
                    .background(if (keeping) PicSiftColors.Keep else PicSiftColors.Delete)
            )
        }
    }
}

/** Fades and lifts its content in, staggered by [order]. Used for the welcome copy. */
@Composable
fun RiseIn(order: Int, content: @Composable () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay((order * 90).coerceAtMost(Motion.STAGGER_MAX_MS).toLong())
        shown = true
    }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(shown) { if (shown) progress.animateTo(1f, tween(420)) }

    Box(
        Modifier.graphicsLayer {
            alpha = progress.value
            translationY = (1f - progress.value) * 28f
        }
    ) { content() }
}

/** Small helper so the welcome bullets share one shape. */
@Composable
fun ValueRow(glyph: String, tint: Color, title: String, body: String) {
    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(tint.copy(alpha = 0.16f))
                .border(1.dp, tint.copy(alpha = 0.45f), RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(glyph, style = MaterialTheme.typography.titleMedium, color = tint)
        }
        androidx.compose.foundation.layout.Column(Modifier.padding(start = 14.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = PicSiftColors.OnSurface,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = PicSiftColors.OnSurfaceVariant,
            )
        }
    }
}
