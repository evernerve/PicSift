package com.evernerve.picsift.feature.sweep

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.evernerve.picsift.AppContainer
import com.evernerve.picsift.core.prefs.AppPrefs
import com.evernerve.picsift.core.session.SessionSettings
import com.evernerve.picsift.data.FrameExtractor
import com.evernerve.picsift.data.repository.DecisionRepository
import com.evernerve.picsift.data.repository.InsightsRepository
import com.evernerve.picsift.data.repository.MediaRepository
import com.evernerve.picsift.domain.ShotGroup
import com.evernerve.picsift.domain.SweepState
import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.EditKind
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.domain.model.MediaType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.YearMonth

class SweepViewModel(
    private val month: YearMonth?,
    /** Only these items, or null for all of the month. */
    private val only: List<Long>?,
    /** Whether [only] comes from all over the gallery. It is then shown in the order given. */
    private val anyMonth: Boolean,
    private val media: MediaRepository,
    private val decisions: DecisionRepository,
    private val insights: InsightsRepository,
    private val prefs: AppPrefs,
    private val frames: FrameExtractor,
    private val session: SessionSettings,
) : ViewModel() {

    /** Frames behind the trim scrubber for the item currently being trimmed. */
    private val _strip = MutableStateFlow<List<Bitmap>>(emptyList())
    val strip: StateFlow<List<Bitmap>> = _strip

    /** Transient message about a frame grab or a queued trim. Clears itself. */
    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice

    private var noticeJob: Job? = null

    private var stripJob: Job? = null

    /**
     * Photos gathered for a collage, in the order they were added.
     *
     * Session state rather than a database table: a collage is assembled and finished in one sitting,
     * and persisting a half-built one would mean deciding what a stale selection from three days ago
     * should do when its photos have since been deleted. It also stays consecutive by construction,
     * because the only way in is the button on the current card.
     */
    private val _collage = MutableStateFlow<List<MediaItem>>(emptyList())
    val collage: StateFlow<List<MediaItem>> = _collage

    /** Videos cannot go in a collage, and a photo cannot be added twice. */
    fun addToCollage(item: MediaItem) {
        if (item.type != MediaType.IMAGE) return
        if (_collage.value.any { it.id == item.id }) return
        _collage.value = _collage.value + item
        showNotice("Added to the collage")
    }

    fun removeFromCollage(id: Long) {
        _collage.value = _collage.value.filterNot { it.id == id }
    }

    fun clearCollage() {
        _collage.value = emptyList()
    }

    fun noticeCollageQueued(count: Int) {
        showNotice("Your collage of $count photos will be in the gallery shortly.")
    }

    /** Number of frames behind the scrubber. Twelve reads clearly at phone width. */
    private val stripFrameCount = 12

    fun loadStrip(item: MediaItem) {
        stripJob?.cancel()
        _strip.value = emptyList()
        stripJob = viewModelScope.launch {
            _strip.value = frames.stripFrames(item, stripFrameCount)
        }
    }

    fun clearStrip() {
        stripJob?.cancel()
        // Bitmaps here are decoded at 160px and there are a dozen of them, so this is not a leak
        // risk -- but holding them across a whole sweep session for a closed sheet is waste.
        _strip.value = emptyList()
    }

    fun grabFrame(item: MediaItem, atMs: Long) {
        viewModelScope.launch {
            val name = frames.grabFrame(item, atMs)
            showNotice(
                if (name != null) "Frame saved to Pictures/PicSift" else "Could not save that frame"
            )
        }
    }

    /**
     * Says what will happen, rather than showing a progress bar we cannot honestly drive.
     *
     * Tracking real export progress would mean observing WorkManager and plumbing per-job state into
     * this screen. That is worth doing, but a fabricated spinner would be worse than a clear
     * sentence — and the edited clip genuinely does surface by itself, in its own month.
     */
    fun noticeTrimQueued() = showNotice("Kept. The edited video will be in your gallery shortly.")

    private fun showNotice(text: String) {
        noticeJob?.cancel()
        _notice.value = text
        noticeJob = viewModelScope.launch {
            delay(3_500)
            _notice.value = null
        }
    }

    /** What there is to go through. Null until it has been read. */
    private class Queue(val items: List<MediaItem>, val groups: List<ShotGroup>, val chances: Map<Long, Float>?)

    private val queue = MutableStateFlow<Queue?>(null)
    private var months: Map<Long, YearMonth?> = emptyMap()

    /** Whether the photos that are likely to go come first. Only offered once [SweepState.chances] exist. */
    private val _likelyFirst = MutableStateFlow(prefs.likelyFirst)
    val likelyFirst: StateFlow<Boolean> = _likelyFirst

    /** Only a whole month can be put in another order. */
    private val canReorder = only == null

    fun monthOf(item: MediaItem): YearMonth? = if (anyMonth) months[item.id] else month
    private val focusedId = MutableStateFlow<Long?>(null)

    /**
     * Decisions applied instantly, ahead of the database.
     *
     * Without this, a swipe advanced the deck only after the write round-tripped through Room and
     * back out of its Flow — perhaps a couple of hundred milliseconds during which the next card
     * was still rendered as a dimmed background card and was not yet interactive. That reads as
     * the app being slow, and at swipe-per-second pace it dominates the experience.
     *
     * A `null` value means "explicitly cleared", which is what undo does. Overrides win over the
     * database because they are always at least as fresh; the database catches up moments later
     * and agrees. They are not pruned — the map holds at most one entry per item in one month,
     * and nothing else writes to this table.
     */
    private val optimistic = MutableStateFlow<Map<Long, Decision?>>(emptyMap())

    val state: StateFlow<SweepState> =
        combine(
            queue.filterNotNull(),
            combine(persistedDecisions(), decisions.editsFlow(month)) { d, e -> d to e },
            focusedId,
            optimistic,
        ) { queue, ledger, focused, overrides ->
            val (persisted, edits) = ledger
            SweepState(
                items = queue.items,
                decisions = persisted.applyOverrides(overrides),
                focusedId = focused,
                edits = edits,
                groups = queue.groups,
                chances = queue.chances,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SweepState.Empty,
        )

    private fun persistedDecisions(): Flow<Map<Long, Decision>> =
        if (!anyMonth) {
            decisions.decisionsFlow(month)
        } else {
            decisions.decisionsByMonth().map { ledger ->
                ledger.values.fold(HashMap()) { all, some -> all.apply { putAll(some) } }
            }
        }

    /**
     * Reads the month afresh. Called each time the screen is opened, not once at construction: this
     * view model outlives the screen, and the gallery or filter can change in between.
     */
    fun reload() {
        // Everything is in the database by now, and a choice may have been taken back elsewhere.
        optimistic.value = emptyMap()
        viewModelScope.launch {
            val gallery = media.gallery()
            months = gallery.monthOf
            val items = when {
                only != null && anyMonth -> gallery.items.associateBy { it.id }.let { all -> only.mapNotNull(all::get) }
                only != null -> gallery.itemsFor(month).filter { it.id in only }.inReviewOrder()
                // Same filter the grid used. Without this, tapping a month that reads "12 videos"
                // would open a queue of two hundred photos.
                else -> gallery.filtered(session.filter.value).itemsFor(month).inReviewOrder()
            }
            val groups = insights.similarShots(items)
            if (!canReorder) {
                queue.value = Queue(items, groups, chances = null)
                return@launch
            }
            // By date the photos can be shown right away. The other order has to wait for the guesses.
            if (!_likelyFirst.value) queue.value = Queue(items, groups, queue.value?.chances)
            show(Queue(items, groups, insights.chancesOfDelete(items)))
        }
    }

    fun setLikelyFirst(value: Boolean) {
        prefs.likelyFirst = value
        _likelyFirst.value = value
        focusedId.value = null
        queue.value?.let(::show)
        if (value) showNotice("Learned from your swipes. It stays on this phone.")
    }

    private fun show(new: Queue) {
        val dated = new.items.inReviewOrder()
        val chances = new.chances
        val items = if (_likelyFirst.value && chances != null) {
            dated.sortedByDescending { chances[it.id] ?: 0f }
        } else {
            dated
        }
        queue.value = Queue(items, new.groups, chances)
    }

    private fun List<MediaItem>.inReviewOrder() = SweepState.reviewOrder(this, nowMs = System.currentTimeMillis())

    val privacy: StateFlow<Boolean> = session.privacy

    fun togglePrivacy() = session.togglePrivacy()

    /**
     * Records a judgement on [item].
     *
     * Focus is cleared unconditionally. If the user had jumped back to revisit an earlier card,
     * deciding it must return them to the front of the queue rather than leaving them pinned to
     * a card they have already dealt with.
     */
    fun decide(item: MediaItem, decision: Decision, edit: EditKind? = null) {
        // Applied before the coroutine, so the deck advances on this frame rather than after a
        // database round-trip.
        optimistic.value = optimistic.value + (item.id to decision)
        focusedId.value = null
        viewModelScope.launch { decisions.record(item, monthOf(item), decision, edit) }
    }

    /** One judgement for a whole group: [keep] stays, the rest of [photos] is marked to go. */
    fun decideGroup(photos: List<MediaItem>, keep: Set<Long>) =
        decideTogether(photos.associateWith { if (it.id in keep) Decision.KEEP else Decision.DELETE })

    fun skipGroup(photos: List<MediaItem>) = decideTogether(photos.associateWith { Decision.SKIP })

    private fun decideTogether(decided: Map<MediaItem, Decision>) {
        optimistic.value = optimistic.value + decided.mapKeys { it.key.id }
        focusedId.value = null
        viewModelScope.launch {
            decisions.recordTogether(decided.map { (item, decision) -> Triple(item, monthOf(item), decision) })
        }
    }

    fun undo() {
        viewModelScope.launch {
            // The database decides *what* to undo, since it holds the timestamps that establish
            // which decision was last. Only then is the override cleared.
            val reverted = decisions.undoLast(month, only)
            if (reverted.isEmpty()) return@launch
            optimistic.value = optimistic.value + reverted.associateWith { null }
            // Undo pulls the card out of a pending collage as well. Leaving it in would mean a photo
            // you had just taken back still silently ending up in the finished image.
            reverted.forEach(::removeFromCollage)
            // Focus follows the undo: the reverted card returns to the top of the deck, so the
            // user sees the thing they just took back rather than landing somewhere unrelated.
            focusedId.value = reverted.first()
        }
    }

    /**
     * Forgets every decision in this month so it can be swept from scratch.
     *
     * Clearing the optimistic overrides is not tidying — it is required for correctness. Those
     * overrides only stand aside while the database holds a row for an item, so wiping the rows
     * would hand every one of them back its authority and instantly restore the decisions the user
     * just asked to discard. The month would appear to reset and then undo itself.
     *
     * Focus and any pending collage go too: both refer to a queue position that no longer means
     * anything once the month starts over.
     */
    fun resetMonth() {
        viewModelScope.launch {
            decisions.resetMonth(month)
            optimistic.value = emptyMap()
            focusedId.value = null
            _collage.value = emptyList()
            showNotice("This month starts over.")
        }
    }

    /** Jump to an already-judged item from the filmstrip to change its decision. */
    fun focus(item: MediaItem) {
        focusedId.value = item.id
    }

    fun clearFocus() {
        focusedId.value = null
    }

    /**
     * Applies an override only while the database has nothing to say about that item.
     *
     * An override exists purely to bridge the gap until a write lands. Once a row exists, the
     * database is the better source and the override must stand aside — otherwise it outlives its
     * purpose and starts masking later, legitimate changes.
     *
     * That is not hypothetical. Confirming a trim records KEEP so the card resolves immediately;
     * the export worker later upgrades that same item to DELETE once the trimmed file verifiably
     * exists. A permanently-winning override would hide that upgrade for the rest of the session,
     * and the item would quietly never reach the review pile.
     *
     * Undo still works because it deletes the row *and* sets a null override: with no row present
     * the override applies, and the item correctly returns to being unjudged.
     */
    private fun Map<Long, Decision>.applyOverrides(
        overrides: Map<Long, Decision?>,
    ): Map<Long, Decision> {
        if (overrides.isEmpty()) return this
        val merged = toMutableMap()
        overrides.forEach { (id, decision) ->
            if (containsKey(id)) return@forEach
            if (decision == null) merged.remove(id) else merged[id] = decision
        }
        return merged
    }

    class Factory(
        private val month: YearMonth?,
        private val container: AppContainer,
        private val only: List<Long>? = null,
        private val anyMonth: Boolean = false,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            SweepViewModel(
                month,
                only,
                anyMonth,
                container.media,
                container.decisions,
                container.insights,
                container.prefs,
                container.frames,
                container.session,
            ) as T
    }
}
