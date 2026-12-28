package com.evernerve.picsift.feature.months

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.evernerve.picsift.AppContainer
import com.evernerve.picsift.core.session.SessionSettings
import com.evernerve.picsift.data.repository.DailyRepository
import com.evernerve.picsift.data.repository.DailyState
import com.evernerve.picsift.data.repository.DecisionRepository
import com.evernerve.picsift.data.repository.Gallery
import com.evernerve.picsift.data.repository.InsightsRepository
import com.evernerve.picsift.data.repository.MediaRepository
import com.evernerve.picsift.domain.MonthProgress
import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.MediaFilter
import com.evernerve.picsift.domain.model.MonthSort
import com.evernerve.picsift.domain.stableSample
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MonthsViewModel(
    private val media: MediaRepository,
    decisions: DecisionRepository,
    private val daily: DailyRepository,
    private val insights: InsightsRepository,
    private val session: SessionSettings,
) : ViewModel() {

    private val gallery = MutableStateFlow(Gallery.Empty)
    private val loading = MutableStateFlow(true)
    private val error = MutableStateFlow<String?>(null)
    private val insightCards = MutableStateFlow<InsightCards?>(null)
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
            combine(daily.state, insightCards) { d, i -> d to i },
        ) { gallery, ledger, flags, prefs, (daily, insightCards) ->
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
                videos = gallery.videosCard(ledger),
                // It goes through photos and videos alike, so it only belongs to the full view.
                daily = if (filter == MediaFilter.ALL) gallery.dailyCard(daily) else null,
                insights = insightCards.takeIf { filter == MediaFilter.ALL },
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = MonthsUiState(),
        )

    init {
        viewModelScope.launch {
            // Counting everything again for each photo would cost more than the scan itself.
            insights.progress.map { it.done / 250 to it.running }.distinctUntilChanged().collect {
                if (gallery.value.totalItems > 0) countInsights()
            }
        }
    }

    private suspend fun countInsights() {
        val groups = insights.similarShots(media.gallery().items)
        val piles = insights.piles().values.flatten()
        insightCards.value = InsightCards(
            groups = groups.size,
            groupBytes = groups.sumOf { group -> group.bin.sumOf { it.sizeBytes } },
            groupCover = groups.firstOrNull()?.best,
            groupIds = groups.flatMap { group -> group.photos.map { it.id } },
            pileItems = piles.size,
            pileBytes = piles.sumOf { it.sizeBytes },
            pileCover = piles.firstOrNull(),
            progress = insights.progress.value,
        )
    }

    fun load(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            loading.value = true
            error.value = null
            try {
                gallery.value = media.gallery(forceRefresh = forceRefresh)
                daily.refresh()
                countInsights()
            } catch (e: Exception) {
                error.value = "${e::class.java.simpleName}: ${e.message}"
            } finally {
                loading.value = false
            }
        }
    }

    /** The day can change while the app is in the background. */
    fun refreshDaily() {
        viewModelScope.launch { daily.refresh() }
    }

    fun toggleShowCompleted() {
        showCompleted.value = !showCompleted.value
    }

    fun setFilter(filter: MediaFilter) = session.setFilter(filter)

    fun setSort(sort: MonthSort) = session.setSort(sort)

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
                // sample would change the cover on every recomposition and after every rescan.
                cover = itemsFor(bucket.yearMonth).stableSample(count = 1, seed = key.hashCode()).firstOrNull(),
            )
        }

    private fun Gallery.videosCard(ledger: Map<String, Map<Long, Decision>>): VideosCard? {
        val videos = videosToClear(ledger)
        return videos.firstOrNull()?.let { VideosCard(videos.size, videos.sumOf { it.sizeBytes }, cover = it) }
    }

    private fun Gallery.dailyCard(today: DailyState): DailyCard? = today.pick?.let { pick ->
        DailyCard(
            count = today.left,
            month = pick.month,
            done = today.doneToday,
            streak = today.streak,
            cover = itemsFor(pick.month).firstOrNull { it.id in pick.ids },
        )
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            MonthsViewModel(container.media, container.decisions, container.daily, container.insights, container.session) as T
    }
}
