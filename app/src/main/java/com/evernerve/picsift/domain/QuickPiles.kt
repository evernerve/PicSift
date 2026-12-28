package com.evernerve.picsift.domain

import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.domain.model.MediaType

/** Things that are often quick to let go of. An item is only ever in the first pile that fits. */
enum class Pile(val label: String, val line: String) {
    SCREENSHOTS("Screenshots", "Most of them had one job."),
    CHATS("From chats", "Saved by your messengers."),
    COPIES("Exact copies", "Identical to the last byte. One of each stays in your gallery."),
    BLURRY("Blurry and dark", "Nothing in them is sharp, or there is hardly any light."),
    RECEIPTS("Receipts and tickets", "Paper that may be finished with."),
    MEMES("Memes", "Funny once."),
}

object QuickPiles {

    private const val SURE = 0.7f

    /**
     * Sorts everything that is still up for a decision. Favourites and photos that were kept are
     * left alone. Marked ones stay in their pile, so the mark can be taken back.
     *
     * @param hashes fingerprints of whole files, for the few that share their size with another.
     */
    fun sort(
        items: List<MediaItem>,
        traits: Map<Long, Traits>,
        hashes: Map<Long, String>,
        decisions: Map<Long, Decision>,
    ): Map<Pile, List<MediaItem>> {
        val copies = spareCopies(items, hashes, decisions)
        return items
            .filter { !it.isFavorite && decisions[it.id] != Decision.KEEP }
            .mapNotNull { item -> pileOf(item, traits[item.id], item.id in copies)?.let { it to item } }
            .groupBy({ it.first }, { it.second })
    }

    private fun pileOf(item: MediaItem, traits: Traits?, isCopy: Boolean): Pile? = when {
        isCopy -> Pile.COPIES
        item.isScreenshot -> Pile.SCREENSHOTS
        item.type == MediaType.IMAGE && traits != null && traits.receipt >= SURE -> Pile.RECEIPTS
        item.type == MediaType.IMAGE && traits != null && traits.meme >= SURE -> Pile.MEMES
        item.isFromChat -> Pile.CHATS
        item.type == MediaType.IMAGE && traits != null &&
            (traits.sharpness < Sharpness.BLURRY || traits.highlights < Sharpness.DARK) -> Pile.BLURRY
        else -> null
    }

    /**
     * All but one of every set of identical files. The one that stays is a photo that was kept or is
     * a favourite if there is one, never one that is marked to go, and otherwise the oldest entry.
     */
    fun spareCopies(
        items: List<MediaItem>,
        hashes: Map<Long, String>,
        decisions: Map<Long, Decision>,
    ): Set<Long> = items
        .filter { it.id in hashes }
        .groupBy { hashes.getValue(it.id) }
        .values
        .flatMap { same ->
            same.sortedWith(
                compareByDescending<MediaItem> { decisions[it.id] == Decision.KEEP }
                    .thenByDescending { it.isFavorite }
                    .thenBy { decisions[it.id] == Decision.DELETE }
                    .thenBy { it.id }
            ).drop(1)
        }
        .mapTo(mutableSetOf()) { it.id }
}
