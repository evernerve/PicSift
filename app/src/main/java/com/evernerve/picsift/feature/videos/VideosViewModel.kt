package com.evernerve.picsift.feature.videos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.evernerve.picsift.AppContainer
import com.evernerve.picsift.data.TrashManager
import com.evernerve.picsift.data.repository.DecisionRepository
import com.evernerve.picsift.data.repository.MediaRepository
import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.feature.summary.CommitResult
import com.evernerve.picsift.feature.summary.TrashRun
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.YearMonth

data class VideosUiState(
    val loading: Boolean = true,
    /** Largest first, without the ones that were kept. */
    val videos: List<MediaItem> = emptyList(),
    /** Ids marked to go. The same mark a swipe to the left makes. */
    val marked: Set<Long> = emptySet(),
    val committing: Boolean = false,
    val lastResult: CommitResult? = null,
    val error: String? = null,
) {
    val toDelete: List<MediaItem> get() = videos.filter { it.id in marked }

    /** The next one nobody has decided on, going down the list from [id] and starting over at the end. */
    fun nextAfter(id: Long): MediaItem? {
        val at = videos.indexOfFirst { it.id == id }
        return (videos.drop(at + 1) + videos.take(at.coerceAtLeast(0))).firstOrNull { it.id !in marked }
    }
}

/**
 * Every video on the phone, whatever month it is from.
 *
 * Decisions go into the same ledger as the swipes, so a video kept here is done in its month as well,
 * and one marked in its month is already marked here.
 */
class VideosViewModel(
    private val media: MediaRepository,
    private val decisions: DecisionRepository,
    trash: TrashManager,
) : ViewModel() {

    private val loading = MutableStateFlow(true)
    private val videos = MutableStateFlow<List<MediaItem>>(emptyList())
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

    val state: StateFlow<VideosUiState> =
        combine(
            combine(loading, videos) { l, v -> l to v },
            decisions.decisionsByMonth(),
            trashRun.running,
            lastResult,
            error,
        ) { (loading, videos), ledger, committing, result, error ->
            val all = ledger.values.flatMap { it.entries }.associate { it.key to it.value }
            VideosUiState(
                loading = loading,
                videos = videos.filter { all[it.id] != Decision.KEEP },
                marked = videos.map { it.id }.filterTo(mutableSetOf()) { all[it] == Decision.DELETE },
                committing = committing,
                lastResult = result,
                error = error,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = VideosUiState(),
        )

    /** Reads the gallery afresh each time the screen is opened; this view model outlives it. */
    fun reload() {
        if (trashRun.running.value) return
        lastResult.value = null
        error.value = null
        viewModelScope.launch { read() }
    }

    private suspend fun read() {
        val gallery = media.gallery()
        months = gallery.monthsInOrder.flatMap { (month, items) -> items.map { it.id to month } }.toMap()
        videos.value = gallery.videosToClear(decisions.decisionsByMonth().first())
        loading.value = false
    }

    fun mark(item: MediaItem) = record(item, Decision.DELETE)

    fun keep(item: MediaItem) = record(item, Decision.KEEP)

    fun takeBack(id: Long) {
        viewModelScope.launch { decisions.forget(id) }
    }

    private fun record(item: MediaItem, decision: Decision) {
        viewModelScope.launch { decisions.record(item, months[item.id], decision) }
    }

    fun commit() {
        error.value = null
        lastResult.value = null
        trashRun.start(state.value.toDelete)
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            VideosViewModel(container.media, container.decisions, container.trash) as T
    }
}
