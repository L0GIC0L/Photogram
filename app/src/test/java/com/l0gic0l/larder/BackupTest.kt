package com.l0gic0l.larder

import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.l0gic0l.larder.data.Backup
import com.l0gic0l.larder.data.ItemEntity
import com.l0gic0l.larder.data.LarderDatabase
import com.l0gic0l.larder.data.ReceiptEntity
import com.l0gic0l.larder.domain.Category
import com.l0gic0l.larder.domain.Storage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class BackupTest {
    private val app = ApplicationProvider.getApplicationContext<LarderApp>()

    @Test fun backupRestoresOverOtherData(): Unit = runBlocking {
        val c = app.container
        // The database file outlives a test here: start empty and leave it empty for the tests after this one.
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { c.db.clearAllTables() }
        val photos = File(app.filesDir, "receipts").apply { mkdirs() }
        val photo = File(photos, "a.jpg").apply { writeText("receipt photo") }
        val rid = c.repo.receipts.insert(ReceiptEntity(store = "Aldi", date = LocalDate.of(2026, 12, 12), total = 3.49, imagePaths = photo.absolutePath))
        c.repo.items.insert(ItemEntity(receiptId = rid, name = "Hummus", category = Category.DELI, storage = Storage.FRIDGE, price = 3.49, purchaseDate = LocalDate.of(2026, 12, 12)))

        val zip = File(app.cacheDir, "backup.zip")
        val info = c.backup.write(Uri.fromFile(zip))
        assertEquals(1, info.receipts)
        assertEquals(1, info.items)

        // Things change after the backup...
        c.repo.items.insert(ItemEntity(name = "Later", category = Category.OTHER, storage = Storage.NONE, purchaseDate = LocalDate.of(2026, 12, 14)))
        val later = File(photos, "later.jpg").apply { writeText("newer photo") }
        photo.delete()

        // ...then the backup is restored: staged, confirmed, and applied on the next start.
        val staged = c.backup.stage(Uri.fromFile(zip))
        c.backup.confirmStaged(staged)
        c.db.close()
        Backup.applyPending(app)
        val db = Room.databaseBuilder(app, LarderDatabase::class.java, Backup.DB_NAME).allowMainThreadQueries().build()
        Backup(app, db).finishRestore(keep = emptySet())

        assertEquals(listOf("Hummus"), db.items().everything().map { it.name })
        val restored = db.receipts().everything().single()
        assertEquals("receipt photo", File(restored.images.single()).readText())
        assertFalse("photos of replaced data are tidied away", later.exists())
        assertFalse(File(app.filesDir, "restore_staging").exists())
        db.clearAllTables()
        db.close()
        photos.deleteRecursively()
    }

    @Test fun refusesFilesThatAreNotBackups(): Unit = runBlocking {
        val notZip = File(app.cacheDir, "notes.zip").apply { writeText("hello") }
        val e = runCatching { app.container.backup.stage(Uri.fromFile(notZip)) }.exceptionOrNull()
        assertTrue(e?.message, e?.message?.contains("isn't a Larder backup") == true)
        assertFalse(File(app.filesDir, "restore_staging").exists())
    }

    @Test fun aDamagedBackupSaysSoInPlainWords(): Unit = runBlocking {
        val zip = File(app.cacheDir, "larder-backup.zip")
        java.util.zip.ZipOutputStream(zip.outputStream()).use { z ->
            z.putNextEntry(java.util.zip.ZipEntry("backup.json")); z.write("{\"schema\": 1, \"items\": ".toByteArray()); z.closeEntry()
        }
        val e = runCatching { app.container.backup.stage(Uri.fromFile(zip)) }.exceptionOrNull()
        assertTrue(e?.message, e?.message?.contains("isn't a Larder backup") == true)
        assertFalse(File(app.filesDir, "restore_staging").exists())
    }
}

