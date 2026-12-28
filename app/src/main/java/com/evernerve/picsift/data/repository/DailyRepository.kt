package com.evernerve.picsift.data.repository

import com.evernerve.picsift.core.prefs.AppPrefs
import com.evernerve.picsift.domain.Daily
import com.evernerve.picsift.domain.DailyPick
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

data class DailyState(
    /** Null when there is nothing left to decide on. */
    val pick: DailyPick? = null,
    val doneToday: Boolean = false,
    /** Days in a row up to today, or up to yesterday while today is still open. */
    val streak: Int = 0,
)

/** Today's handful, chosen once a day and then remembered, so leaving and coming back resumes it. */
class DailyRepository(
    private val prefs: AppPrefs,
    private val media: MediaRepository,
    private val decisions: DecisionRepository,
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow(DailyState())
    val state: StateFlow<DailyState> = _state

    /** Brings [state] up to date. Needs access to the gallery. */
    suspend fun refresh(): DailyState = mutex.withLock {
        val today = LocalDate.now()
        val pick = prefs.dailyPick(today) ?: Daily.choose(
            months = media.gallery().monthsInOrder,
            decisions = decisions.decisionsByMonth().first().values.fold(emptyMap()) { all, month -> all + month },
            today = today,
            nowMs = System.currentTimeMillis(),
        )?.also { prefs.saveDailyPick(today, it) }
        val lastDone = prefs.dailyLastDone
        DailyState(
            pick = pick,
            doneToday = lastDone == today,
            streak = if (lastDone == today || lastDone == today.minusDays(1)) prefs.dailyStreak else 0,
        ).also { _state.value = it }
    }

    suspend fun finishToday() {
        val today = LocalDate.now()
        prefs.dailyStreak = Daily.streak(prefs.dailyLastDone, prefs.dailyStreak, today)
        prefs.dailyLastDone = today
        refresh()
    }
}
