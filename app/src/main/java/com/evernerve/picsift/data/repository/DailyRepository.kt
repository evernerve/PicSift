package com.evernerve.picsift.data.repository

import com.evernerve.picsift.core.prefs.AppPrefs
import com.evernerve.picsift.domain.Daily
import com.evernerve.picsift.domain.DailyPick
import com.evernerve.picsift.domain.model.Decision
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

data class DailyState(
    /** Null when there is nothing left to decide on. */
    val pick: DailyPick? = null,
    /** How many of them still wait for a decision. */
    val left: Int = 0,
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
        val lastDone = prefs.dailyLastDone
        val months = media.gallery().monthsInOrder
        val decided = decisions.decisionsByMonth().first().values.fold(emptyMap<Long, Decision>()) { all, month -> all + month }
        fun left(pick: DailyPick) = Daily.open(months[pick.month].orEmpty(), decided).count { it.id in pick.ids }

        // The whole month may have been swept since the ten were chosen. Then it takes new ones.
        val pick = prefs.dailyPick(today)?.takeIf { lastDone == today || left(it) > 0 }
            ?: Daily.choose(months, decided, today, nowMs = System.currentTimeMillis())
                ?.also { prefs.saveDailyPick(today, it) }
        DailyState(
            pick = pick,
            left = pick?.let(::left) ?: 0,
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
