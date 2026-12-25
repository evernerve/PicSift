package com.evernerve.picsift.feature.months

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.evernerve.picsift.AppContainer
import com.evernerve.picsift.core.session.SessionSettings
import com.evernerve.picsift.data.repository.DecisionRepository
import com.evernerve.picsift.data.repository.Gallery
import com.evernerve.picsift.data.repository.MediaRepository
import com.evernerve.picsift.domain.MonthProgress
import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.MediaFilter
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.domain.model.MonthSort
import com.evernerve.picsift.domain.stableSample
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
    val isStarted: Boolean get() = decided > 0 || skipped > 0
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
    val filter: MediaFilter = MediaFilter.ALL,
    val sort: MonthSort = MonthSort.NEWEST,
    val privacy: Boolean = false,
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
    val completedCount: Int get() = cards.count { it.isComplete }
}

class MonthsViewModel(
    private val media: MediaRepository,
    decisions: DecisionRepository,
    private val session: SessionSettings,
) : ViewModel() {

    private val gallery = MutableStateFlow(Gallery.Empty)
    private val loading = MutableStateFlow(true)
    private val error = MutableStateFlow<String?>(null)
    private val showCompleted = MutableStateFlow(true)

    /**
     * Filtering is its own stage so it runs when the gallery or the filter changes, and not on every
     * decision. Folded into the main combine it would re-scan fourteen thousand items each time a
     * card was swiped, purely to redraw a progress bar.
     */
    private val visibleGallery: StateFlow<Gallery> =
        combine(gallery, session.filter) { gallery, filter -> gallery.filtered(filter) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Gallery.Empty)

    val state: StateFlow<MonthsUiState> =
        combine(
            visibleGallery,
            decisions.decisionsByMonth(),
            combine(loading, error, showCompleted) { l, e, s -> Triple(l, e, s) },
            combine(session.filter, session.sort, session.privacy) { f, s, p -> Triple(f, s, p) },
        ) { gallery, ledger, flags, prefs ->
            val (loading, error, showCompleted) = flags
            val (filter, sort, privacy) = prefs
            MonthsUiState(
                loading = loading,
                cards = gallery.toCards(ledger).sortedBy(sort),
                totalItems = gallery.totalItems,
                totalBytes = gallery.totalBytes,
                scanMillis = gallery.scanMillis,
                showCompleted = showCompleted,
                filter = filter,
                sort = sort,
                privacy = privacy,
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
                error.value = "${e::class.java.simpleName}: ${e.message}"
            } finally {
                loading.value = false
            }
        }
    }

    fun toggleShowCompleted() {
        showCompleted.value = !showCompleted.value
    }

    fun setFilter(filter: MediaFilter) = session.setFilter(filter)

    fun cycleSort() = session.cycleSort()

    fun togglePrivacy() = session.togglePrivacy()

    /**
     * Undated always sorts last, whichever mode is active. It is the least useful group to start on,
     * and letting it jump to the top of a size-sorted grid would make the app look broken.
     */
    private fun List<MonthCard>.sortedBy(sort: MonthSort): List<MonthCard> = when (sort) {
        MonthSort.NEWEST -> this
        MonthSort.LARGEST -> sortedWith(
            compareBy<MonthCard> { it.isUndated }.thenByDescending { it.totalBytes }
        )
    }

    private fun Gallery.toCards(ledger: Map<String, Map<Long, Decision>>): List<MonthCard> =
        buckets.map { bucket ->
            val key = DecisionRepository.monthKey(bucket.yearMonth)
            val p = MonthProgress.of(itemsFor(bucket.yearMonth), ledger[key].orEmpty())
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
                // Sampled across the month, seeded from the key so the choice is stable: an unseeded
                // sample would reshuffle thumbnails on every recomposition and after every rescan.
                previews = itemsFor(bucket.yearMonth).stableSample(count = 4, seed = key.hashCode()),
            )
        }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            MonthsViewModel(container.media, container.decisions, container.session) as T
    }
}
