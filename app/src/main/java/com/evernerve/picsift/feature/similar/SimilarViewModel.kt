package com.evernerve.picsift.feature.similar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.evernerve.picsift.AppContainer
import com.evernerve.picsift.data.repository.DecisionRepository
import com.evernerve.picsift.data.repository.InsightsRepository
import com.evernerve.picsift.data.repository.MediaRepository
import com.evernerve.picsift.domain.GroupChoice
import com.evernerve.picsift.domain.ShotGroup
import com.evernerve.picsift.domain.SimilarGroups
import com.evernerve.picsift.domain.model.Decision
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.YearMonth

/** Every group of similar shots, to pick one from. */
class SimilarViewModel(
    private val media: MediaRepository,
    private val decisions: DecisionRepository,
    private val insights: InsightsRepository,
) : ViewModel() {

    private val shown = MutableStateFlow<List<ShotGroup>?>(null)
    private var months: Map<Long, YearMonth?> = emptyMap()

    /** Null until the groups have been read. */
    val groups: StateFlow<List<GroupChoice>?> =
        combine(shown, decisions.decisionsByMonth()) { shown, ledger ->
            val decided = ledger.values.fold(HashMap<Long, Decision>()) { all, month -> all.apply { putAll(month) } }
            shown?.map { group ->
                GroupChoice(group, group.photos.mapNotNull { item -> decided[item.id]?.let { item.id to it } }.toMap())
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    /** Groups decided since [forget] stay, everything else is read afresh. */
    fun reload() {
        viewModelScope.launch {
            val gallery = media.gallery()
            months = gallery.monthOf
            // Newest first, like the months.
            val found = insights.similarShots(gallery.items).asReversed()
            shown.value = SimilarGroups.refresh(
                shown = shown.value.orEmpty(),
                found = found,
                present = gallery.items.mapTo(HashSet()) { it.id },
            )
        }
    }

    /** For when the screen is left for good: this view model outlives it. */
    fun forget() {
        shown.value = null
    }

    /** Ignores the suggestion. All of the group stays, and it does not come up again. */
    fun keepAll(group: ShotGroup) {
        viewModelScope.launch {
            decisions.recordTogether(group.photos.map { Triple(it, months[it.id], Decision.KEEP) })
        }
    }

    fun takeBack(group: ShotGroup) {
        viewModelScope.launch { group.photos.forEach { decisions.forget(it.id) } }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            SimilarViewModel(container.media, container.decisions, container.insights) as T
    }
}
