package com.l0gic0l.larder

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.l0gic0l.larder.data.DraftItem
import com.l0gic0l.larder.data.MatchSource
import com.l0gic0l.larder.data.ScanJob
import com.l0gic0l.larder.data.ScanQueue
import com.l0gic0l.larder.domain.Category
import com.l0gic0l.larder.domain.Storage
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class ScanQueueTest {
    private val app = ApplicationProvider.getApplicationContext<LarderApp>()

    @Test fun jobsSurviveARestartAndInterruptedOnesStartOver() {
        val dir = File(app.filesDir, "scan_queue").apply { mkdirs() }
        val draft = DraftItem(1, "PROTEIN GREEK 4PK", "Protein Greek Yogurt", "", Category.DAIRY, Storage.FRIDGE, 1.0, 3.69,
            LocalDate.of(2027, 1, 15), null, null, MatchSource.RULES)
        val ready = ScanJob("ready", 1, listOf("/x.jpg"), ScanJob.Status.READY, store = "Aldi", date = LocalDate.of(2026, 12, 6), drafts = listOf(draft))
        val cut = ScanJob("cut", 2, listOf("/y.jpg"), ScanJob.Status.WORKING, step = "not saved")
        val json = Json { encodeDefaults = false }
        File(dir, "ready.json").writeText(json.encodeToString(ScanJob.serializer(), ready))
        File(dir, "cut.json").writeText(json.encodeToString(ScanJob.serializer(), cut))
        File(dir, "junk.json").writeText("{not json")

        val c = app.container
        val q = ScanQueue(app, c.repo, c.ocr, c.enricher, c.llm)
        val jobs = q.jobs.value
        assertEquals(listOf("ready", "cut"), jobs.map { it.id })
        assertEquals(draft, jobs[0].drafts.single())
        assertEquals(ScanJob.Status.QUEUED, jobs[1].status)
        assertTrue(q.hasQueued())
        assertFalse("unreadable file is dropped", File(dir, "junk.json").exists())

        q.remove("ready", deleteImages = false)
        assertFalse(File(dir, "ready.json").exists())
        assertEquals(listOf("cut"), q.jobs.value.map { it.id })
        q.remove("cut", deleteImages = false)
    }
}
