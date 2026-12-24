package com.l0gic0l.larder.data

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import com.l0gic0l.larder.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** What a backup file says about itself. */
@Serializable
data class BackupInfo(
    val app: String = "Larder",
    val appVersion: String = "",
    val schema: Int = 0,
    val created: String = "",
    /** The phone's app folder when it was made: receipt photo paths are rewritten from it. */
    val filesDir: String = "",
    val receipts: Int = 0,
    val items: Int = 0,
    /** Reminders, theme and the like; absent in backups from before 1.0.6. */
    val settings: BackupPrefs? = null,
)

/**
 * One zip file with the database (receipts, items, learned corrections, shopping list) and the
 * receipt photos. Restoring stages the file, then the app restarts and puts it in place before the
 * database opens, so nothing is ever swapped under a running database.
 */
class Backup(private val context: Context, private val db: LarderDatabase, private val settings: SettingsStore? = null) {
    companion object {
        const val DB_NAME = "larder.db"
        /** The database version; a backup from an older one is upgraded when it opens. */
        const val SCHEMA = 2
        private const val INFO = "backup.json"
        private const val STAGING = "restore_staging"
        private const val READY = "ready"
        private const val FIXUP = "restore_fixup.json"
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }

        /** Call before the database is opened: puts a confirmed restore in place. */
        fun applyPending(context: Context) {
            val dir = File(context.filesDir, STAGING)
            if (!dir.exists()) return
            val ready = File(dir, READY)
            if (!ready.exists()) { dir.deleteRecursively(); return } // picked but never confirmed
            runCatching {
                val dbFile = context.getDatabasePath(DB_NAME)
                dbFile.parentFile?.mkdirs()
                listOf("", "-wal", "-shm", "-journal").forEach { File(dbFile.path + it).delete() }
                File(dir, DB_NAME).copyTo(dbFile, overwrite = true)
                val photos = File(context.filesDir, "receipts").apply { mkdirs() }
                File(dir, "receipts").listFiles().orEmpty().forEach { it.copyTo(File(photos, it.name), overwrite = true) }
                File(context.filesDir, FIXUP).writeText(ready.readText())
            }.onFailure { Log.e("Larder", "Restore failed", it) }
            dir.deleteRecursively()
        }

