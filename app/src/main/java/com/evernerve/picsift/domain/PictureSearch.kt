package com.evernerve.picsift.domain

import com.evernerve.picsift.domain.model.MediaItem

object PictureSearch {

    /** Below this a picture has little to do with the words. Set by eye on 290 test pictures. */
    private const val MATCH = 0.35f

    const val MAX_RESULTS = 200

    /** The items that fit [words], closest first. */
    fun rank(words: ByteArray, items: List<MediaItem>, traits: Map<Long, Traits>): List<MediaItem> =
        items
            .mapNotNull { item -> traits[item.id]?.let { item to Meaning.likeness(words, it.meaning) } }
            .filter { it.second >= MATCH }
            .sortedByDescending { it.second }
            .take(MAX_RESULTS)
            .map { it.first }
}
