package com.evernerve.picsift.feature.videos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.evernerve.picsift.AppContainer
import com.evernerve.picsift.data.TrashManager
import com.evernerve.picsift.data.repository.DecisionRepository
import com.evernerve.picsift.data.repository.MediaRepository
import com.evernerve.picsift.domain.ShrinkOption
import com.evernerve.picsift.domain.VideoShrink
import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.feature.summary.CommitResult
import com.evernerve.picsift.feature.summary.TrashRun
import com.evernerve.picsift.work.ShrinkJobs
import com.evernerve.picsift.work.TrimExportWorker
import kotlinx.coroutines.flow.Flow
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
    /** Ids of the videos a smaller copy is being made of. */
    val shrinking: Set<Long> = emptySet(),
) {
    val toDelete: List<MediaItem> get() = videos.filter { it.id in marked }

    fun shrinkOptions(item: MediaItem): List<ShrinkOption> = VideoShrink.options(item, TrimExportWorker.hasHevc)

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
    private val shrinkJobs: Flow<ShrinkJobs>,
) : ViewModel() {

    private val loading = MutableStateFlow(true)
    private val videos = MutableStateFlow<List<MediaItem>>(emptyList())
    private val lastResult = MutableStateFlow<CommitResult?>(null)
    private val error = MutableStateFlow<String?>(null)
    private val shrinking = MutableStateFlow<Set<Long>>(emptySet())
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
            combine(lastResult, error) { r, e -> r to e },
            shrinking,
        ) { (loading, videos), ledger, committing, (result, error), shrinking ->
            val all = ledger.values.flatMap { it.entries }.associate { it.key to it.value }
            VideosUiState(
                loading = loading,
                videos = videos.filter { all[it.id] != Decision.KEEP },
                marked = videos.map { it.id }.filterTo(mutableSetOf()) { all[it] == Decision.DELETE },
                committing = committing,
                lastResult = result,
                error = error,
                shrinking = shrinking,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = VideosUiState(),
        )

    init {
        viewModelScope.launch {
            shrinkJobs.collect { jobs ->
                val finished = shrinking.value - jobs.running
                shrinking.value = jobs.running
                if (finished.isEmpty()) return@collect
                if (finished.any { it in jobs.failed }) {
                    error.value = "A smaller copy did not work out. The original is untouched."
                }
                // The copy is in the gallery now, and the original is marked.
                read()
            }
        }
    }

    /** Reads the gallery afresh each time the screen is opened; this view model outlives it. */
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
        videos.value = gallery.videosToClear(decisions.decisionsByMonth().first())
        loading.value = false
    }

    fun monthOf(item: MediaItem): YearMonth? = months[item.id]

    fun mark(item: MediaItem) = record(item, Decision.DELETE)

    fun keep(item: MediaItem) = record(item, Decision.KEEP)

    fun takeBack(id: Long) {
        viewModelScope.launch { decisions.forget(id) }
    }

    private fun record(item: MediaItem, decision: Decision) {
        viewModelScope.launch { decisions.record(item, months[item.id], decision) }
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

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            VideosViewModel(container.media, container.decisions, container.trash, container.shrinkJobs) as T
    }
}
