package com.l0gic0l.larder

import android.app.DownloadManager
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.l0gic0l.larder.ai.DownloadState
import com.l0gic0l.larder.ai.ImportState
import com.l0gic0l.larder.ai.ModelCatalog
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDownloadManager
import java.io.File
import java.io.RandomAccessFile

/** Downloaded and imported AI models: noticed, chosen and replaced. The files are sparse, so they take no space. */
@RunWith(AndroidJUnit4::class)
class ModelTest {
    private val app = ApplicationProvider.getApplicationContext<LarderApp>()
    private val c get() = app.container
    private val gemma = ModelCatalog.options.first()
    private val mine = ModelCatalog.IMPORTED

    @Before @After fun tidy(): Unit = runBlocking {
        c.models.dir().deleteRecursively()
        c.settings.setModel(""); c.settings.setImportedModel(""); c.settings.setDownload(-1, "")
        c.settings.setAi(true)
    }

    private fun model(f: File, size: Long) = f.also { RandomAccessFile(it, "rw").use { r -> r.write("LITERTLM".toByteArray()); r.setLength(size) } }

    /** Starts a download and ends it as DownloadManager would, with [status] and whatever [write] leaves on disk. */
    private suspend fun download(status: Int, write: (File) -> Unit = {}) {
        c.models.start(gemma)
        val dm = shadowOf(app.getSystemService(DownloadManager::class.java))
        val request = shadowOf(dm.getRequest(c.settings.current().downloadId)) as ShadowDownloadManager.ShadowRequest
        write(File(request.destination.path!!))
        request.setStatus(status)
    }

    private suspend fun import(f: File): ImportState {
        c.models.import(Uri.fromFile(f))
        return withTimeout(20_000) { c.models.importing.first { it !is ImportState.Copying } }
    }

    @Test fun aFinishedDownloadIsUsedWithoutOpeningSettings(): Unit = runBlocking {
        // Another size than the catalogue says, as when the file online was replaced.
        download(DownloadManager.STATUS_SUCCESSFUL) { model(it, gemma.sizeBytes + 4096) }
        assertTrue(c.llm.isAvailable())
        assertEquals(gemma.id, c.settings.current().modelId)
        assertEquals(-1L, c.settings.current().downloadId)
        assertEquals(listOf(gemma), c.models.installed.value)
    }

    @Test fun aRunningDownloadIsNotAModelYet(): Unit = runBlocking {
        download(DownloadManager.STATUS_RUNNING) { model(it, gemma.sizeBytes) }
        assertTrue(c.models.settle() is DownloadState.Running)
        assertFalse(c.llm.isAvailable())
    }

    @Test fun somethingElseThanAModelIsRefused(): Unit = runBlocking {
        download(DownloadManager.STATUS_SUCCESSFUL) { it.writeText("<html>Sign in</html>") }
        assertTrue(c.models.settle() is DownloadState.Failed)
        assertFalse(c.llm.isAvailable())
    }

    @Test fun findsTheModelAnOlderLarderDownloaded(): Unit = runBlocking {
        model(c.models.file(gemma), gemma.sizeBytes + 4096)
        assertEquals(gemma, c.models.chosen())
    }

    @Test fun aHalfDownloadedModelOfAnOlderLarderDoesNotCount(): Unit = runBlocking {
        model(c.models.file(gemma), gemma.sizeBytes / 2)
        assertNull(c.models.chosen())
    }

    @Test fun importsAFileAndUsesIt(): Unit = runBlocking {
        model(c.models.file(gemma), gemma.sizeBytes)
        c.models.settle()
        val picked = model(File(app.cacheDir, "My model.litertlm"), 3_000_000)
        assertEquals(ImportState.Idle, import(picked))
        assertEquals(mine, c.models.chosen())
        assertEquals("My model.litertlm", c.settings.current().importedModel)
        assertEquals(3_000_000L, c.models.file(mine).length())
        // Deleting it goes back to the one still there.
        c.models.delete(mine)
        assertEquals(gemma, c.models.chosen())
    }

    @Test fun aWrongFileKeepsTheImportedOne(): Unit = runBlocking {
        import(model(File(app.cacheDir, "good.litertlm"), 2_000_000))
        val state = import(File(app.cacheDir, "photo.jpg").apply { writeText("not a model at all") })
        assertTrue("$state", state is ImportState.Failed && "photo.jpg" in state.reason)
        assertEquals("good.litertlm", c.settings.current().importedModel)
        assertEquals(mine, c.models.chosen())
        assertEquals(listOf(mine.fileName), c.models.dir().list()!!.toList())
    }

    @Test fun anotherImportCanFollowRightAway(): Unit = runBlocking {
        val good = model(File(app.cacheDir, "good.litertlm"), 2_000)
        val bad = File(app.cacheDir, "photo.jpg").apply { writeText("not a model at all") }
        repeat(300) {
            assertEquals("round $it", ImportState.Idle, import(good))
            assertTrue("round $it", import(bad) is ImportState.Failed)
        }
    }
}
