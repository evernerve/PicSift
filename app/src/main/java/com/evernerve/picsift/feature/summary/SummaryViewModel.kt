package com.evernerve.picsift.feature.summary

import android.app.PendingIntent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.evernerve.picsift.AppContainer
import com.evernerve.picsift.data.TrashManager
import com.evernerve.picsift.data.repository.DecisionRepository
import com.evernerve.picsift.data.repository.MediaRepository
import com.evernerve.picsift.domain.model.MediaItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.YearMonth

data class SummaryUiState(
    val condemned: List<MediaItem> = emptyList(),
    val committing: Boolean = false,
    /** Set once a run finishes, so the screen can report what actually happened. */
    val lastResult: CommitResult? = null,
    val error: String? = null,
) {
    val totalBytes: Long get() = condemned.sumOf { it.sizeBytes }
    val isEmpty: Boolean get() = condemned.isEmpty()
}

data class CommitResult(
    val requested: Int,
    val trashed: Int,
) {
    val keptBack: Int get() = (requested - trashed).coerceAtLeast(0)
    val partial: Boolean get() = keptBack > 0
}

class SummaryViewModel(
    private val month: YearMonth?,
    private val media: MediaRepository,
    private val decisions: DecisionRepository,
    private val trash: TrashManager,
) : ViewModel() {

    private val monthItems = MutableStateFlow<List<MediaItem>>(emptyList())
    private val committing = MutableStateFlow(false)
    private val lastResult = MutableStateFlow<CommitResult?>(null)
    private val error = MutableStateFlow<String?>(null)

    /** Batches still to be confirmed in this commit run. */
    private var queue: List<List<MediaItem>> = emptyList()
    private var requestedIds: List<Long> = emptyList()

    /**
     * The next system confirmation to show, or null when there is nothing pending.
     *
     * Exposed as state rather than delivered through a callback so the UI can simply observe it.
     * The alternative — handing the view model a lambda that launches the dialog — needs that
     * lambda to reference the launcher that is itself defined by the callback, which is circular.
     */
    private val _pendingIntent = MutableStateFlow<PendingIntent?>(null)
    val pendingIntent: StateFlow<PendingIntent?> = _pendingIntent

    val state: StateFlow<SummaryUiState> =
        combine(
            monthItems,
            decisions.pendingDeletionIds(month),
            committing,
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
        if (committing.value) return
        lastResult.value = null
        error.value = null
        viewModelScope.launch {
            monthItems.value = media.gallery().itemsFor(month)
        }
    }

    fun rescue(item: MediaItem) {
        viewModelScope.launch { decisions.rescue(item, month) }
    }

    /** Starts a commit run. The first confirmation surfaces through [pendingIntent]. */
    fun beginCommit() {
        val items = state.value.condemned
        if (items.isEmpty() || committing.value) return

        error.value = null
        lastResult.value = null
        requestedIds = items.map { it.id }
        queue = trash.batches(items)
        committing.value = true
        dispatchNext()
    }

    private fun dispatchNext() {
        val next = queue.firstOrNull()
        if (next == null) {
            finish()
            return
        }
        queue = queue.drop(1)
        runCatching { trash.trashRequest(next) }
            .onSuccess { _pendingIntent.value = it }
            .onFailure {
                error.value = "${it::class.java.simpleName}: ${it.message}"
                committing.value = false
                queue = emptyList()
            }
    }

    /** The UI has launched the dialog; clear it so it is not launched twice. */
    fun onIntentLaunched() {
        _pendingIntent.value = null
    }

    /**
     * Called after each system dialog closes, whatever the result code.
     *
     * The result code is deliberately not consulted. A cancelled dialog can still have trashed part
     * of a batch, and the user can deselect items inside it, so the only trustworthy answer comes
     * from asking MediaStore what is actually gone.
     */
    fun onBatchResult() {
        if (queue.isNotEmpty()) dispatchNext() else finish()
    }

    private fun finish() {
        viewModelScope.launch {
            try {
                val trashed = trash.confirmTrashed(requestedIds)
                decisions.markCommitted(trashed)
                // The gallery cache no longer matches reality, so the next read must re-scan.
                media.invalidate()
                lastResult.value = CommitResult(
                    requested = requestedIds.size,
                    trashed = trashed.size,
                )
                monthItems.value = media.gallery(forceRefresh = true).itemsFor(month)
            } catch (e: Exception) {
                error.value = "${e::class.java.simpleName}: ${e.message}"
            } finally {
                committing.value = false
                requestedIds = emptyList()
            }
        }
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
