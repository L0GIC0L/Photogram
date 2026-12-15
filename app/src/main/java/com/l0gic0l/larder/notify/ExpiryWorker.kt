package com.l0gic0l.larder.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.l0gic0l.larder.LarderApp
import com.l0gic0l.larder.MainActivity
import com.l0gic0l.larder.R
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/** Once a day: "3 things to use soon" + any return windows about to close. */
class ExpiryWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as LarderApp
        val s = app.container.settings.current()
        val today = LocalDate.now()
        val expiring = app.container.repo.items.expiringBy(today.plusDays(s.remindDays.toLong()))
        val returns = app.container.repo.items.returnsClosing(today, today.plusDays(3))
        if (expiring.isNotEmpty()) {
            val expired = expiring.count { it.expiryDate!!.isBefore(today) }
            val title = when {
                expired > 0 && expired == expiring.size -> "$expired item${if (expired > 1) "s have" else " has"} gone past its date"
                else -> "Use soon: ${expiring.size} item${if (expiring.size > 1) "s" else ""}"
            }
            val body = expiring.take(6).joinToString(", ") { it.name } + if (expiring.size > 6) "…" else ""
            Notifications.show(applicationContext, 1, title, body)
        }
        if (returns.isNotEmpty()) {
            Notifications.show(
                applicationContext, 2, "Return window closing",
                returns.joinToString(", ") { "${it.name} (by ${it.returnBy})" },
            )
        }
        return Result.success()
    }

    companion object {
        fun schedule(context: Context, hour: Int) {
            val now = LocalDateTime.now()
            var next = now.toLocalDate().atTime(hour, 0)
            if (!next.isAfter(now)) next = next.plusDays(1)
            val delay = Duration.between(now, next).toMinutes()
            val req = PeriodicWorkRequestBuilder<ExpiryWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(delay, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("expiry", ExistingPeriodicWorkPolicy.UPDATE, req)
        }
    }
}

object Notifications {
    const val CHANNEL = "expiry"
    const val BACKUP_CHANNEL = "backup"
    const val BACKUP_FAILED_ID = 7001

    fun createChannel(context: Context) {
        val ch = NotificationChannel(CHANNEL, "Expiry reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Daily reminder of food to use soon and closing return windows"
        }
        val backup = NotificationChannel(BACKUP_CHANNEL, "Backups", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "When a weekly backup to your backup folder doesn't work"
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(ch, backup))
    }

    fun show(context: Context, id: Int, title: String, text: String, channel: String = CHANNEL) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val pi = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, n)
    }
}
