package com.jebkhata.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.jebkhata.app.domain.Alert
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit

/** Phone notifications for what connected friends add. */
object Notifier {
    private const val CHANNEL = "live"
    const val EXTRA_ALERTS = "alerts"

    fun show(context: Context, alerts: List<Alert>) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Live udhaar", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "When a friend you're connected with adds or changes an entry"
            }
        )
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).putExtra(EXTRA_ALERTS, true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        alerts.forEach { a ->
            manager.notify(
                a.id.toInt(),
                NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_stat_udhaar)
                    .setColor(0xFF0F6E5C.toInt())
                    .setContentTitle("JebKhata")
                    .setContentText(a.text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(a.text))
                    // On a locked phone the amount is hidden if the user hides private notifications.
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build(),
            )
        }
    }
}

/**
 * Checks for new shared entries while the app is closed. Android decides the exact moment:
 * about every 15 minutes at best, and less often when the phone saves battery.
 *
 * Starting the app's process is all it takes: the Repository then listens by itself, and this
 * only keeps the process alive long enough for the changes to arrive.
 */
class LiveCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        delay(20_000)
        return Result.success()
    }

    companion object {
        private const val NAME = "live-check"

        fun start(context: Context) {
            val request = PeriodicWorkRequestBuilder<LiveCheckWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun stop(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(NAME)
        }
    }
}
