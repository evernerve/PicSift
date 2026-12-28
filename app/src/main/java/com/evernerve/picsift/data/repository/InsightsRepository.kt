package com.evernerve.picsift.data.repository

import android.content.Context
import com.evernerve.picsift.data.db.FingerprintEntity
import com.evernerve.picsift.data.db.TraitsDao
import com.evernerve.picsift.data.db.TraitsEntity
import com.evernerve.picsift.data.vision.PictureReader
import com.evernerve.picsift.data.vision.WordModel
import com.evernerve.picsift.domain.Meaning
import com.evernerve.picsift.domain.PictureSearch
import com.evernerve.picsift.domain.Pile
import com.evernerve.picsift.domain.QuickPiles
import com.evernerve.picsift.domain.ShotGroup
import com.evernerve.picsift.domain.SimilarShots
import com.evernerve.picsift.domain.Taste
import com.evernerve.picsift.domain.Traits
import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** How far the background scan has come. */
data class ScanProgress(val done: Int, val total: Int) {
    val running: Boolean get() = done < total
}

/**
 * What the app knows about the pictures themselves, and what follows from it.
 *
 * Everything here is a suggestion. Nothing in this class ever marks or deletes a photo.
 */
class InsightsRepository(
    private val context: Context,
    private val dao: TraitsDao,
    private val media: MediaRepository,
    private val decisions: DecisionRepository,
) {
    private val _progress = MutableStateFlow(ScanProgress(0, 0))
    val progress: StateFlow<ScanProgress> = _progress

    private val loading = Mutex()
    private val scanning = Mutex()
    private val learning = Mutex()
    private val searching = Mutex()
    private val words by lazy { WordModel(context) }
    private var taste: Taste? = null
    private var learnedFrom = -RELEARN_AFTER
    private var loaded = false
    private val traits = ConcurrentHashMap<Long, Traits>()
    private val hashes = ConcurrentHashMap<Long, String>()

    private suspend fun known(): Map<Long, Traits> {
        loading.withLock {
            if (!loaded) {
                dao.all().forEach { row -> row.toTraits()?.let { traits[row.mediaId] = it } }
                dao.fingerprints().forEach { hashes[it.mediaId] = it.hash }
                loaded = true
            }
        }
        return traits
    }

    /**
     * Looks at everything that is new since the last time, newest first. Stopping it halfway loses
     * nothing: what has been looked at is saved as it goes.
     */
    suspend fun scan() = scanning.withLock {
        withContext(Dispatchers.Default) {
            known()
            val items = media.gallery().items
            val rows = dao.all().associateBy { it.mediaId }
            val todo = items.filter { item -> rows[item.id]?.isStillAbout(item) != true }
            _progress.value = ScanProgress(items.size - todo.size, items.size)
            if (todo.isNotEmpty()) {
                PictureReader(context).use { reader ->
                    todo.chunked(BATCH).forEach { batch ->
                        val read = batch.map {
                            currentCoroutineContext().ensureActive()
                            reader.read(it)
                        }
                        dao.save(read)
                        read.forEach { row ->
                            val found = row.toTraits()
                            if (found == null) traits.remove(row.mediaId) else traits[row.mediaId] = found
                        }
                        _progress.value = _progress.value.let { it.copy(done = it.done + batch.size) }
                    }
                }
            }
            findCopies(items)
            forgetMissing(items, rows.keys)
        }
    }

    private fun TraitsEntity.isStillAbout(item: MediaItem) =
        sizeBytes == item.sizeBytes && modifiedSec == (item.dateModifiedSec ?: 0L)

    /** Only files of the same size can be the same, so only those are read in full. */
    private suspend fun findCopies(items: List<MediaItem>) {
        val rows = dao.fingerprints().associateBy { it.mediaId }
        items.filter { it.sizeBytes > 0 }
            .groupBy { it.sizeBytes }
            .values
            .filter { it.size > 1 }
            .flatten()
            .filter { item ->
                rows[item.id]?.let { it.sizeBytes == item.sizeBytes && it.modifiedSec == (item.dateModifiedSec ?: 0L) } != true
            }
            .forEach { item ->
                currentCoroutineContext().ensureActive()
                val hash = PictureReader.fingerprint(context, item) ?: return@forEach
                dao.saveFingerprint(FingerprintEntity(item.id, item.sizeBytes, item.dateModifiedSec ?: 0L, hash))
                hashes[item.id] = hash
            }
    }

    /** Photos that left the phone without a decision here have nothing to teach. */
    private suspend fun forgetMissing(items: List<MediaItem>, scanned: Set<Long>) {
        val present = items.mapTo(HashSet()) { it.id }
        val missing = (scanned - present - decided().keys).toList()
        missing.chunked(500).forEach { dao.delete(it) }
        missing.forEach { traits.remove(it) }
        val gone = hashes.keys.filter { it !in present }
        gone.chunked(500).forEach { dao.deleteFingerprints(it) }
        gone.forEach { hashes.remove(it) }
    }

    private suspend fun decided(): Map<Long, Decision> =
        decisions.decisionsByMonth().first().values.fold(HashMap()) { all, month -> all.apply { putAll(month) } }

    /** The groups of similar shots among [items] that nobody has decided on yet. */
    suspend fun similarShots(items: List<MediaItem>): List<ShotGroup> = withContext(Dispatchers.Default) {
        val decided = decided()
        SimilarShots.find(
            items = items.filter { decided[it.id] == null || decided[it.id] == Decision.SKIP },
            traits = known(),
            nowMs = System.currentTimeMillis(),
        ).map { SimilarShots.rank(it, traits) }.filter { it.bin.isNotEmpty() }
    }

    suspend fun piles(): Map<Pile, List<MediaItem>> = withContext(Dispatchers.Default) {
        QuickPiles.sort(media.gallery().items, known(), hashes, decided())
    }

    /** How likely each of [items] is to be deleted, or null while there is too little to go on. */
    suspend fun chancesOfDelete(items: List<MediaItem>): Map<Long, Float>? = withContext(Dispatchers.Default) {
        val known = known()
        val taste = learning.withLock {
            val latest = decisions.latest(LEARN_FROM)
            // Learning takes a moment, and a handful of new swipes does not change someone's taste.
            if (latest.size < learnedFrom || latest.size >= learnedFrom + RELEARN_AFTER) {
                taste = Taste.learn(latest, known)
                learnedFrom = latest.size
            }
            taste
        } ?: return@withContext null
        items.mapNotNull { item -> known[item.id]?.let { item.id to taste.chanceOfDelete(it) } }.toMap()
    }

    /** The photos and videos nobody has decided on that fit a description, closest first. */
    suspend fun search(phrase: String): List<MediaItem> = withContext(Dispatchers.Default) {
        val meaning = searching.withLock { Meaning.pack(words.meaningOf("a photo of $phrase")) }
        val decided = decided()
        PictureSearch.rank(
            words = meaning,
            items = media.gallery().items.filter { decided[it.id] == null || decided[it.id] == Decision.SKIP },
            traits = known(),
        )
    }

    private companion object {
        const val BATCH = 16
        const val LEARN_FROM = 5_000
        const val RELEARN_AFTER = 25
    }
}
