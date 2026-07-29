package com.raef.picsift.feature.months

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.raef.picsift.AppContainer
import com.raef.picsift.data.repository.DecisionRepository
import com.raef.picsift.data.repository.Gallery
import com.raef.picsift.data.repository.MediaRepository
import com.raef.picsift.data.repository.MonthProgress
import com.raef.picsift.domain.stableSample
import com.raef.picsift.domain.model.MediaItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.YearMonth

/** One card in the month grid. */
data class MonthCard(
    val month: YearMonth?,
    val key: String,
    val totalCount: Int,
    val imageCount: Int,
    val videoCount: Int,
    val totalBytes: Long,
    val decided: Int,
    val skipped: Int,
    val pendingDelete: Int,
    val pendingDeleteBytes: Long,
    /** Up to four items used for the card's thumbnail collage. */
    val previews: List<MediaItem>,
) {
    val isUndated: Boolean get() = month == null
    val isComplete: Boolean get() = totalCount > 0 && decided >= totalCount
    val progress: Float get() = if (totalCount == 0) 0f else decided.toFloat() / totalCount
    val remaining: Int get() = (totalCount - decided).coerceAtLeast(0)
}

data class MonthsUiState(
    val loading: Boolean = true,
    val cards: List<MonthCard> = emptyList(),
    val totalItems: Int = 0,
    val totalBytes: Long = 0L,
    val scanMillis: Long = 0L,
    val showCompleted: Boolean = true,
    val error: String? = null,
) {
    val visibleCards: List<MonthCard>
        get() = if (showCompleted) cards else cards.filterNot { it.isComplete }

    val overallProgress: Float
        get() {
            val total = cards.sumOf { it.totalCount }
            if (total == 0) return 0f
            return cards.sumOf { it.decided }.toFloat() / total
        }

    val reclaimableBytes: Long get() = cards.sumOf { it.pendingDeleteBytes }
}

class MonthsViewModel(
    private val media: MediaRepository,
    decisions: DecisionRepository,
) : ViewModel() {

    private val gallery = MutableStateFlow(Gallery.Empty)
    private val loading = MutableStateFlow(true)
    private val error = MutableStateFlow<String?>(null)
    private val showCompleted = MutableStateFlow(true)

    val state: StateFlow<MonthsUiState> =
        combine(
            gallery,
            decisions.progress(),
            loading,
            error,
            showCompleted,
        ) { gallery, progress, loading, error, showCompleted ->
            MonthsUiState(
                loading = loading,
                cards = gallery.toCards(progress),
                totalItems = gallery.totalItems,
                totalBytes = gallery.totalBytes,
                scanMillis = gallery.scanMillis,
                showCompleted = showCompleted,
                error = error,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = MonthsUiState(),
        )

    fun load(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            loading.value = true
            error.value = null
            try {
                gallery.value = media.gallery(forceRefresh = forceRefresh)
            } catch (e: Exception) {
                // Surfaced on screen, not swallowed: with no attached debugger this message is
                // the only diagnostic available.
                error.value = "${e::class.java.simpleName}: ${e.message}"
            } finally {
                loading.value = false
            }
        }
    }

    fun toggleShowCompleted() {
        showCompleted.value = !showCompleted.value
    }

    /**
     * Counts come from the pre-computed buckets rather than being recounted here, so the tally
     * logic has one tested implementation. This view model only joins them to the ledger and
     * picks thumbnails.
     */
    private fun Gallery.toCards(progress: Map<String, MonthProgress>): List<MonthCard> =
        buckets.map { bucket ->
            val key = DecisionRepository.monthKey(bucket.yearMonth)
            val p = progress[key] ?: MonthProgress()
            MonthCard(
                month = bucket.yearMonth,
                key = key,
                totalCount = bucket.totalCount,
                imageCount = bucket.imageCount,
                videoCount = bucket.videoCount,
                totalBytes = bucket.totalBytes,
                decided = p.decided,
                skipped = p.skipped,
                pendingDelete = p.pendingDelete,
                pendingDeleteBytes = p.pendingDeleteBytes,
                // Sampled across the whole month rather than taken from the front, so a tile
                // represents the month instead of just its first few files. Seeded from the month
                // key so the choice is stable: an unseeded sample would reshuffle the thumbnails
                // on every recomposition and after every rescan.
                previews = itemsFor(bucket.yearMonth).stableSample(count = 4, seed = key.hashCode()),
            )
        }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            MonthsViewModel(container.media, container.decisions) as T
    }
}
