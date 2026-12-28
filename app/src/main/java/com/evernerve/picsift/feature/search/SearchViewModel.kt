package com.evernerve.picsift.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.evernerve.picsift.AppContainer
import com.evernerve.picsift.data.repository.InsightsRepository
import com.evernerve.picsift.domain.model.MediaItem
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class SearchViewModel(private val insights: InsightsRepository) : ViewModel() {

    private val _phrase = MutableStateFlow("")
    val phrase: StateFlow<String> = _phrase

    /** Closest first. Null while there is nothing to answer yet. */
    private val _results = MutableStateFlow<List<MediaItem>?>(null)
    val results: StateFlow<List<MediaItem>?> = _results

    val progress = insights.progress

    private var job: Job? = null

    fun search(phrase: String) {
        _phrase.value = phrase
        job?.cancel()
        if (phrase.isBlank()) {
            _results.value = null
            return
        }
        job = viewModelScope.launch {
            // Waits for a pause in the typing.
            delay(350)
            _results.value = insights.search(phrase.trim())
        }
    }

    /** Some of the results may have been decided on since. */
    fun refresh() = search(_phrase.value)

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = SearchViewModel(container.insights) as T
    }
}
