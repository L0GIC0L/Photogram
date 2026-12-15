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

    /** A provider like Google Drive's: says what a file is, but opening it means a download. */
    class SlowFiles : android.content.ContentProvider() {
        companion object { var opened = 0 }
        override fun onCreate() = true
        override fun getType(uri: Uri) = if (uri.lastPathSegment!!.endsWith(".pdf")) "application/pdf" else "image/jpeg"
        override fun openFile(uri: Uri, mode: String): android.os.ParcelFileDescriptor {
            opened++
            val f = File(context!!.cacheDir, uri.lastPathSegment!!).apply { writeBytes(byteArrayOf(1, 2, 3, 4, 5)) }
            return android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
        }
        override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = null
        override fun insert(u: Uri, v: android.content.ContentValues?) = null
        override fun update(u: Uri, v: android.content.ContentValues?, s: String?, a: Array<String>?) = 0
        override fun delete(u: Uri, s: String?, a: Array<String>?) = 0
    }

    @Test fun aFileThatSaysWhatItIsIsNotOpenedToCheck() {
        org.robolectric.Robolectric.setupContentProvider(SlowFiles::class.java, "larder.test.files")
        SlowFiles.opened = 0
        val repo = app.container.repo
        assertFalse(repo.isPdf(Uri.parse("content://larder.test.files/receipt.jpg")))
        assertTrue(repo.isPdf(Uri.parse("content://larder.test.files/e-receipt.pdf")))
        assertEquals(0, SlowFiles.opened)
    }
}
