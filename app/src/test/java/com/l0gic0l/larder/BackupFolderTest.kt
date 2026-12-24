package com.l0gic0l.larder

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.l0gic0l.larder.data.AutoBackupWorker
import com.l0gic0l.larder.data.Backup
import com.l0gic0l.larder.data.BackupFolder
import com.l0gic0l.larder.data.ItemEntity
import com.l0gic0l.larder.data.LarderDatabase
import com.l0gic0l.larder.data.ThemeMode
import com.l0gic0l.larder.domain.Category
import com.l0gic0l.larder.domain.Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/** Weekly backups into a folder the user syncs (Syncthing), and restoring from it. */
@RunWith(AndroidJUnit4::class)
class BackupFolderTest {
    private val app = ApplicationProvider.getApplicationContext<LarderApp>()
    private val c get() = app.container
    private lateinit var dir: File

    @Before fun setUp(): Unit = runBlocking {
        dir = File(app.filesDir, "Sync/Larder").apply { deleteRecursively(); mkdirs() }
        c.settings.setBackupFolder(Uri.fromFile(dir).toString())
        withContext(Dispatchers.IO) {
            c.db.clearAllTables()
            c.db.items().insert(ItemEntity(name = "Hummus", category = Category.DELI, storage = Storage.FRIDGE, purchaseDate = LocalDate.of(2026, 12, 12)))
        }
    }

    @After fun tearDown(): Unit = runBlocking {
        c.settings.setBackupFolder("")
        c.settings.changeLook { copy(theme = ThemeMode.SYSTEM) }
        c.settings.setRemindDays(2)
        c.settings.setMonthlyBudget(0)
        c.settings.setAutoList(false)
        // The restore test closes this database itself.
        if (c.db.isOpen) withContext(Dispatchers.IO) { c.db.clearAllTables() }
        dir.deleteRecursively()
    }

    private fun at(t: LocalDateTime) = BackupFolder(app, c.settings, c.backup) { t }

    @Test fun backsUpIntoTheFolderUnderItsFinalNameOnly(): Unit = runBlocking {
        val e = at(LocalDateTime.of(2026, 12, 15, 11, 30)).backUpNow()
        assertEquals("Larder-backup-2026-12-15-1130.zip", e.name)
        // No half-written file for a syncing app to pick up.
        assertEquals(listOf(e.name), dir.list()!!.toList())
        val s = c.settings.current()
        assertEquals(e.name, s.lastBackupName)
        assertEquals("", s.lastBackupError)
        assertTrue(s.lastBackupAt > 0 && s.lastBackupSize > 0)
        // It is a whole backup: it checks out for a restore.
        assertEquals(1, c.backup.stage(e.uri).items)
        c.backup.discardStaged()
    }

    @Test fun keepsTheNewestFewAndNothingElseIsTouched(): Unit = runBlocking {
        (1..6).forEach { File(dir, "Larder-backup-2026-11-0$it-0900.zip").writeText("old") }
        File(dir, "Larder backup 2026-10-01.zip").writeText("saved by hand")
        File(dir, "notes.txt").writeText("not ours")
        File(dir, "Larder-backup-2026-11-30-0900.zip.partial").writeText("interrupted")
        val e = at(LocalDateTime.of(2026, 12, 15, 11, 30)).backUpNow()
        assertEquals(
            listOf(
                "Larder backup 2026-10-01.zip", "Larder-backup-2026-11-04-0900.zip", "Larder-backup-2026-11-05-0900.zip",
                "Larder-backup-2026-11-06-0900.zip", e.name, "notes.txt",
            ).sorted(),
            dir.list()!!.sorted(),
        )
    }

    @Test fun listsLarderBackupsNewestFirst(): Unit = runBlocking {
        val older = at(LocalDateTime.of(2026, 12, 1, 9, 0)).backUpNow()
        val newer = at(LocalDateTime.of(2026, 12, 8, 9, 0)).backUpNow()
        File(dir, older.name).setLastModified(1_000_000_000_000)
        File(dir, newer.name).setLastModified(1_000_000_500_000)
        File(dir, "Larder backup 2026-10-01.zip").apply { writeText("by hand"); setLastModified(900_000_000_000) }
        File(dir, "photos.zip").writeText("someone else's")
        assertEquals(
            listOf(newer.name, older.name, "Larder backup 2026-10-01.zip"),
            c.backupFolder.list().map { it.name },
        )
    }

    @Test fun aFolderThatIsGoneSaysToChooseItAgain(): Unit = runBlocking {
        dir.deleteRecursively()
        val e = runCatching { c.backupFolder.backUpNow() }.exceptionOrNull()
        assertTrue(e?.message, e?.message?.contains("Choose it again") == true)
        assertTrue(c.settings.current().lastBackupError.isNotBlank())
    }

    @Test fun noFolderNoBackup(): Unit = runBlocking {
        c.settings.setBackupFolder("")
        val e = runCatching { c.backupFolder.backUpNow() }.exceptionOrNull()
        assertEquals("Choose a backup folder first.", e?.message)
    }

    @Test fun weeklyBackupsAreScheduledAndStopped() {
        runCatching { WorkManager.initialize(app, Configuration.Builder().setExecutor { }.build()) }
        val wm = WorkManager.getInstance(app)
        AutoBackupWorker.schedule(app, true)
        val on = wm.getWorkInfosForUniqueWork(AutoBackupWorker.NAME).get().single()
        assertEquals(WorkInfo.State.ENQUEUED, on.state)
        assertEquals(TimeUnit.DAYS.toMillis(7), on.periodicityInfo?.repeatIntervalMillis)
        AutoBackupWorker.schedule(app, false)
        assertEquals(WorkInfo.State.CANCELLED, wm.getWorkInfosForUniqueWork(AutoBackupWorker.NAME).get().single().state)
    }

    @Test fun aRestoreBringsBackTheSettingsToo(): Unit = runBlocking {
        c.settings.changeLook { copy(theme = ThemeMode.DARK) }
        c.settings.setRemindDays(5)
        c.settings.setMonthlyBudget(450)
        c.settings.setAutoList(true)
        val e = c.backupFolder.backUpNow()
        c.settings.changeLook { copy(theme = ThemeMode.LIGHT) }
        c.settings.setRemindDays(1)
        c.settings.setMonthlyBudget(0)
        c.settings.setAutoList(false)

        c.backup.confirmStaged(c.backup.stage(e.uri))
        c.db.close()
        Backup.applyPending(app)
        val db = LarderDatabase.build(app)
        try {
            Backup(app, db, c.settings).finishRestore(keep = emptySet())
            val s = c.settings.current()
            assertEquals(ThemeMode.DARK, s.look.theme)
            assertEquals(5, s.remindDays)
            assertEquals(450, s.monthlyBudget)
            assertEquals(true, s.autoList)
            // This phone's own folder stays chosen.
            assertEquals(Uri.fromFile(dir).toString(), s.backupFolder)
            assertEquals(listOf("Hummus"), withContext(Dispatchers.IO) { db.items().everything() }.map { it.name })
            withContext(Dispatchers.IO) { db.clearAllTables() }
        } finally {
            db.close()
        }
    }
}
