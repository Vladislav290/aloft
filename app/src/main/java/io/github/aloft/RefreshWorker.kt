package io.github.aloft

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.aloft.data.Repository
import io.github.aloft.data.Snapshot
import io.github.aloft.widget.Widgets
import java.util.concurrent.TimeUnit

/**
 * Refreshes the forecast every 30 minutes while there is a network, updates the widgets, and
 * warns once per rain spell when rain is about to start. WorkManager batches it with other jobs
 * and respects Doze, so it costs almost nothing.
 */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repo = Repository.get(applicationContext)
        val snap = repo.refresh(locate = false) ?: return Result.retry()
        Widgets.updateAll(applicationContext)
        if (repo.rainAlerts) maybeWarnRain(applicationContext, snap)
        return Result.success()
    }

    companion object {
        private const val NAME = "refresh"
        private const val CHANNEL = "rain"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<RefreshWorker>(30, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun maybeWarnRain(context: Context, snap: Snapshot) {
            if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            val now = System.currentTimeMillis() / 1000
            val nowcast = snap.forecast.nowcast ?: return
            val inS = nowcast.rainStartsIn(now) ?: return
            if (inS <= 0 || inS > 45 * 60) return
            val prefs = context.getSharedPreferences("aloft", Context.MODE_PRIVATE)
            val spell = (now + inS) / 3600
            if (prefs.getLong("rain_warned", 0) == spell) return
            prefs.edit().putLong("rain_warned", spell).apply()

            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.channel_rain), NotificationManager.IMPORTANCE_DEFAULT),
            )
            val open = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
            )
            val minutes = ((inS + 59) / 60).toInt()
            nm.notify(
                1,
                NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_launcher_fg)
                    .setContentTitle(context.getString(R.string.rain_in_minutes, minutes))
                    .setContentText(snap.place?.name ?: "")
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build(),
            )
        }
    }
}
