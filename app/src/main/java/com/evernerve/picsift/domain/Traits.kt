package com.evernerve.picsift.domain

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * What the background scan found out about one photo or video. For a video it describes the
 * thumbnail.
 */
class Traits(
    /**
     * What is in the picture, as a direction in 512 dimensions. Pictures of the same thing point the
     * same way. A byte per dimension is as good as a float here, and a quarter of the size.
     */
    val meaning: ByteArray,
    /** How crisp the crispest parts are, whatever the contrast. See [Sharpness]. */
    val sharpness: Float,
    /** The brightest one percent starts here, 0..255. */
    val highlights: Int,
    /** How many faces have both eyes closed. */
    val closedEyes: Int,
    /** How likely it is a receipt, ticket or other piece of paper, 0..1. */
    val receipt: Float,
    /** How likely it is a meme, 0..1. */
    val meme: Float,
)

/** The arithmetic of picture directions. */
object Meaning {

    /** Scales [raw] to length one and packs it into bytes. */
    fun pack(raw: FloatArray): ByteArray {
        var length = 0f
        raw.forEach { length += it * it }
        val scale = SCALE / sqrt(length).coerceAtLeast(1e-6f)
        return ByteArray(raw.size) { (raw[it] * scale).roundToInt().coerceIn(-127, 127).toByte() }
    }

    /** 1 for the same picture, around 0 for nothing in common. */
    fun likeness(a: ByteArray, b: ByteArray): Float {
        var dot = 0
        var lengthA = 0
        var lengthB = 0
        for (i in a.indices) {
            val x = a[i].toInt()
            val y = b[i].toInt()
            dot += x * y
            lengthA += x * x
            lengthB += y * y
        }
        return if (lengthA == 0 || lengthB == 0) 0f else (dot / sqrt(lengthA.toDouble() * lengthB)).toFloat()
    }

    private const val SCALE = 127f
}

/** Crispness and light, measured on a small grey copy of the photo. */
object Sharpness {

    /** Below this even the crispest edges are soft. Set on 190 pictures, blurred step by step. */
    const val BLURRY = 0.38f

    /** Below this the brightest parts of a photo are still black to the eye. */
    const val DARK = 45

    private const val TILES = 8
    private const val COUNTED = 6

    /** An edge this strong stands out from grain and gradients. */
    private const val CLEAR = 16

    /**
     * Compares the finest detail with the edges it sits on, tile by tile, and keeps the best few
     * tiles: a sharp face in front of a soft background is a sharp photo. In each tile only the
     * strongest two percent count, so the smooth sky around a sharp ridge does not water it down.
     *
     * Returns 1 for a picture without any clear edges, such as an empty sky. There is nothing in it
     * that could be out of focus.
     */
    fun of(grey: IntArray, width: Int, height: Int): Float {
        if (width < TILES * 3 || height < TILES * 3) return 1f
        val detail = IntArray(TILES * TILES)
        val edges = IntArray(TILES * TILES)
        val fine = IntArray(4 * 255 + 1)
        val coarse = IntArray(2 * 255 + 1)
        for (row in 0 until TILES) for (column in 0 until TILES) {
            fine.fill(0)
            coarse.fill(0)
            var count = 0
            for (y in 1 + row * (height - 2) / TILES until 1 + (row + 1) * (height - 2) / TILES) {
                for (x in 1 + column * (width - 2) / TILES until 1 + (column + 1) * (width - 2) / TILES) {
                    val at = y * width + x
                    val left = grey[at - 1]
                    val right = grey[at + 1]
                    val up = grey[at - width]
                    val down = grey[at + width]
                    fine[abs(4 * grey[at] - left - right - up - down)]++
                    coarse[abs(right - left) + abs(down - up)]++
                    count++
                }
            }
            detail[row * TILES + column] = fine.top(count / 50)
            edges[row * TILES + column] = coarse.top(count / 50)
        }
        // Grain is everywhere, so the emptiest tile shows how much of the detail is only that.
        val grain = detail.min().coerceAtMost(6)
        val ratios = detail.indices
            .filter { edges[it] >= CLEAR }
            .map { (detail[it] - grain) / (edges[it] + 2f) }
        return if (ratios.isEmpty()) 1f else ratios.sorted().takeLast(COUNTED).average().toFloat()
    }

    /** The value that only [count] entries of this histogram reach. */
    private fun IntArray.top(count: Int): Int {
        var above = 0
        for (value in indices.reversed()) {
            above += this[value]
            if (above >= count.coerceAtLeast(1)) return value
        }
        return 0
    }

    /** The brightness that only one percent of the photo reaches. The moon or a lit window is enough. */
    fun highlights(grey: IntArray): Int {
        val histogram = IntArray(256)
        grey.forEach { histogram[it]++ }
        return histogram.top(grey.size / 100)
    }
}
