package com.evernerve.picsift.core.permission

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * What level of gallery access we actually have.
 *
 * [Partial] is the one that matters and the one most apps get wrong. On Android 14+ the user
 * can tap "Select photos" and hand over a hand-picked subset. The app still gets a *successful*
 * permission result, so naive code proceeds and renders month counts computed over a fraction
 * of the library -- wrong, and wrong silently. PicSift detects this and says so, because a
 * cleanup app whose counts you cannot trust is worse than one that admits a limitation.
 */
enum class MediaAccess { Full, Partial, Denied }

object MediaPermissions {

    /** The permissions to request on this device's API level. */
    fun required(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        )
        Build.VERSION.SDK_INT >= 33 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
        )
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    fun current(context: Context): MediaAccess {
        if (Build.VERSION.SDK_INT < 33) {
            return if (granted(context, Manifest.permission.READ_EXTERNAL_STORAGE)) {
                MediaAccess.Full
            } else {
                MediaAccess.Denied
            }
        }

        val images = granted(context, Manifest.permission.READ_MEDIA_IMAGES)
        val video = granted(context, Manifest.permission.READ_MEDIA_VIDEO)
        if (images && video) return MediaAccess.Full

        if (Build.VERSION.SDK_INT >= 34 &&
            granted(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        ) {
            // "Select photos" was chosen: we can see only what was hand-picked.
            return MediaAccess.Partial
        }

        // A single-type grant (images but not video, or vice versa) is also incomplete --
        // treat it as partial rather than pretending the gallery is fully visible.
        return if (images || video) MediaAccess.Partial else MediaAccess.Denied
    }

    /**
     * Whether Android will still show its own dialog.
     *
     * True means "ask again". False means either the user has never been asked, or they have
     * refused and Android has stopped asking — the platform genuinely cannot distinguish those two,
     * which is why the caller pairs this with its own record of having asked at least once.
     */
    fun shouldShowRationale(activity: Activity): Boolean =
        required().any { ActivityCompat.shouldShowRequestPermissionRationale(activity, it) }

    private fun granted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
