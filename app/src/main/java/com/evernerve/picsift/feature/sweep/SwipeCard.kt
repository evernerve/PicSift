package com.evernerve.picsift.feature.sweep

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import com.evernerve.picsift.core.designsystem.rememberHaptics
import com.evernerve.picsift.domain.model.Decision
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** How the card is currently being dragged, so the parent can tint and badge accordingly. */
data class SwipeIntent(
    val decision: Decision? = null,
    /** 0..1 — how far toward committing that decision the drag has travelled. */
    val fraction: Float = 0f,
)

/** A decision made with a button, so the card leaves the same way as it does under a finger. */
class SwipeCommand(val decision: Decision)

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

    /** How far two fingers can enlarge a photo. */
    const val MAX_ZOOM = 6f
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
 *
 * Two fingers enlarge the photo for as long as they are down, to check whether it is sharp. Letting
 * go puts it back, so there is no zoomed state to get out of before the next swipe.
 *
 * @param enterFrom the side this card left by, when an undo brings it back.
 */
@Composable
fun SwipeCard(
    key: Any,
    enabled: Boolean,
    command: SwipeCommand?,
    enterFrom: Decision?,
    onIntentChange: (SwipeIntent) -> Unit,
    onDecided: (Decision) -> Unit,
    onZoomChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val currentKey by rememberUpdatedState(key)

    var width by remember { mutableFloatStateOf(1f) }
    var height by remember { mutableFloatStateOf(1f) }

    val offsetX = remember(key) { Animatable(exitX(enterFrom, width)) }
    val offsetY = remember(key) { Animatable(exitY(enterFrom, height)) }

    var zoom by remember(key) { mutableFloatStateOf(1f) }
    var zoomOffset by remember(key) { mutableStateOf(Offset.Zero) }

    var dragX by remember(key) { mutableFloatStateOf(0f) }
    var dragY by remember(key) { mutableFloatStateOf(0f) }
    var leaving by remember(key) { mutableStateOf(false) }

    // One tick when the threshold is crossed, not a stream of them while the finger sits on it.
    var pastThreshold by remember(key) { mutableStateOf(false) }

    // At rest already, unless an undo is bringing the card back.
    LaunchedEffect(key) {
        onIntentChange(SwipeIntent())
        settleBack(offsetX, offsetY)
    }

    suspend fun leave(decision: Decision, durationMillis: Int) {
        if (leaving) return
        leaving = true
        onIntentChange(SwipeIntent(decision, 1f))
        flyOut(offsetX, offsetY, decision, width, height, durationMillis)
        onDecided(decision)

        // Putting off the only photo that is left makes it the next one again. The key does not
        // change then, so nothing else would bring the card back.
        delay(200)
        if (currentKey == key) {
            leaving = false
            dragX = 0f
            dragY = 0f
            onIntentChange(SwipeIntent())
            settleBack(offsetX, offsetY)
        }
    }

    // Launched in the card's own scope: a second tap must not cancel a card already on its way out.
    LaunchedEffect(command) {
        if (command != null) scope.launch { leave(command.decision, durationMillis = 260) }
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
            // Before the layers below, so finger positions are measured on the still container and
            // not on the photo they are moving. The initial pass sees a second finger ahead of the
            // drag, which gives up as soon as its events are consumed.
            .pointerInput(key) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var zooming = false
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.count { it.pressed } >= 2 && !leaving) {
                            if (!zooming) {
                                zooming = true
                                onZoomChange(true)
                            }
                            val next = (zoom * event.calculateZoom()).coerceIn(1f, SwipeTuning.MAX_ZOOM)
                            val centroid = event.calculateCentroid(useCurrent = true)
                            if (centroid != Offset.Unspecified) {
                                // Keeps the spot between the fingers under the fingers.
                                val fromCentre = centroid - Offset(size.width / 2f, size.height / 2f)
                                zoomOffset = (zoomOffset - fromCentre) * (next / zoom) + fromCentre +
                                    event.calculatePan()
                            }
                            zoom = next
                        }
                        if (zooming) event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })

                    if (zooming) {
                        onZoomChange(false)
                        val fromZoom = zoom
                        val fromOffset = zoomOffset
                        scope.launch {
                            animate(1f, 0f, animationSpec = spring(dampingRatio = 0.85f, stiffness = 500f)) { left, _ ->
                                zoom = 1f + (fromZoom - 1f) * left
                                zoomOffset = fromOffset * left
                            }
                        }
                    }
                }
            }
            .graphicsLayer {
                translationX = offsetX.value
                translationY = offsetY.value
                // Pivot below the card, so it tilts like a photo pushed aside rather than
                // spinning about its own centre.
                transformOrigin = TransformOrigin(0.5f, 1.6f)
                rotationZ = (offsetX.value / width) * SwipeTuning.MAX_ROTATION
            }
            .graphicsLayer {
                scaleX = zoom
                scaleY = zoom
                translationX = zoomOffset.x
                translationY = zoomOffset.y
            }
            .then(
                if (!enabled || leaving) {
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
                                    if (crossed) haptics.threshold() else haptics.release()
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
                                    scope.launch { leave(decision, durationMillis = 150) }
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
    coroutineScope {
        launch { x.animateTo(0f, spec) }
        launch { y.animateTo(0f, spec) }
    }
}

/** Where a card ends up when it leaves: just past the edge, and no further. */
private fun exitX(decision: Decision?, width: Float): Float = when (decision) {
    Decision.KEEP -> width * 1.12f
    Decision.DELETE -> -width * 1.12f
    else -> 0f
}

private fun exitY(decision: Decision?, height: Float): Float =
    if (decision == Decision.SKIP) -height * 1.12f else 0f

/**
 * Throws the card off screen in the direction of the decision.
 *
 * A tween, not a spring — deliberately, and against the general rule that this app prefers
 * springs. Springs are the right tool for interruptible, gesture-driven motion where the velocity
 * has to be continuous with the finger. An exit is neither: the distance is known and nothing can
 * interrupt it. A spring's settling tail added a few hundred milliseconds during which the caller
 * was still awaiting completion and the next card had not yet become interactive. A fixed time
 * to just past the edge is faster and, more importantly, predictable. A button gets a little longer
 * than a flick, because there the card starts from rest.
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
    durationMillis: Int,
) {
    val spec = tween<Float>(durationMillis = durationMillis, easing = FastOutLinearInEasing)
    when (decision) {
        Decision.KEEP, Decision.DELETE -> x.animateTo(exitX(decision, width), spec)
        Decision.SKIP -> y.animateTo(exitY(decision, height), spec)
    }
}
