package com.evernerve.picsift.feature.summary

import android.app.PendingIntent
import com.evernerve.picsift.data.TrashManager
import com.evernerve.picsift.data.repository.DecisionRepository
import com.evernerve.picsift.data.repository.MediaRepository
import com.evernerve.picsift.domain.model.MediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * One trip to Android's trash: the confirmations it takes, and the truth about what went.
 *
 * Shared by the review of a month and the list of big videos.
 */
class TrashRun(
    private val scope: CoroutineScope,
    private val media: MediaRepository,
    private val decisions: DecisionRepository,
    private val trash: TrashManager,
    private val onError: (String) -> Unit,
    /** Called with a freshly scanned gallery behind it. */
    private val onDone: suspend (CommitResult) -> Unit,
) {
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running

    /** Batches still to be confirmed in this run. */
    private var queue: List<List<MediaItem>> = emptyList()
    private var requested: List<MediaItem> = emptyList()
    private var allowed = false

    /**
     * The next system confirmation to show, or null when there is nothing pending.
     *
     * Exposed as state rather than delivered through a callback so the UI can simply observe it.
     * The alternative — handing the view model a lambda that launches the dialog — needs that
     * lambda to reference the launcher that is itself defined by the callback, which is circular.
     */
    private val _pendingIntent = MutableStateFlow<PendingIntent?>(null)
    val pendingIntent: StateFlow<PendingIntent?> = _pendingIntent

    /** The first confirmation surfaces through [pendingIntent]. */
    fun start(items: List<MediaItem>) {
        if (items.isEmpty() || _running.value) return
        requested = items
        allowed = false
        queue = trash.batches(items)
        _running.value = true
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
                onError("${it::class.java.simpleName}: ${it.message}")
                _running.value = false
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
     * [allowed] never decides what is gone. A cancelled dialog can still have trashed part of a
     * batch, and Android reports success even for files it failed to move, so the only trustworthy
     * answer comes from asking MediaStore. It only tells the two reasons for a leftover apart.
     */
    fun onBatchResult(allowed: Boolean) {
        this.allowed = this.allowed || allowed
        if (queue.isNotEmpty()) dispatchNext() else finish()
    }

    /**
     * Ends a run whose dialog is gone without an answer, which happens when something else, such as
     * a notification, opened the app over it. Otherwise the button would stay switched off for good.
     */
    fun recover() {
        if (!_running.value) return
        queue = emptyList()
        _pendingIntent.value = null
        finish()
    }

    private fun finish() {
        scope.launch {
            try {
                val ids = requested.map { it.id }
                var trashed = trash.confirmTrashed(ids)
                // Some phones may still be moving files when the question closes.
                var checks = 0
                while (allowed && trashed.size < ids.size && checks++ < 5) {
                    delay(400)
                    trashed = trash.confirmTrashed(ids)
                }
                decisions.markCommitted(trashed)
                // The gallery cache no longer matches reality, so it has to be read again.
                media.gallery(forceRefresh = true)
                onDone(
                    CommitResult(
                        requested = requested.size,
                        trashed = trashed.size,
                        bytes = requested.filter { it.id in trashed }.sumOf { it.sizeBytes },
                        allowed = allowed,
                        stuckIn = requested.filter { it.id !in trashed }.map { it.folder.trimEnd('/') }.distinct().take(2),
                    )
                )
            } catch (e: Exception) {
                onError("${e::class.java.simpleName}: ${e.message}")
            } finally {
                _running.value = false
            }
        }
    }
}
