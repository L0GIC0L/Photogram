package com.l0gic0l.larder

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.l0gic0l.larder.ai.LlmService
import com.l0gic0l.larder.data.Enricher
import com.l0gic0l.larder.data.ScanJob
import com.l0gic0l.larder.data.ScanQueue
import com.l0gic0l.larder.ocr.Ocr
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** "Detailed scan logs": each receipt read writes a step-by-step log to the backup folder's Logs folder. */
@RunWith(AndroidJUnit4::class)
class ScanLogTest {
    private val app = ApplicationProvider.getApplicationContext<LarderApp>()
    private val c get() = app.container
    private val queueDir get() = File(app.filesDir, "scan_queue")
    private val image get() = File(app.filesDir, "receipt-page.jpg")

    private val receipt = """
        ALDI
        811208 SN ORG HUMMUS 3.49 FA
        702114 FF WHL MILK 1G 2.89 FA
        ZQX FRBL 4.99 FA
        SUBTOTAL 11.37
        TAX 0.00
        TOTAL 11.37
        12/10/26 18:42
    """.trimIndent().lines()

    private val written = mutableListOf<Pair<String, String>>()
    private val prompts = mutableListOf<String>()

    private val ocr = object : Ocr(app) {
        override suspend fun rows(uri: Uri) = receipt
    }

    /** Answers every line of a request as the same made-up product. */
    private val ai by lazy {
        object : LlmService(app, c.settings, c.models) {
            override suspend fun isAvailable() = true
            override suspend fun complete(system: String, prompt: String, temperature: Double, maxTokens: Int?): String {
                prompts += prompt
                val n = prompt.lines().count { Regex("^\\d+\\. ").containsMatchIn(it) }
                return (1..n).joinToString(",", "[", "]") {
                    """{"i":$it,"name":"Frobble Paste","brand":"","category":"DELI","storage":"FRIDGE","days":30}"""
                }
            }
        }
    }

    private fun queue(ocr: Ocr = this.ocr) =
        ScanQueue(app, c.repo, ocr, Enricher(c.catalog, c.db.aliases(), ai), ai, c.settings) { name, text -> written += name to text; true }

    @Before fun setUp(): Unit = runBlocking {
        queueDir.deleteRecursively()
        queueDir.mkdirs()
        image.writeBytes(byteArrayOf(1, 2, 3))
        val job = ScanJob("logged", System.currentTimeMillis(), listOf(image.path))
        File(queueDir, "logged.json").writeText(Json.encodeToString(ScanJob.serializer(), job))
    }

    @After fun tearDown(): Unit = runBlocking {
        c.settings.setScanLogs(false)
        queueDir.deleteRecursively()
        image.delete()
    }

    @Test fun aScanWritesWhatWasReadAndEveryDecision(): Unit = runBlocking {
        c.settings.setScanLogs(true)
        val q = queue()
        assertEquals(1, q.drain())
        assertEquals(ScanJob.Status.READY, q.jobs.value.single().status)

        val (name, log) = written.single()
        assertTrue(name, name.matches(Regex("scan-\\d{4}-\\d{2}-\\d{2}-\\d{6}-aldi\\.txt")))
        val expected = listOf(
            // What it ran on
            "scan log, started", "Phone: ", "AI: on", "Online barcode lookup: off",
            // OCR: every row, numbered
            "Page 1 (receipt-page.jpg", ": 8 rows in ", "  1  ALDI", "  4  ZQX FRBL 4.99 FA",
            // The parser's view, with what it skipped
            "Store: Aldi", "Date: 2026-12-10", "Subtotal 11.37, tax 0.00, total 11.37",
            "3 priced lines adding up to 11.37, the same as the subtotal",
            "#1 \"SN ORG HUMMUS\" 3.49, code 811208  from \"811208 SN ORG HUMMUS 3.49 FA\"",
            "Rows not read as items", "    SUBTOTAL 11.37", "    12/10/26 18:42",
            // How each line was matched, and its date
            "Store: Aldi, matched against its product catalogue",
            "#3 \"ZQX FRBL\" 4.99: ", "the AI will be asked what it is", "days, shelf-life table)",
            // The AI's request and answer
            "== Asking the on-device AI ==", "1 line, up to 5 per request", "Instructions sent with each request:", "Prompt:", "1. ZQX FRBL",
            "Reply after ", "\"name\":\"Frobble Paste\"", "#3: the AI says name \"Frobble Paste\"",
            // The end result
            "== Ready to check ==", "\"Frobble Paste\", Deli & prepared, Fridge, expires 2027-01-09 (30 days, the AI's estimate) (AI)",
            "Finished: 3 items ready to check",
        )
        expected.forEach { assertTrue("log is missing <$it>:\n$log", log.contains(it)) }
        assertEquals(1, prompts.size)
    }

    @Test fun nothingIsWrittenWhileTheSwitchIsOff(): Unit = runBlocking {
        c.settings.setScanLogs(false)
        assertEquals(1, queue().drain())
        assertEquals(emptyList<Pair<String, String>>(), written)
    }

    @Test fun aFailedScanStillLeavesItsLog(): Unit = runBlocking {
        c.settings.setScanLogs(true)
        val broken = object : Ocr(app) {
            override suspend fun rows(uri: Uri): List<String> = error("The photo could not be opened")
        }
        val q = queue(broken)
        assertEquals(0, q.drain())
        assertEquals(ScanJob.Status.FAILED, q.jobs.value.single().status)
        val (name, log) = written.single()
        assertTrue(name, name.matches(Regex("scan-\\d{4}-\\d{2}-\\d{2}-\\d{6}\\.txt")))
        assertTrue(log, log.contains("Failed:") && log.contains("The photo could not be opened") && log.contains("at com.l0gic0l.larder"))
    }

    @Test fun logsGoInALogsFolderAndOnlyTheNewestAreKept(): Unit = runBlocking {
        val dir = File(app.filesDir, "Sync/Larder").apply { deleteRecursively(); mkdirs() }
        try {
            c.settings.setBackupFolder(Uri.fromFile(dir).toString())
            val logs = File(dir, "Logs").apply { mkdirs() }
            (1..52).forEach { File(logs, "scan-2026-11-01-%06d.txt".format(it)).writeText("old") }
            File(logs, "my-notes.txt").writeText("not ours")
            assertTrue(c.backupFolder.writeLog("scan-2026-12-15-101500-aldi.txt", "new"))
            val names = logs.list()!!.toSet()
            assertTrue(names.sorted().toString(), "scan-2026-12-15-101500-aldi.txt" in names)
            assertEquals("new", File(logs, "scan-2026-12-15-101500-aldi.txt").readText())
            assertTrue("my-notes.txt" in names)
            assertEquals(50, names.count { it.startsWith("scan-") })
            // The oldest went: the new one and the 49 before it stay.
            assertTrue("scan-2026-11-01-000004.txt" in names && "scan-2026-11-01-000003.txt" !in names)
        } finally {
            c.settings.setBackupFolder("")
            dir.deleteRecursively()
        }
    }
}
