package com.l0gic0l.larder.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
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
import com.l0gic0l.larder.data.AppSettings
import com.l0gic0l.larder.data.ItemEntity
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/** Once a day: "3 things to use soon" + any return windows about to close. */
class ExpiryWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as LarderApp
        val s = app.container.settings.current()
        val today = LocalDate.now()
        val expiring = app.container.repo.items.expiringBy(today.plusDays(s.remindDays.toLong()))
        val returns = app.container.repo.items.returnsClosing(today, today.plusDays(3))
        notices(today, s, expiring, returns).forEach { Notifications.show(applicationContext, it.id, it.title, it.text) }
        return Result.success()
    }

    data class Notice(val id: Int, val title: String, val text: String)

    companion object {
        private val day = DateTimeFormatter.ofPattern("MMM d")

        /** The day's reminders: food to use soon, and (unless switched off) return windows about to close. */
        fun notices(today: LocalDate, s: AppSettings, expiring: List<ItemEntity>, returns: List<ItemEntity>): List<Notice> = buildList {
            if (expiring.isNotEmpty()) {
                val expired = expiring.count { it.expiryDate?.isBefore(today) == true }
                val title = when {
                    expired > 0 && expired == expiring.size -> if (expired == 1) "1 item is out of date" else "$expired items are out of date"
                    else -> "Use soon: ${expiring.size} item${if (expiring.size > 1) "s" else ""}"
                }
                add(Notice(1, title, expiring.take(6).joinToString(", ") { it.name } + if (expiring.size > 6) "…" else ""))
            }
            if (s.returnReminders && returns.isNotEmpty()) {
                add(Notice(2, "Return window closing", returns.joinToString(", ") { "${it.name} (by ${it.returnBy?.format(day)})" }))
            }
        }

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
            description = "Food to use soon and return deadlines"
        }
        val backup = NotificationChannel(BACKUP_CHANNEL, "Backups", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "When a weekly backup fails"
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(ch, backup))
    }

    /** Tapped, it opens Settings, where the backup folder is. */
    fun backupFailed(context: Context, message: String) =
        show(context, BACKUP_FAILED_ID, "Weekly backup didn't work", message, BACKUP_CHANNEL, open = MainActivity.ACTION_SETTINGS)

    /** [open]: where a tap goes. Reminders are about food to use soon and return windows, which Home shows. */
    fun show(context: Context, id: Int, title: String, text: String, channel: String = CHANNEL, open: String = MainActivity.ACTION_HOME) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val pi = PendingIntent.getActivity(
            context, 0, MainActivity.link(context, open), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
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
