package com.evernerve.picsift.domain

import java.text.Normalizer

/**
 * Cuts a phrase into the word pieces the search model was trained on.
 *
 * The vocabulary follows from [merges], the list of pairs that were joined while it was made: first
 * every byte, then every byte at the end of a word, then the result of each merge in order.
 */
class ClipTokenizer(merges: List<String>) {

    private val byteLetters: List<String> = byteAlphabet()
    private val ranks: Map<String, Int> = merges.withIndex().associate { (rank, pair) -> pair to rank }
    private val ids: Map<String, Int> = HashMap<String, Int>().apply {
        val letters = vocabularyOrder().map { byteLetters[it] }
        letters.forEach { put(it, size) }
        letters.forEach { put(it + END, size) }
        merges.forEach { put(it.replace(" ", ""), size) }
    }
    private val start = ids.size
    private val end = ids.size + 1

    /** The phrase between its start and end marks, cut off to at most [limit] pieces. */
    fun encode(text: String, limit: Int): IntArray {
        val clean = Normalizer.normalize(text, Normalizer.Form.NFC).lowercase()
        val pieces = WORDS.findAll(clean).flatMap { word(it.value) }.take(limit - 2).toList()
        return intArrayOf(start, *pieces.toIntArray(), end)
    }

    private fun word(word: String): List<Int> {
        var parts = word.toByteArray().map { byteLetters[it.toInt() and 0xFF] }
        parts = parts.dropLast(1) + (parts.last() + END)
        while (parts.size > 1) {
            val pair = parts.zipWithNext { a, b -> "$a $b" }.minBy { ranks[it] ?: Int.MAX_VALUE }
            if (pair !in ranks) break
            val joined = mutableListOf<String>()
            var i = 0
            while (i < parts.size) {
                if (i + 1 < parts.size && "${parts[i]} ${parts[i + 1]}" == pair) {
                    joined += parts[i] + parts[i + 1]
                    i += 2
                } else {
                    joined += parts[i++]
                }
            }
            parts = joined
        }
        return parts.map { ids.getValue(it) }
    }

    private companion object {
        const val END = "</w>"
        val WORDS = Regex("'s|'t|'re|'ve|'m|'ll|'d|\\p{L}+|\\p{N}|[^\\s\\p{L}\\p{N}]+")

        /** Bytes that are visible characters stand for themselves. */
        fun visible(): List<Int> = ('!'.code..'~'.code) + ('¡'.code..'¬'.code) + ('®'.code..'ÿ'.code)

        fun vocabularyOrder(): List<Int> = visible().let { it + ((0..255) - it.toSet()) }

        /** The rest, such as control characters, are moved to letters nobody uses. */
        fun byteAlphabet(): List<String> {
            val hidden = (0..255) - visible().toSet()
            return (0..255).map { byte ->
                val at = hidden.indexOf(byte)
                (if (at < 0) byte else 256 + at).toChar().toString()
            }
        }
    }
}
