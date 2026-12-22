package com.l0gic0l.larder.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.l0gic0l.larder.LarderApp
import com.l0gic0l.larder.MainActivity
import com.l0gic0l.larder.R
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Drains the [ScanQueue] as a foreground job, so receipts keep being read with the app closed. */
class ScanWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun getForegroundInfo() = foregroundInfo("Reading receipts")

    override suspend fun doWork(): Result = coroutineScope {
        val app = applicationContext as LarderApp
        val queue = app.container.queue
        if (!queue.hasQueued()) return@coroutineScope Result.success()
        runCatching { setForeground(foregroundInfo("Reading receipts")) }
            .onFailure { Log.w("Larder", "Scan queue running without a foreground notice", it) }

        val progress = launch {
            queue.jobs.map(::progressText).distinctUntilChanged().collect { text ->
                if (text != null && canNotify()) {
                    NotificationManagerCompat.from(applicationContext).notify(PROGRESS_ID, progressNotification(text))
                }
            }
        }
        val ready = try { queue.drain() } finally { progress.cancel() }

        if (ready > 0 && !app.inForeground) {
            val waiting = queue.jobs.value.count { it.status == ScanJob.Status.READY }
            notifyReady(waiting)
        }
        Result.success()
    }

    private fun progressText(jobs: List<ScanJob>): String? {
        val pending = jobs.filter { it.status == ScanJob.Status.WORKING || it.status == ScanJob.Status.QUEUED }
        val current = pending.firstOrNull { it.status == ScanJob.Status.WORKING } ?: return null
        val pos = if (pending.size > 1) "Receipt 1 of ${pending.size}" else "Receipt"
        val detail = when {
            current.aiTotal > 0 -> "AI ${current.aiDone}/${current.aiTotal}"
            current.step.isNotBlank() -> current.step
            else -> "Reading"
        }
        return "$pos · ${current.store.ifBlank { "scanning" }} · $detail"
    }

    private fun foregroundInfo(text: String) =
        ForegroundInfo(PROGRESS_ID, progressNotification(text), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

    private fun progressNotification(text: String) =
        NotificationCompat.Builder(applicationContext, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Reading receipts")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setProgress(0, 0, true)
            .setContentIntent(openApp())
            .build()

    private fun notifyReady(count: Int) {
        if (!canNotify() || count == 0) return
        val n = NotificationCompat.Builder(applicationContext, CHANNEL_READY)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (count == 1) "A receipt is ready to check" else "$count receipts are ready to check")
            .setContentText("Open Larder to confirm the items.")
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(applicationContext).notify(READY_ID, n)
    }

    private fun openApp() = PendingIntent.getActivity(
        applicationContext, 1,
        Intent(applicationContext, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_QUEUE, true)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun canNotify() =
        ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    companion object {
        private const val WORK = "scan-queue"
        const val CHANNEL_PROGRESS = "scan_progress"
        const val CHANNEL_READY = "scan_ready"
        private const val PROGRESS_ID = 2001
        private const val READY_ID = 2002

        /** Queue a run. APPEND keeps a scan added just as the last run finishes from being dropped. */
        fun start(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, OneTimeWorkRequestBuilder<ScanWorker>().build(),
            )
        }

        fun clearReadyNotice(context: Context) = NotificationManagerCompat.from(context).cancel(READY_ID)

        fun createChannels(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_PROGRESS, "Receipt reading", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shown while scanned receipts are read in the background"
                },
            )
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_READY, "Receipts ready", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "When scanned receipts are ready to check"
                },
            )
        }
    }
}
