package com.evernerve.picsift.feature.summary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.evernerve.picsift.AppContainer
import com.evernerve.picsift.data.TrashManager
import com.evernerve.picsift.data.repository.DecisionRepository
import com.evernerve.picsift.data.repository.MediaRepository
import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.MediaItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.YearMonth

class SummaryViewModel(
    private val month: YearMonth?,
    private val media: MediaRepository,
    private val decisions: DecisionRepository,
    trash: TrashManager,
) : ViewModel() {

    private val monthItems = MutableStateFlow<List<MediaItem>>(emptyList())
    private val lastResult = MutableStateFlow<CommitResult?>(null)
    private val error = MutableStateFlow<String?>(null)

    val trashRun = TrashRun(
        scope = viewModelScope,
        media = media,
        decisions = decisions,
        trash = trash,
        onError = { error.value = it },
        onDone = {
            lastResult.value = it
            monthItems.value = media.gallery().itemsFor(month)
        },
    )

    val state: StateFlow<SummaryUiState> =
        combine(
            monthItems,
            decisions.pendingDeletionIds(month),
            trashRun.running,
            lastResult,
            error,
        ) { items, pendingIds, committing, result, error ->
            SummaryUiState(
                // Driven by the ledger, filtered against the live gallery: an item deleted in
                // another app is gone from MediaStore but still has a row here, and offering to
                // trash something that no longer exists would fail confusingly.
                condemned = items.filter { it.id in pendingIds },
                committing = committing,
                lastResult = result,
                error = error,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SummaryUiState(),
        )

    /** Reads the month afresh each time the screen is opened; this view model outlives it. */
    fun reload() {
        lastResult.value = null
        error.value = null
        // Only a dialog that never answered can still be running when the screen opens.
        trashRun.recover()
        viewModelScope.launch {
            monthItems.value = media.gallery().itemsFor(month)
        }
    }

    fun rescue(item: MediaItem) {
        viewModelScope.launch { decisions.rescue(item, month) }
    }

    /** Takes a rescue back: the item returns to the pile. */
    fun condemn(item: MediaItem) {
        viewModelScope.launch { decisions.record(item, month, Decision.DELETE) }
    }

    /** Keeps what Android would not move, so the month can be finished. */
    fun leaveLeftovers() {
        val items = state.value.condemned
        viewModelScope.launch {
            decisions.recordTogether(items.map { Triple(it, month, Decision.KEEP) })
            if (lastResult.value?.trashed == 0) lastResult.value = null
        }
    }

    /** Sends the pile to the trash. */
    fun beginCommit() {
        if (trashRun.running.value) return
        error.value = null
        lastResult.value = null
        trashRun.start(state.value.condemned)
    }

    class Factory(
        private val month: YearMonth?,
        private val container: AppContainer,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            SummaryViewModel(month, container.media, container.decisions, container.trash) as T
    }
}
