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

    val state: StateFlow<SweepState> =
        combine(
            orderedItems,
            decisions.decisionsFlow(month),
            focusedId,
        ) { items, decided, focused ->
            SweepState(items = items, decisions = decided, focusedId = focused)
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
        viewModelScope.launch {
            decisions.record(item, month, decision)
            focusedId.value = null
        }
    }

    fun undo() {
        viewModelScope.launch {
            // Focus follows the undo: the reverted card becomes the one on top, so the user sees
            // the thing they just took back rather than being dropped somewhere unrelated.
            decisions.undoLast(month)?.let { focusedId.value = it }
        }
    }

    /** Jump to an already-judged item from the filmstrip to change its decision. */
    fun focus(item: MediaItem) {
        focusedId.value = item.id
    }

    fun clearFocus() {
        focusedId.value = null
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
