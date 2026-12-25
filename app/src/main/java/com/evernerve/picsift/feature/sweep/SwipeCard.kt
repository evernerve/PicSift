package com.evernerve.picsift.feature.sweep

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.domain.model.Decision
import kotlinx.coroutines.launch
import kotlin.math.abs

/** How the card is currently being dragged, so the parent can tint and badge accordingly. */
data class SwipeIntent(
    val decision: Decision? = null,
    /** 0..1 — how far toward committing that decision the drag has travelled. */
    val fraction: Float = 0f,
)

object SwipeTuning {
    /** Fraction of card width past which a release commits. */
    const val COMMIT_FRACTION = 0.28f

    /** Fraction of card height past which an upward release commits a SKIP. */
    const val SKIP_FRACTION = 0.20f

    /**
     * Pixels/second past which a release commits regardless of distance. A fast flick should work
     * even when it is short — that is how anyone who has done this for five minutes actually
     * swipes, and demanding full travel every time is what makes these interfaces feel like work.
     *
     * Lowered from 1000 once velocity was being measured correctly: 1000 px/s is a deliberate
     * throw, and the point of this threshold is to catch the quick, casual flick.
     */
    const val FLING_VELOCITY = 620f

    /**
     * Minimum travel before a flick counts, in pixels.
     *
     * Without a floor, a fast tap with a pixel of jitter reads as a high-velocity swipe and discards
     * a photo the user never meant to touch. Small enough that a genuine flick always clears it.
     */
    const val MIN_FLING_DISTANCE = 24f

    /** Maximum tilt in degrees at full travel. Beyond roughly 14 it stops reading as a photo. */
    const val MAX_ROTATION = 12f
}

/**
 * A draggable card. It owns its gesture and nothing else; the decision is handed upward.
 *
 * The drag tracks the finger 1:1 with no spring. Springs belong on *release*, never on the drag
 * itself — a spring chasing your finger reads as lag, and that is the most common reason a swipe
 * interface feels cheap.
 *
 * Drag distance is accumulated in plain state and pushed into the [Animatable], rather than read
 * back out of it. Reading the animation value to compute the next offset races with the coroutine
 * that applies it, and the symptom is a card that stutters or under-travels during fast drags.
 */
