package com.l0gic0l.larder.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.l0gic0l.larder.LarderApp
import com.l0gic0l.larder.notify.Notifications
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * The folder the user chose for automatic backups and scan logs: one they sync to another device
 * (Syncthing, a cloud drive's folder) or copy off the phone. Larder only touches its own files
 * there: backups named Larder-backup-<date>-<time>.zip, and the Logs folder.
 */
class BackupFolder(
    private val context: Context,
    private val settings: SettingsStore,
    private val backup: Backup,
    private val clock: () -> LocalDateTime = LocalDateTime::now,
) {
    data class Entry(val uri: Uri, val name: String, val size: Long, val modified: Long)

    companion object {
        /** Automatic backups kept: about a month of weekly ones. Backups put there by hand are never removed. */
        const val KEEP = 4
        /** Scan logs kept in the Logs folder. */
        const val KEEP_LOGS = 50
        private val OURS = Regex("""Larder-backup-\d{4}-\d{2}-\d{2}-\d{4}\.zip""")
        private val STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm")

        fun open(context: Context, uri: Uri): DocumentFile? = runCatching {
            if (uri.scheme == "file") DocumentFile.fromFile(File(uri.path!!)) else DocumentFile.fromTreeUri(context, uri)
        }.getOrNull()

        /** The folder as the system picker shows it: "primary:Sync/Larder" reads "Sync/Larder". */
        fun label(uri: Uri): String = runCatching {
            if (uri.scheme == "file") uri.path!!
            else DocumentsContract.getTreeDocumentId(uri).substringAfter(':').ifBlank { "Main storage" }
        }.getOrDefault(uri.toString())
    }

    /** The chosen folder, if it is still there and Larder may still write to it. */
    suspend fun folder(): DocumentFile? {
        val s = settings.current().backupFolder
        if (s.isBlank()) return null
        return open(context, Uri.parse(s))?.takeIf { it.isDirectory && it.canWrite() }
    }

    /**
     * Writes a backup into the folder under a temporary name and renames it once complete, so a
     * syncing app never copies half a file, then removes automatic backups beyond the newest [KEEP].
     * The outcome is kept for the settings screen. Throws with a readable message.
     */
    suspend fun backUpNow(): Entry = withContext(Dispatchers.IO) {
        try {
            val dir = folder() ?: throw IllegalStateException(
                if (settings.current().backupFolder.isBlank()) "Choose a backup folder first."
                else "Larder can no longer write to the backup folder. Choose it again in Settings.",
            )
            val name = "Larder-backup-${clock().format(STAMP)}.zip"
            dir.findFile(name)?.delete() // a second backup in the same minute replaces the first
            val tmp = dir.createFile("application/octet-stream", "$name.partial")
                ?: throw IllegalStateException("Couldn't create a file in the backup folder.")
            val done = try {
                backup.write(tmp.uri)
                if (tmp.renameTo(name)) tmp else copyAs(dir, tmp, name, "application/zip")
            } catch (t: Throwable) {
                tmp.delete()
                throw t
            }
            prune(dir)
            val e = Entry(done.uri, done.name ?: name, done.length(), done.lastModified())
            settings.setBackupDone(System.currentTimeMillis(), e.name, e.size)
            e
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            val why = t.message ?: t.javaClass.simpleName
            settings.setBackupFailed(why)
            throw if (t is IllegalStateException) t else IllegalStateException("Backup failed: $why", t)
        }
    }

    /** Backups in the folder, newest first: Larder's own and any Larder backup saved there by hand. */
    suspend fun list(): List<Entry> = withContext(Dispatchers.IO) {
        val dir = folder() ?: return@withContext emptyList()
        dir.listFiles().filter { f -> f.isFile && f.name.orEmpty().let { it.endsWith(".zip", true) && it.contains("larder", true) } }
            .map { Entry(it.uri, it.name.orEmpty(), it.length(), it.lastModified()) }
            .sortedWith(compareByDescending<Entry> { it.modified }.thenByDescending { it.name })
    }

    /** Saves a text file in the folder's Logs folder, keeping the newest [KEEP_LOGS]. False when there is no folder. */
    suspend fun writeLog(name: String, text: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val dir = folder() ?: return@runCatching false
            val logs = dir.findFile("Logs")?.takeIf { it.isDirectory } ?: dir.createDirectory("Logs") ?: return@runCatching false
            // Written and renamed like a backup: the name stays exactly as given, and a syncing app
            // never copies half a log.
            logs.findFile(name)?.delete()
            val tmp = logs.createFile("application/octet-stream", "$name.partial") ?: return@runCatching false
            context.contentResolver.openOutputStream(tmp.uri, "wt")!!.use { it.write(text.toByteArray()) }
            if (!tmp.renameTo(name)) copyAs(logs, tmp, name, "text/plain")
            logs.listFiles().filter { it.isFile && it.name.orEmpty().startsWith("scan-") }
                .sortedByDescending { it.name }.drop(KEEP_LOGS).forEach { it.delete() }
            true
        }.getOrDefault(false)
    }

    private fun prune(dir: DocumentFile) {
        val files = dir.listFiles().filter { it.isFile }
        files.filter { it.name.orEmpty().matches(OURS) }.sortedByDescending { it.name }.drop(KEEP).forEach { it.delete() }
        // Left by a backup that was interrupted (the phone switched off mid-write).
        files.filter { it.name.orEmpty().let { n -> n.startsWith("Larder-backup-") && n.endsWith(".zip.partial") } }.forEach { it.delete() }
    }

    /** For a folder whose provider can't rename: copy to the final name. */
    private fun copyAs(dir: DocumentFile, tmp: DocumentFile, name: String, mime: String): DocumentFile {
        val out = dir.createFile(mime, name) ?: throw IllegalStateException("Couldn't create $name in the backup folder.")
        val cr = context.contentResolver
        cr.openInputStream(tmp.uri)!!.use { i -> cr.openOutputStream(out.uri, "wt")!!.use { i.copyTo(it) } }
        tmp.delete()
        return out
    }
}

/** The weekly backup. A failure is shown as a notification and in Settings; the next week tries again. */
class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as LarderApp).container
        val s = c.settings.current()
        if (!s.autoBackup || s.backupFolder.isBlank()) return Result.success()
        runCatching { c.backupFolder.backUpNow() }.onFailure { e ->
            if (e is CancellationException) throw e
            Notifications.show(
                applicationContext, Notifications.BACKUP_FAILED_ID, "Weekly backup didn't work", e.message ?: "Unknown error",
                Notifications.BACKUP_CHANNEL,
            )
        }
        return Result.success()
    }

    companion object {
        const val NAME = "auto-backup"

        /** On: a backup now, then weekly (an existing schedule is kept). Off: no more. */
        fun schedule(context: Context, on: Boolean) {
            val wm = WorkManager.getInstance(context)
            if (!on) { wm.cancelUniqueWork(NAME); return }
            val weekly = PeriodicWorkRequestBuilder<AutoBackupWorker>(7, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).setRequiresStorageNotLow(true).build())
                .build()
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, weekly)
        }
    }
}
