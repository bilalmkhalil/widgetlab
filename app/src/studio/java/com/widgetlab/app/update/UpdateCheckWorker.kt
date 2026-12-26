package com.widgetlab.app.update

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.widgetlab.app.BuildConfig
import com.widgetlab.app.R
import com.widgetlab.app.engine.tr
import com.widgetlab.app.ui.MainActivity
import java.util.concurrent.TimeUnit

/**
 * Asks GitHub for a newer WidgetLab while the app is closed. The helper does the same and mostly
 * gets there first, as ColorOS lets it (ReleaseWatch); this is for a phone with no widgets placed.
 * Either way [tell] is what says so, once for each release.
 */
class UpdateCheckWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val reached = AppUpdate.check(applicationContext)
        if (reached) AppUpdate.release?.let { tell(applicationContext, it.version) }
        if (OFTEN) {
            next(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE)
            return Result.success()
        }
        return if (!reached && runAttemptCount < 2) Result.retry() else Result.success()
    }

    companion object {
        const val EXTRA_UPDATE = "com.widgetlab.app.SHOW_UPDATE"
        private const val CHANNEL = "app_updates"
        private const val ID = 1
        private const val TOLD = "told"

        /** Android repeats work every 15 minutes at most; a build that checks more often has each
         *  check set up the next one. */
        private const val OFTEN = BuildConfig.CHECK_MINUTES < 15
        private const val REPEATED = "update-check"
        private const val CHAINED = "update-check-often"

        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Every hour, whenever the phone is online. */
        fun schedule(ctx: Context) {
            val works = WorkManager.getInstance(ctx)
            if (OFTEN) {
                works.cancelUniqueWork(REPEATED)
                next(ctx, ExistingWorkPolicy.KEEP)
                return
            }
            works.cancelUniqueWork(CHAINED)
            val work = PeriodicWorkRequestBuilder<UpdateCheckWorker>(BuildConfig.CHECK_MINUTES.toLong(), TimeUnit.MINUTES)
                .setConstraints(online).build()
            works.enqueueUniquePeriodicWork(REPEATED, ExistingPeriodicWorkPolicy.UPDATE, work)
        }

        private fun next(ctx: Context, policy: ExistingWorkPolicy) {
            val work = OneTimeWorkRequestBuilder<UpdateCheckWorker>()
                .setInitialDelay(BuildConfig.CHECK_MINUTES.toLong(), TimeUnit.MINUTES).setConstraints(online).build()
            WorkManager.getInstance(ctx).enqueueUniqueWork(CHAINED, policy, work)
        }

        fun mayNotify(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

        /** The pop-up has been seen, so the notification has nothing left to say. */
        fun seen(ctx: Context, version: String) {
            ctx.getSystemService(NotificationManager::class.java).cancel(ID)
            AppUpdate.prefs(ctx).edit().putString(TOLD, version).apply()
        }

        /** False when it can't be said now: notifications are off, so it still comes once they are on. */
        @SuppressLint("MissingPermission")
        @Synchronized
        fun tell(ctx: Context, version: String): Boolean {
            val prefs = AppUpdate.prefs(ctx)
            if (!ReleasePage.isNewer(version, BuildConfig.VERSION_NAME) || prefs.getString(TOLD, null) == version) return true
            if (!mayNotify(ctx)) return false
            if (AppUpdate.release?.version != version) AppUpdate.heard()
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, tr("App updates"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = tr("Says when a new version of WidgetLab is out")
                },
            )
            val open = PendingIntent.getActivity(
                ctx, 0,
                Intent(ctx, MainActivity::class.java).putExtra(EXTRA_UPDATE, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            nm.notify(
                ID,
                NotificationCompat.Builder(ctx, CHANNEL)
                    .setSmallIcon(R.drawable.ic_stat_update)
                    .setColor(0xFF3380FF.toInt())
                    .setContentTitle(tr("WidgetLab {0} is out", version))
                    .setContentText(tr("Tap to see what's new and update"))
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build(),
            )
            prefs.edit().putString(TOLD, version).apply()
            return true
        }
    }
}
