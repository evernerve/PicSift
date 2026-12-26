package com.evernerve.picsift.feature.onboarding

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.evernerve.picsift.core.designsystem.Corner
import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.feature.sweep.DecisionStamp
import kotlinx.coroutines.delay

/** The light of one drawn picture: sky from top to horizon, the sun, and three rows of hills. */
private class Scene(
    val skyTop: Color,
    val skyLow: Color,
    val sun: Color,
    val sunAt: Offset,
    val hills: List<Color>,
)

private val Scenes = listOf(
    // Dusk, noon, night, morning.
    Scene(
        Color(0xFF5B3A8C), Color(0xFFFF9E6B), Color(0xFFFFE3A8), Offset(0.66f, 0.46f),
        listOf(Color(0xFFB5567A), Color(0xFF6E3468), Color(0xFF2F1A3F)),
    ),
    Scene(
        Color(0xFF2E8FD6), Color(0xFFBFE8F2), Color(0xFFFFF7DC), Offset(0.28f, 0.22f),
        listOf(Color(0xFF7DB8A4), Color(0xFF3F8A6B), Color(0xFF17523F)),
    ),
    Scene(
        Color(0xFF0B1638), Color(0xFF3E5C96), Color(0xFFF1F3FF), Offset(0.7f, 0.2f),
        listOf(Color(0xFF2C4478), Color(0xFF1A2B55), Color(0xFF0B1330)),
    ),
    Scene(
        Color(0xFFF3A6A0), Color(0xFFFFE6C2), Color(0xFFFFFFFF), Offset(0.4f, 0.42f),
        listOf(Color(0xFFD98C86), Color(0xFF9A6273), Color(0xFF4A3550)),
    ),
)

/**
 * A small landscape, drawn rather than photographed.
 *
 * The welcome runs *before* media permission has been granted, so there are no photos it could
 * legitimately show.
 */
@Composable
fun Landscape(index: Int, modifier: Modifier = Modifier) {
    val scene = Scenes[index % Scenes.size]
    Canvas(modifier.clip(RoundedCornerShape(Corner.card))) {
        drawRect(Brush.verticalGradient(0f to scene.skyTop, 0.72f to scene.skyLow))
        val sun = Offset(size.width * scene.sunAt.x, size.height * scene.sunAt.y)
        drawCircle(
            Brush.radialGradient(
                listOf(scene.sun.copy(alpha = 0.55f), scene.sun.copy(alpha = 0f)),
                center = sun,
                radius = size.width * 0.5f,
            ),
            radius = size.width * 0.5f,
            center = sun,
        )
        drawCircle(scene.sun, radius = size.width * 0.1f, center = sun)

        // Each row lower, darker and shifted, which is all a horizon needs to have depth.
        scene.hills.forEachIndexed { row, color ->
            val base = size.height * (0.6f + 0.13f * row)
            val rise = size.height * (0.13f - 0.02f * row)
            val flip = if (row % 2 == 0) 1f else -1f
            drawPath(
                Path().apply {
                    moveTo(0f, base)
                    cubicTo(
                        size.width * 0.3f, base - rise * flip,
                        size.width * 0.55f, base + rise * flip,
                        size.width, base - rise * 0.5f * flip,
                    )
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                },
                color,
            )
        }
    }
}

/**
 * The welcome animation: a deck that sorts itself, endlessly.
 *
 * It shows the product rather than describing it — within about three seconds you have watched a
 * card get kept and another discarded, and you understand the app. That is worth more than any
 * amount of explanatory copy.
 */
@Composable
fun HeroDeck(modifier: Modifier = Modifier) {
    var index by remember { mutableIntStateOf(0) }
    val keeping = index % 2 == 0
    val drag = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(900)
            // Hesitates past the threshold for a moment, the way a thumb does.
            drag.animateTo(0.3f, tween(420))
            delay(380)
            drag.animateTo(1.5f, tween(260, easing = FastOutLinearInEasing))
            index += 1
            drag.snapTo(0f)
        }
    }

    val light by animateColorAsState(Scenes[index % Scenes.size].skyLow, tween(700), label = "light")

    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.radialGradient(listOf(light.copy(alpha = 0.34f), Color.Transparent))),
        )

        val card = Modifier
            .padding(vertical = 28.dp)
            .heightIn(max = 298.dp)
            .fillMaxHeight()
            .aspectRatio(0.75f, matchHeightConstraintsFirst = true)
        Landscape(
            index + 1,
            Modifier
                .graphicsLayer {
                    val lift = (drag.value / 0.3f).coerceIn(0f, 1f)
                    val scale = 0.9f + 0.1f * lift
                    scaleX = scale
                    scaleY = scale
                    translationY = 26.dp.toPx() * (1f - lift)
                    alpha = 0.55f + 0.45f * lift
                }
                .then(card),
        )

        Box(
            card.graphicsLayer {
                val side = if (keeping) 1f else -1f
                translationX = side * drag.value * size.width
                transformOrigin = TransformOrigin(0.5f, 1.4f)
                rotationZ = side * drag.value * 14f
            },
        ) {
            Landscape(index, Modifier.fillMaxSize())
            DecisionStamp(
                decision = if (keeping) Decision.KEEP else Decision.DELETE,
                shown = (drag.value / 0.28f).coerceIn(0f, 1f),
                modifier = Modifier.align(if (keeping) Alignment.TopStart else Alignment.TopEnd),
            )
        }
    }
}

/** Fades and lifts its content in, staggered by [order]. Used for the welcome copy. */
@Composable
fun RiseIn(order: Int, content: @Composable () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(order * 90L)
        progress.animateTo(1f, tween(420))
    }
    Box(
        Modifier.graphicsLayer {
            alpha = progress.value
            translationY = (1f - progress.value) * 28f
        }
    ) { content() }
}
