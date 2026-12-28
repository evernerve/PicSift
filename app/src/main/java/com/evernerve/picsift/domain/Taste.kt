package com.evernerve.picsift.domain

import com.evernerve.picsift.domain.model.Decision
import kotlin.math.exp
import kotlin.random.Random

/**
 * A guess at what someone would throw away, learned from what they threw away before.
 *
 * One weight per dimension of a photo's meaning, plus one for sharpness, and nothing else: it learns
 * in a moment on the phone, and a few hundred swipes are enough for it.
 */
class Taste private constructor(private val weights: FloatArray, private val bias: Float) {

    /** How likely a photo is to be deleted, 0..1. */
    fun chanceOfDelete(traits: Traits): Float = sigmoid(score(features(traits), weights, bias))

    companion object {
        /** Fewer decisions than this of either kind say more about the week than about the person. */
        const val ENOUGH = 40

        /** From here on a photo carries the label. */
        const val USUALLY = 0.7f

        /** How often it has to put a deleted photo above a kept one, on decisions it has not seen. */
        private const val GOOD_ENOUGH = 0.65f

        private const val MAX_EXAMPLES = 3_000
        private const val ROUNDS = 12

        /**
         * Learns from [decisions], or returns null when there is not enough to go on or the guesses
         * turn out no good. A fifth of the decisions is held back to find that out.
         *
         * @param decisions latest first.
         */
        fun learn(decisions: List<Pair<Long, Decision>>, traits: Map<Long, Traits>): Taste? {
            val examples = decisions.asSequence()
                .filter { it.second != Decision.SKIP }
                .mapNotNull { (id, decision) -> traits[id]?.let { features(it) to (decision == Decision.DELETE) } }
                .take(MAX_EXAMPLES)
                .toList()
                .shuffled(Random(1))
            if (examples.count { it.second } < ENOUGH || examples.count { !it.second } < ENOUGH) return null

            val held = examples.take(examples.size / 5)
            val trial = fit(examples.drop(held.size))
            if (ranking(trial, held) < GOOD_ENOUGH) return null
            return fit(examples)
        }

        private fun fit(examples: List<Pair<FloatArray, Boolean>>): Taste {
            val weights = FloatArray(examples.first().first.size)
            var bias = 0f
            // Both kinds count the same, or someone who keeps nearly everything would never see a
            // photo called likely to go.
            val deleted = examples.count { it.second }
            val weightDeleted = examples.size / (2f * deleted)
            val weightKept = examples.size / (2f * (examples.size - deleted))
            var step = 0.5f
            repeat(ROUNDS) {
                examples.forEach { (x, wasDeleted) ->
                    val target = if (wasDeleted) 1f else 0f
                    val error = (target - sigmoid(score(x, weights, bias))) *
                        (if (wasDeleted) weightDeleted else weightKept).coerceAtMost(5f)
                    for (i in weights.indices) weights[i] += step * (error * x[i] - 0.002f * weights[i])
                    bias += step * 0.1f * error
                }
                step *= 0.8f
            }
            return Taste(weights, bias)
        }

        /** The share of deleted and kept pairs that come out the right way round. A coin gets 0.5. */
        private fun ranking(taste: Taste, held: List<Pair<FloatArray, Boolean>>): Float {
            val (deleted, kept) = held.partition { it.second }
            if (deleted.isEmpty() || kept.isEmpty()) return 0f
            fun scores(of: List<Pair<FloatArray, Boolean>>) = of.map { score(it.first, taste.weights, taste.bias) }
            val scoresKept = scores(kept)
            val right = scores(deleted).sumOf { d -> scoresKept.count { it < d } }
            return right.toFloat() / (deleted.size * kept.size)
        }

        private fun features(traits: Traits): FloatArray {
            val size = traits.meaning.size
            return FloatArray(size + 1) {
                if (it < size) traits.meaning[it] / 127f * 3f else traits.sharpness.coerceAtMost(1.5f) - 0.8f
            }
        }

        private fun score(x: FloatArray, weights: FloatArray, bias: Float): Float {
            var sum = bias
            for (i in x.indices) sum += x[i] * weights[i]
            return sum
        }

        private fun sigmoid(x: Float): Float = 1f / (1f + exp(-x))
    }
}
