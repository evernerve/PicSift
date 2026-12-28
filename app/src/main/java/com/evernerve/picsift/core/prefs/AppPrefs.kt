package com.evernerve.picsift.core.prefs

import android.content.Context
import com.evernerve.picsift.domain.DailyPick
import java.time.LocalDate
import java.time.YearMonth

/**
 * The handful of things that must survive a restart.
 *
 * SharedPreferences rather than DataStore: these are a few small values, one of them read on the
 * launch path. The asynchronous API would mean the first frame cannot know whether to show
 * onboarding, so the app would either flash the wrong screen or hold a splash while a coroutine
 * resolves a single flag. SharedPreferences caches after its first read.
 */
class AppPrefs(context: Context) {

    private val prefs = context.getSharedPreferences("picsift", Context.MODE_PRIVATE)

    /** True once the welcome screen has been seen and dismissed. */
    var hasOnboarded: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDED, false)
        set(value) = prefs.edit().putBoolean(KEY_ONBOARDED, value).apply()

    /**
     * Whether we have ever asked for media access.
     *
     * Needed to tell "not asked yet" apart from "asked and refused". Android's
     * shouldShowRequestPermissionRationale returns false in both cases, so without this the app
     * cannot know whether to show a rationale or send the user to system settings — and offering
     * "open settings" to someone who has not been asked yet is baffling.
     */
    var hasRequestedMediaAccess: Boolean
        get() = prefs.getBoolean(KEY_ASKED, false)
        set(value) = prefs.edit().putBoolean(KEY_ASKED, value).apply()

    /** Hour of the day for the daily reminder, or null while it is off. Off until asked for. */
    var reminderHour: Int?
        get() = prefs.getInt(KEY_REMINDER_HOUR, -1).takeIf { it >= 0 }
        set(value) = prefs.edit().putInt(KEY_REMINDER_HOUR, value ?: -1).apply()

    /** Whether a month starts with the photos that are likely to go. */
    var likelyFirst: Boolean
        get() = prefs.getBoolean(KEY_LIKELY_FIRST, false)
        set(value) = prefs.edit().putBoolean(KEY_LIKELY_FIRST, value).apply()

    var dailyStreak: Int
        get() = prefs.getInt(KEY_DAILY_STREAK, 0)
        set(value) = prefs.edit().putInt(KEY_DAILY_STREAK, value).apply()

    var dailyLastDone: LocalDate?
        get() = prefs.getLong(KEY_DAILY_DONE, -1).takeIf { it >= 0 }?.let(LocalDate::ofEpochDay)
        set(value) = prefs.edit().putLong(KEY_DAILY_DONE, value?.toEpochDay() ?: -1).apply()

    /** The photos chosen on [day], or null when nothing was chosen that day yet. */
    fun dailyPick(day: LocalDate): DailyPick? {
        if (prefs.getLong(KEY_DAILY_DAY, -1) != day.toEpochDay()) return null
        val ids = prefs.getString(KEY_DAILY_IDS, null)?.split(',')?.mapNotNull { it.toLongOrNull() }
        if (ids.isNullOrEmpty()) return null
        // Empty stands for photos without a date.
        val month = prefs.getString(KEY_DAILY_MONTH, "").orEmpty()
        return DailyPick(if (month.isEmpty()) null else YearMonth.parse(month), ids)
    }

    fun saveDailyPick(day: LocalDate, pick: DailyPick) = prefs.edit()
        .putLong(KEY_DAILY_DAY, day.toEpochDay())
        .putString(KEY_DAILY_MONTH, pick.month?.toString().orEmpty())
        .putString(KEY_DAILY_IDS, pick.ids.joinToString(","))
        .apply()

    private companion object {
        const val KEY_ONBOARDED = "has_onboarded"
        const val KEY_ASKED = "has_requested_media_access"
        const val KEY_REMINDER_HOUR = "reminder_hour"
        const val KEY_LIKELY_FIRST = "likely_first"
        const val KEY_DAILY_STREAK = "daily_streak"
        const val KEY_DAILY_DONE = "daily_last_done"
        const val KEY_DAILY_DAY = "daily_day"
        const val KEY_DAILY_MONTH = "daily_month"
        const val KEY_DAILY_IDS = "daily_ids"
    }
}