        /** Restart the app so a staged restore is applied. */
        fun restart(activity: Activity) {
            val launch = activity.packageManager.getLaunchIntentForPackage(activity.packageName) ?: return
            activity.startActivity(Intent.makeRestartActivityTask(launch.component))
            Runtime.getRuntime().exit(0)
        }
    }

    /** Write everything to [out]: a file the user picked (Drive, Downloads…) or one in the backup folder. */
    suspend fun write(out: Uri): BackupInfo = withContext(Dispatchers.IO) {
        val snapshot = snapshot()
        try {
            val photos = File(context.filesDir, "receipts").listFiles().orEmpty().filter { it.isFile }
            val info = BackupInfo(
                appVersion = BuildConfig.VERSION_NAME, schema = SCHEMA, created = Instant.now().toString(),
                filesDir = context.filesDir.absolutePath, receipts = db.receipts().count(), items = db.items().count(),
                settings = settings?.prefs(),
            )
            context.contentResolver.openOutputStream(out, "wt")!!.use { os ->
                ZipOutputStream(os.buffered()).use { zip ->
                    zip.putNextEntry(ZipEntry(INFO)); zip.write(json.encodeToString(BackupInfo.serializer(), info).toByteArray()); zip.closeEntry()
                    zip.putNextEntry(ZipEntry(DB_NAME)); snapshot.inputStream().use { it.copyTo(zip) }; zip.closeEntry()
                    photos.forEach { f -> zip.putNextEntry(ZipEntry("receipts/${f.name}")); f.inputStream().use { it.copyTo(zip) }; zip.closeEntry() }
                }
            }
            info
        } finally {
            snapshot.delete()
        }
    }

    /**
     * A copy of the database as it is at this moment. Backups also run in the background while
     * the app may be saving, so a plain file copy could catch the file half-updated; SQLite's
     * VACUUM INTO writes a consistent copy (Android 11+). Older phones fold the write-ahead log in
     * and copy the file.
     */
    private fun snapshot(): File {
        val copy = File(context.cacheDir, "backup-snapshot.db").apply { delete() }
        val sql = db.openHelper.writableDatabase
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            sql.execSQL("VACUUM INTO '" + copy.absolutePath.replace("'", "''") + "'")
        } else {
            sql.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
            context.getDatabasePath(DB_NAME).copyTo(copy, overwrite = true)
        }
        return copy
    }

    /** Unpack and check a backup without touching anything in use yet. Throws with a readable message. */
    suspend fun stage(from: Uri): BackupInfo = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, STAGING)
        dir.deleteRecursively()
        File(dir, "receipts").mkdirs()
        var info: BackupInfo? = null
        try {
            context.contentResolver.openInputStream(from)!!.use { input ->
                ZipInputStream(input.buffered()).use { zip ->
                    while (true) {
                        val e = zip.nextEntry ?: break
                        if (e.isDirectory) continue
                        // Only the file name is used: a crafted path can't write outside the folder.
                        val name = File(e.name).name
                        when {
                            e.name == INFO -> info = json.decodeFromString(BackupInfo.serializer(), zip.readBytes().decodeToString())
                            e.name == DB_NAME -> File(dir, DB_NAME).outputStream().use { zip.copyTo(it) }
                            e.name.startsWith("receipts/") && name.isNotBlank() && !name.startsWith(".") ->
                                File(dir, "receipts/$name").outputStream().use { zip.copyTo(it) }
                        }
                    }
                }
            }
            val i = info ?: error("That file isn't a Larder backup.")
            val dbFile = File(dir, DB_NAME)
            require(dbFile.exists() && isSqlite(dbFile)) { "The backup is damaged: its database is missing." }
            require(i.schema <= SCHEMA && userVersion(dbFile) <= SCHEMA) { "This backup is from a newer Larder. Update the app first." }
            i
        } catch (t: Throwable) {
            dir.deleteRecursively()
            throw when (t) {
                // A broken backup.json (this one is an IllegalArgumentException too, with a parser's message).
                is kotlinx.serialization.SerializationException -> IllegalStateException("That file isn't a Larder backup.", t)
                is IllegalArgumentException, is IllegalStateException -> t
                else -> IllegalStateException("Couldn't read that file as a Larder backup.", t)
            }
        }
    }

    /** The user confirmed: restore on the next start. */
    fun confirmStaged(info: BackupInfo) {
        File(context.filesDir, "$STAGING/$READY").writeText(json.encodeToString(BackupInfo.serializer(), info))
    }

    fun discardStaged() { File(context.filesDir, STAGING).deleteRecursively() }

    /**
     * After a restore: point receipt photos at this phone's folder, and remove photos nothing uses
     * any more (those of the data the backup replaced). Photos of scans still in the queue stay.
     */
    suspend fun finishRestore(keep: Set<String>) = withContext(Dispatchers.IO) {
        val fixup = File(context.filesDir, FIXUP)
        if (!fixup.exists()) return@withContext
        runCatching {
            val info = json.decodeFromString(BackupInfo.serializer(), fixup.readText())
            info.settings?.let { settings?.restorePrefs(it) }
            val photos = File(context.filesDir, "receipts")
            val old = File(info.filesDir, "receipts").absolutePath + "/"
            val new = photos.absolutePath + "/"
            if (info.filesDir.isNotBlank() && old != new) db.receipts().movePhotos(old, new)
            val used = db.receipts().everything().flatMap { it.images }.toSet() + keep
            photos.listFiles().orEmpty().filter { it.isFile && it.absolutePath !in used }.forEach { it.delete() }
        }.onFailure { Log.w("Larder", "Restore tidy-up failed", it) }
        fixup.delete()
    }

    private fun isSqlite(f: File) = f.inputStream().use { s -> ByteArray(16).also { s.read(it) }.decodeToString() == "SQLite format 3\u0000" }

    /** SQLite keeps the schema version (Room's database version) at byte 60. */
    private fun userVersion(f: File): Int = f.inputStream().use { s ->
        val b = ByteArray(64); s.read(b)
        ((b[60].toInt() and 0xff) shl 24) or ((b[61].toInt() and 0xff) shl 16) or ((b[62].toInt() and 0xff) shl 8) or (b[63].toInt() and 0xff)
    }
}