@Composable
fun SwipeCard(
    key: Any,
    enabled: Boolean,
    onIntentChange: (SwipeIntent) -> Unit,
    onDecided: (Decision) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current

    val offsetX = remember(key) { Animatable(0f) }
    val offsetY = remember(key) { Animatable(0f) }

    var dragX by remember(key) { mutableFloatStateOf(0f) }
    var dragY by remember(key) { mutableFloatStateOf(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    var height by remember { mutableFloatStateOf(1f) }

    // One tick when the threshold is crossed, not a stream of them while the finger sits on it.
    var pastThreshold by remember(key) { mutableStateOf(false) }

    // A recycled card must start centred even if its predecessor was mid-flight.
    LaunchedEffect(key) {
        dragX = 0f
        dragY = 0f
        offsetX.snapTo(0f)
        offsetY.snapTo(0f)
        onIntentChange(SwipeIntent())
    }

    fun intentFor(x: Float, y: Float): SwipeIntent {
        val horizontal = abs(x) / (width * SwipeTuning.COMMIT_FRACTION).coerceAtLeast(1f)
        val vertical =
            if (y < 0f) -y / (height * SwipeTuning.SKIP_FRACTION).coerceAtLeast(1f) else 0f
        return when {
            // Upward wins only when it clearly dominates, so a diagonal drag does not flip
            // between delete and skip while the finger moves.
            vertical > horizontal && vertical > 0.05f ->
                SwipeIntent(Decision.SKIP, vertical.coerceIn(0f, 1f))
            abs(x) < 1f -> SwipeIntent()
            else -> SwipeIntent(
                if (x > 0f) Decision.KEEP else Decision.DELETE,
                horizontal.coerceIn(0f, 1f),
            )
        }
    }

    Box(
        modifier = modifier
            .onSizeChanged {
                width = it.width.toFloat().coerceAtLeast(1f)
                height = it.height.toFloat().coerceAtLeast(1f)
            }
            .graphicsLayer {
                translationX = offsetX.value
                translationY = offsetY.value
                // Pivot below the card, so it tilts like a photo pushed aside rather than
                // spinning about its own centre.
                transformOrigin = TransformOrigin(0.5f, 1.6f)
                rotationZ = (offsetX.value / width) * SwipeTuning.MAX_ROTATION
            }
            .clip(RoundedCornerShape(22.dp))
            .background(PicSiftColors.SurfaceContainer)
            .then(
                if (!enabled) {
                    Modifier
                } else {
                    Modifier.pointerInput(key) {
                        val velocity = VelocityTracker()

                        detectDragGestures(
                            onDragStart = {
                                velocity.resetTracking()
                                pastThreshold = false
                            },
                            onDrag = { change, drag ->
                                // Accumulated displacement, NOT change.position.
                                //
                                // This is why fast flicks did not register. The card is translated
                                // by a graphicsLayer to follow the finger, and pointer coordinates
                                // are reported relative to that moving node — so in the card's own
                                // frame the finger barely moves, and the tracker measured a velocity
                                // near zero no matter how hard you flicked. Feeding it the running
                                // screen-space displacement measures what the finger actually did.
                                dragX += drag.x
                                dragY += drag.y
                                velocity.addPosition(change.uptimeMillis, Offset(dragX, dragY))
                                scope.launch {
                                    offsetX.snapTo(dragX)
                                    offsetY.snapTo(dragY)
                                }

                                val intent = intentFor(dragX, dragY)
                                onIntentChange(intent)

                                val crossed = intent.fraction >= 1f
                                if (crossed != pastThreshold) {
                                    pastThreshold = crossed
                                    if (crossed) {
                                        // LongPress rather than one of the finer tokens: the
                                        // richer haptic types are newer API, this exists on all
                                        // supported versions.
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                }
                            },
                            onDragCancel = {
                                dragX = 0f
                                dragY = 0f
                                scope.launch { settleBack(offsetX, offsetY) }
                                onIntentChange(SwipeIntent())
                            },
                            onDragEnd = {
                                val v = velocity.calculateVelocity()
                                val intent = intentFor(dragX, dragY)
                                val travelled = when (intent.decision) {
                                    Decision.SKIP -> abs(dragY)
                                    else -> abs(dragX)
                                }
                                val flung = travelled >= SwipeTuning.MIN_FLING_DISTANCE &&
                                    when (intent.decision) {
                                        Decision.SKIP -> v.y < -SwipeTuning.FLING_VELOCITY
                                        Decision.KEEP -> v.x > SwipeTuning.FLING_VELOCITY
                                        Decision.DELETE -> v.x < -SwipeTuning.FLING_VELOCITY
                                        null -> false
                                    }
                                val decision = intent.decision
                                if (decision != null && (intent.fraction >= 1f || flung)) {
                                    scope.launch {
                                        flyOut(offsetX, offsetY, decision, width, height)
                                        onDecided(decision)
                                    }
                                } else {
                                    dragX = 0f
                                    dragY = 0f
                                    scope.launch { settleBack(offsetX, offsetY) }
                                    onIntentChange(SwipeIntent())
                                }
                            },
                        )
                    }
                }
            ),
    ) {
        content()
    }
}

/** Springs the card home with a slight bounce; a dead-stop return feels mechanical. */
private suspend fun settleBack(
    x: Animatable<Float, AnimationVector1D>,
    y: Animatable<Float, AnimationVector1D>,
) {
    val spec = spring<Float>(dampingRatio = 0.55f, stiffness = 600f)
    x.animateTo(0f, spec)
    y.animateTo(0f, spec)
}

/**
 * Throws the card off screen in the direction of the decision.
 *
 * A tween, not a spring — deliberately, and against the general rule that this app prefers
 * springs. Springs are the right tool for interruptible, gesture-driven motion where the velocity
 * has to be continuous with the finger. An exit is neither: the distance is known and nothing can
 * interrupt it. A spring's settling tail added a few hundred milliseconds during which the caller
 * was still awaiting completion and the next card had not yet become interactive. A fixed 150 ms
 * to just past the edge is faster and, more importantly, predictable.
 *
 * Travel is 1.12x the card dimension: far enough to clear the edge, no further, because every
 * pixel beyond that is time the user spends waiting for a card they can no longer see.
 */
private suspend fun flyOut(
    x: Animatable<Float, AnimationVector1D>,
    y: Animatable<Float, AnimationVector1D>,
    decision: Decision,
    width: Float,
    height: Float,
) {
    val spec = tween<Float>(durationMillis = 150, easing = FastOutLinearInEasing)
    when (decision) {
        Decision.KEEP -> x.animateTo(width * 1.12f, spec)
        Decision.DELETE -> x.animateTo(-width * 1.12f, spec)
        Decision.SKIP -> y.animateTo(-height * 1.12f, spec)
    }
}
