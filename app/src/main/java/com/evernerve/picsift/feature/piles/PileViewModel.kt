package com.evernerve.picsift.feature.piles

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.evernerve.picsift.AppContainer
import com.evernerve.picsift.data.TrashManager
import com.evernerve.picsift.data.repository.DecisionRepository
import com.evernerve.picsift.data.repository.InsightsRepository
import com.evernerve.picsift.data.repository.MediaRepository
import com.evernerve.picsift.domain.Pile
import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.feature.summary.CommitResult
import com.evernerve.picsift.feature.summary.TrashRun
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.YearMonth

data class PileUiState(
    val loading: Boolean = true,
    val items: List<MediaItem> = emptyList(),
    /** Ids marked to go. The same mark a swipe to the left makes. */
    val marked: Set<Long> = emptySet(),
    val committing: Boolean = false,
    val lastResult: CommitResult? = null,
    val error: String? = null,
) {
    val toDelete: List<MediaItem> get() = items.filter { it.id in marked }
}

/** A grid of things to clear in one go: one of the quick piles, or a list chosen elsewhere. */
class PileViewModel(
    /** Null for a list of [ids]. */
    private val pile: Pile?,
    private val ids: List<Long>,
    private val media: MediaRepository,
    private val decisions: DecisionRepository,
    private val insights: InsightsRepository,
    trash: TrashManager,
) : ViewModel() {

    private val items = MutableStateFlow<List<MediaItem>?>(null)
    private val lastResult = MutableStateFlow<CommitResult?>(null)
    private val error = MutableStateFlow<String?>(null)
    private var months: Map<Long, YearMonth?> = emptyMap()

    val trashRun = TrashRun(
        scope = viewModelScope,
        media = media,
        decisions = decisions,
        trash = trash,
        onError = { error.value = it },
        onDone = {
            lastResult.value = it
            read()
        },
    )

    val state: StateFlow<PileUiState> =
        combine(
            items,
            decisions.decisionsByMonth(),
            trashRun.running,
            lastResult,
            error,
        ) { items, ledger, committing, result, error ->
            val shown = items.orEmpty()
            val marked = ledger.values.flatMapTo(HashSet()) { month ->
                month.filterValues { it == Decision.DELETE }.keys
            }
            PileUiState(
                loading = items == null,
                items = shown,
                marked = shown.map { it.id }.filterTo(mutableSetOf()) { it in marked },
                committing = committing,
                lastResult = result,
                error = error,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = PileUiState(),
        )

    /** Reads the pile afresh each time the screen is opened; this view model outlives it. */
    fun reload() {
        lastResult.value = null
        error.value = null
        // Only a dialog that never answered can still be running when the screen opens.
        trashRun.recover()
        viewModelScope.launch { read() }
    }

    private suspend fun read() {
        val gallery = media.gallery()
        months = gallery.monthOf
        items.value = if (pile != null) {
            insights.piles()[pile].orEmpty()
        } else {
            gallery.items.associateBy { it.id }.let { all -> ids.mapNotNull(all::get) }
        }
    }

    fun mark(item: MediaItem) = markAll(listOf(item))

    fun markAll(items: List<MediaItem>) {
        viewModelScope.launch {
            decisions.recordTogether(items.map { Triple(it, months[it.id], Decision.DELETE) })
        }
    }

    fun takeBack(items: List<MediaItem>) {
        viewModelScope.launch { items.forEach { decisions.forget(it.id) } }
    }

    /** Keeps what Android would not move, so it does not stand in the way. */
    fun leaveLeftovers() {
        val items = state.value.toDelete
        viewModelScope.launch {
            decisions.recordTogether(items.map { Triple(it, months[it.id], Decision.KEEP) })
            if (lastResult.value?.trashed == 0) lastResult.value = null
        }
    }

    fun commit() {
        error.value = null
        lastResult.value = null
        trashRun.start(state.value.toDelete)
    }

    class Factory(
        private val container: AppContainer,
        private val pile: Pile?,
        private val ids: List<Long> = emptyList(),
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            PileViewModel(
                pile,
                ids,
                container.media,
                container.decisions,
                container.insights,
                container.trash,
            ) as T
    }
}
