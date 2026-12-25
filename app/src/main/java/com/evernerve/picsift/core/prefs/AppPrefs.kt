package com.evernerve.picsift.core.prefs

import android.content.Context

/**
 * The handful of things that must survive a restart.
 *
 * SharedPreferences rather than DataStore: this is one boolean, read once on the launch path. The
 * asynchronous API would mean the first frame cannot know whether to show onboarding, so the app
 * would either flash the wrong screen or hold a splash while a coroutine resolves a single flag.
 * SharedPreferences caches after its first read, and one boolean is not what causes ANRs.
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

    private companion object {
        const val KEY_ONBOARDED = "has_onboarded"
        const val KEY_ASKED = "has_requested_media_access"
    }
}
