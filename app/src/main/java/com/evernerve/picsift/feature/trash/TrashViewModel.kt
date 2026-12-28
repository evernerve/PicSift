package com.evernerve.picsift.feature.trash

import android.app.PendingIntent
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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TrashUiState(
    val loading: Boolean = true,
    val items: List<MediaItem> = emptyList(),
    /** Ids marked to come back. */
    val marked: Set<Long> = emptySet(),
    /** What became of the last try, in words. */
    val message: String? = null,
)

/** Everything in Android's trash, and the way back out of it. */
class TrashViewModel(
    private val media: MediaRepository,
    private val decisions: DecisionRepository,
    private val trash: TrashManager,
) : ViewModel() {

    private val _state = MutableStateFlow(TrashUiState())
    val state: StateFlow<TrashUiState> = _state

    private val _pendingIntent = MutableStateFlow<PendingIntent?>(null)
    val pendingIntent: StateFlow<PendingIntent?> = _pendingIntent

    private var requested: List<MediaItem> = emptyList()
    private var queue: List<List<MediaItem>> = emptyList()
    private var allowed = false

    fun reload() {
        viewModelScope.launch { read() }
    }

    private suspend fun read() {
        val items = trash.contents()
        val ids = items.mapTo(HashSet()) { it.id }
        _state.update { it.copy(loading = false, items = items, marked = it.marked.intersect(ids)) }
    }

    fun toggle(item: MediaItem) = _state.update {
        it.copy(marked = if (item.id in it.marked) it.marked - item.id else it.marked + item.id, message = null)
    }

    /** Marks everything, or nothing once everything is marked. */
    fun markAll() = _state.update { state ->
        val all = state.items.mapTo(HashSet()) { it.id }
        state.copy(marked = if (state.marked == all) emptySet() else all, message = null)
    }

    fun bringBack() {
        requested = _state.value.items.filter { it.id in _state.value.marked }
        allowed = false
        queue = trash.batches(requested)
        _state.update { it.copy(message = null) }
        askNext()
    }

    private fun askNext() {
        val next = queue.firstOrNull() ?: return
        queue = queue.drop(1)
        runCatching { trash.restoreRequest(next) }
            .onSuccess { _pendingIntent.value = it }
            .onFailure { e -> _state.update { it.copy(message = "That did not work: ${e.message}") } }
    }

    fun onIntentLaunched() {
        _pendingIntent.value = null
    }

    fun onBatchResult(allowed: Boolean) {
        this.allowed = this.allowed || allowed
        if (queue.isNotEmpty()) askNext() else finish()
    }

    /** As with deleting, only MediaStore knows what really happened. */
    private fun finish() {
        val asked = requested
        requested = emptyList()
        viewModelScope.launch {
            val gallery = media.gallery(forceRefresh = true)
            val back = asked.filter { it.id in gallery.monthOf }
            // Kept, because bringing it back is a decision. Otherwise the old one would mark it to go again.
            decisions.recordTogether(back.map { Triple(it, gallery.monthOf[it.id], Decision.KEEP) })
            read()
            val left = asked.size - back.size
            _state.update {
                it.copy(
                    message = when {
                        left == 0 -> null
                        allowed -> "Android could not bring back $left of them."
                        else -> "Still in the trash, because Android's question was not answered with Allow."
                    },
                )
            }
        }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            TrashViewModel(container.media, container.decisions, container.trash) as T
    }
}
