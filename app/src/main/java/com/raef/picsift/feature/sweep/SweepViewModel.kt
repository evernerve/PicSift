package com.raef.picsift.feature.sweep

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.raef.picsift.AppContainer
import com.raef.picsift.data.repository.DecisionRepository
import com.raef.picsift.data.repository.MediaRepository
import com.raef.picsift.domain.SweepState
import com.raef.picsift.domain.model.Decision
import com.raef.picsift.domain.model.MediaItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.YearMonth

class SweepViewModel(
    private val month: YearMonth?,
    private val media: MediaRepository,
    private val decisions: DecisionRepository,
) : ViewModel() {

    private val orderedItems = MutableStateFlow<List<MediaItem>>(emptyList())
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
            orderedItems,
            decisions.decisionsFlow(month),
            focusedId,
            optimistic,
        ) { items, persisted, focused, overrides ->
            SweepState(
                items = items,
                decisions = persisted.applyOverrides(overrides),
                focusedId = focused,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SweepState.Empty,
        )

    init {
        viewModelScope.launch {
            val gallery = media.gallery()
            orderedItems.value = SweepState.reviewOrder(
                items = gallery.itemsFor(month),
                nowMs = System.currentTimeMillis(),
            )
        }
    }

    /**
     * Records a judgement on [item].
     *
     * Focus is cleared unconditionally. If the user had jumped back to revisit an earlier card,
     * deciding it must return them to the front of the queue rather than leaving them pinned to
     * a card they have already dealt with.
     */
    fun decide(item: MediaItem, decision: Decision) {
        // Applied before the coroutine, so the deck advances on this frame rather than after a
        // database round-trip.
        optimistic.value = optimistic.value + (item.id to decision)
        focusedId.value = null
        viewModelScope.launch { decisions.record(item, month, decision) }
    }

    fun undo() {
        viewModelScope.launch {
            // The database decides *what* to undo, since it holds the timestamps that establish
            // which decision was last. Only then is the override cleared.
            val reverted = decisions.undoLast(month) ?: return@launch
            optimistic.value = optimistic.value + (reverted to null)
            // Focus follows the undo: the reverted card returns to the top of the deck, so the
            // user sees the thing they just took back rather than landing somewhere unrelated.
            focusedId.value = reverted
        }
    }

    /** Jump to an already-judged item from the filmstrip to change its decision. */
    fun focus(item: MediaItem) {
        focusedId.value = item.id
    }

    fun clearFocus() {
        focusedId.value = null
    }

    private fun Map<Long, Decision>.applyOverrides(
        overrides: Map<Long, Decision?>,
    ): Map<Long, Decision> {
        if (overrides.isEmpty()) return this
        val merged = toMutableMap()
        overrides.forEach { (id, decision) ->
            if (decision == null) merged.remove(id) else merged[id] = decision
        }
        return merged
    }

    class Factory(
        private val month: YearMonth?,
        private val container: AppContainer,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            SweepViewModel(month, container.media, container.decisions) as T
    }
}
