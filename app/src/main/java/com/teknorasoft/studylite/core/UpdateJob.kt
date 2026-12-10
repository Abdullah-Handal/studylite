package com.teknorasoft.studylite.core

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.teknorasoft.studylite.MainActivity
import com.teknorasoft.studylite.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Once a day, when there is a network: look for a new version and tell the user once per version. */
class UpdateJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch {
            Updater.check()
            notifyIfNew(this@UpdateJob)
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters) = true

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val ID = 1001
        private const val CHANNEL = "updates"

        fun schedule(ctx: Context) {
            val js = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            if (js.allPendingJobs.any { it.id == ID }) return
            js.schedule(
                JobInfo.Builder(ID, ComponentName(ctx, UpdateJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY) // offline: Android waits, costs nothing
                    .setPeriodic(24 * 3600 * 1000L)
                    .setPersisted(true)
                    .build()
            )
        }

        /** One notification per version; tapping it opens the update page. */
        fun notifyIfNew(ctx: Context) {
            val info = Updater.info ?: return
            if (Updater.state == UpdateState.NONE || Updater.notified == info.code) return
            if (Build.VERSION.SDK_INT >= 26) {
                ctx.getSystemService(NotificationManager::class.java)
                    .createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.update_channel), NotificationManager.IMPORTANCE_DEFAULT))
            }
            val open = PendingIntent.getActivity(
                // without CLEAR_TOP|SINGLE_TOP a running app is only brought to the front and never sees the extra
                ctx, 0, Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_UPDATE, true)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_CANCEL_CURRENT or (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0),
            )
            val n = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_bell)
                .setContentTitle(ctx.getString(R.string.update_notify_title))
                .setContentText(ctx.getString(R.string.update_notify_text, info.name))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            try {
                NotificationManagerCompat.from(ctx).notify(ID, n)
                Updater.notified = info.code
            } catch (e: SecurityException) {
                // Android 13+ without the notification permission: the Home card still shows it
            }
        }
    }
}
