package com.evernerve.picsift.core.designsystem

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * One place for every animation spec, so motion across the app feels like one system rather than a
 * collection of independent guesses.
 *
 * Springs by default, following Material 3 Expressive: a spring is defined by stiffness and damping
 * rather than a duration, so an animation interrupted halfway continues from its current velocity
 * instead of snapping. That continuity is most of what separates motion that feels alive from motion
 * that feels scripted.
 *
 * The exception is [Exit] — see the note there.
 */
object Motion {

    // Declared as FiniteAnimationSpec, not AnimationSpec: enter/exit transitions such as scaleIn and
    // fadeIn require the narrower type, and widening the return type here would hide the fact that
    // every one of these does actually finish.

    /** The answer to a touch. Has to land within a frame or two, or the button feels asleep. */
    fun <T> press(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.7f, stiffness = 1_400f)

    /** Small, frequent moves: button presses, badge scales, colour shifts. Quick, barely any bounce. */
    fun <T> quick(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)

    /** Things arriving on screen: cards being promoted, tiles appearing. A little overshoot. */
    fun <T> arrive(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.62f, stiffness = 380f)

    /** Playful moments where a bounce is the point: completion, celebration, emphasis. */
    fun <T> bouncy(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.42f, stiffness = 420f)

    /** Progress bars and counters. Damped, because a bouncing statistic reads as a glitch. */
    fun <T> settle(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.9f, stiffness = 260f)

    /**
     * One-shot exits with a known distance and nothing able to interrupt them.
     *
     * A tween, against the general preference for springs. A spring's settling tail adds time the
     * user simply waits through, and here there is no velocity worth preserving because the gesture
     * is already over.
     */
    fun <T> exit(durationMillis: Int = 150): FiniteAnimationSpec<T> = tween(durationMillis)

    /** Delay between successive items in a staggered list, in milliseconds. */
    const val STAGGER_STEP_MS = 28

    /** Cap on stagger delay: past roughly this point the last item feels forgotten. */
    const val STAGGER_MAX_MS = 260
}
