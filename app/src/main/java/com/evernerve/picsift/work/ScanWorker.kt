package com.evernerve.picsift.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.evernerve.picsift.PicSiftApp
import com.evernerve.picsift.core.permission.MediaAccess
import com.evernerve.picsift.core.permission.MediaPermissions

/**
 * Looks at new photos in the background.
 *
 * Android stops a job after about ten minutes and starts it again later. The scan saves as it goes,
 * so a large gallery is simply done in a few turns.
 */
class ScanWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (MediaPermissions.current(applicationContext) == MediaAccess.Denied) return Result.success()
        (applicationContext as PicSiftApp).container.insights.scan()
        return Result.success()
    }

    companion object {
        private const val WORK = "photo-scan"

        /** Starts a scan unless one is already on its way. Cheap when there is nothing new. */
        fun start(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK,
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<ScanWorker>()
                    .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                    .build(),
            )
        }
    }
}
