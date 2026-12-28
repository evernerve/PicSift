package com.evernerve.picsift.work

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.evernerve.picsift.MainActivity
import com.evernerve.picsift.PicSiftApp
import com.evernerve.picsift.R
import com.evernerve.picsift.core.designsystem.monthAndYear
import com.evernerve.picsift.core.permission.MediaAccess
import com.evernerve.picsift.core.permission.MediaPermissions
import com.evernerve.picsift.data.repository.DailyState
import com.evernerve.picsift.domain.Daily
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * The daily "a few photos?" notification.
 *
 * Each run books the next one instead of being a periodic job: a periodic job counts 24 hours from
 * its last run, so every late delivery and every clock change would push it further from the time
 * that was chosen.
 *
 * Says nothing on a day that is already done, or once there is nothing left to decide.
 */
class ReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as PicSiftApp).container
        val hour = container.prefs.reminderHour ?: return Result.success()
        try {
            if (MediaPermissions.current(applicationContext) == MediaAccess.Full) {
                val today = container.daily.refresh()
                if (today.pick != null && !today.doneToday) show(today)
            }
        } finally {
            // A moment of slack, so a run that is slightly early does not book itself again.
            val wait = Daily.untilNext(hour, LocalDateTime.now(), notBefore = Duration.ofMinutes(30))
            enqueue(applicationContext, wait, ExistingWorkPolicy.APPEND_OR_REPLACE)
        }
        return Result.success()
    }

    // Checked with areNotificationsEnabled, which lint does not recognise.
    @SuppressLint("MissingPermission")
    private fun show(today: DailyState) {
        val notifications = NotificationManagerCompat.from(applicationContext)
        if (!notifications.areNotificationsEnabled()) return
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, "A few a day", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val pick = today.pick ?: return
        val month = pick.month?.monthAndYear()
        val count = today.left
        val titles = listOfNotNull(
            month?.let { "Remember $it?" },
            month?.let { "A quick trip to $it" },
            if (count > 1) "$count little decisions" else null,
            "Your gallery has a question",
            "Keep, toss, keep, keep, toss",
            if (today.streak >= 2) "${today.streak} days in a row. Make it ${today.streak + 1}?" else null,
        )
        val open = Intent(applicationContext, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_OPEN_DAILY, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        notifications.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(applicationContext, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(titles[(LocalDate.now().toEpochDay() % titles.size).toInt()])
                .setContentText(
                    if (month == null) "$count to look at today, then you are done."
                    else "$count from $month, then you are done for today."
                )
                .setContentIntent(
                    PendingIntent.getActivity(
                        applicationContext,
                        0,
                        open,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                )
                .setAutoCancel(true)
                .build(),
        )
    }

    companion object {
        /** Offered times of day. */
        val HOURS = listOf(9, 13, 19)

        /** In the evening, when there is time to look at photos. */
        const val DEFAULT_HOUR = 19

        private const val WORK = "daily-reminder"
        private const val CHANNEL = "daily"
        private const val NOTIFICATION_ID = 1

        /** Books the next reminder at [hour], or cancels it when null. */
        fun schedule(context: Context, hour: Int?) {
            if (hour == null) {
                WorkManager.getInstance(context).cancelUniqueWork(WORK)
            } else {
                enqueue(context, Daily.untilNext(hour, LocalDateTime.now()), ExistingWorkPolicy.REPLACE)
            }
        }

        private fun enqueue(context: Context, wait: Duration, policy: ExistingWorkPolicy) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK,
                policy,
                OneTimeWorkRequestBuilder<ReminderWorker>().setInitialDelay(wait).build(),
            )
        }
    }
}
