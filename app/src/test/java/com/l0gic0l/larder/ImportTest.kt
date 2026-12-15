package com.l0gic0l.larder

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ImportTest {
    private val app = ApplicationProvider.getApplicationContext<LarderApp>()

    @Test fun photosAreCopiedAndBrokenPdfsSkipped(): Unit = runBlocking {
        val repo = app.container.repo
        val photo = File(app.cacheDir, "receipt.png").apply { writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3)) }
        val pdf = File(app.cacheDir, "e-receipt").apply { writeText("%PDF-1.7 not really a pdf") }
        assertFalse(repo.isPdf(Uri.fromFile(photo)))
        assertTrue(repo.isPdf(Uri.fromFile(pdf)))

        val saved = repo.persistImages(listOf(Uri.fromFile(photo), Uri.fromFile(pdf)))
        // The photo is kept byte for byte; the unreadable PDF is skipped instead of failing the import.
        assertEquals(1, saved.size)
        assertTrue(File(saved.single()).readBytes().contentEquals(photo.readBytes()))
        File(saved.single()).delete()
    }
}
