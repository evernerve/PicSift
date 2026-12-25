package com.evernerve.picsift.core.session

import com.evernerve.picsift.domain.model.MediaFilter
import com.evernerve.picsift.domain.model.MonthSort
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Choices that apply across screens for the length of a session.
 *
 * Deliberately not persisted. All three are *modal* — "I am doing videos today", "I want the big
 * months", "I am on a train" — and a mode silently restored days later is a nasty surprise: you
 * would open the app, see a fraction of your gallery, and have no idea why. They reset on launch,
 * which is the honest default.
 *
 * Held here rather than in a view model because the month grid and the sweep screen must agree. If
 * the grid is filtered to videos, sweeping a month must show those same videos and count them the
 * same way.
 */
class SessionSettings {

    private val _filter = MutableStateFlow(MediaFilter.ALL)
    val filter: StateFlow<MediaFilter> = _filter.asStateFlow()

    private val _sort = MutableStateFlow(MonthSort.NEWEST)
    val sort: StateFlow<MonthSort> = _sort.asStateFlow()

    private val _privacy = MutableStateFlow(false)
    val privacy: StateFlow<Boolean> = _privacy.asStateFlow()

    fun setFilter(value: MediaFilter) {
        _filter.value = value
    }

    fun cycleSort() {
        _sort.value = when (_sort.value) {
            MonthSort.NEWEST -> MonthSort.LARGEST
            MonthSort.LARGEST -> MonthSort.NEWEST
        }
    }

    fun togglePrivacy() {
        _privacy.value = !_privacy.value
    }
}
