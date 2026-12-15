package com.l0gic0l.larder.data

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.Log
import com.l0gic0l.larder.BuildConfig
import com.l0gic0l.larder.ai.LlmService
import com.l0gic0l.larder.ai.ModelCatalog
import com.l0gic0l.larder.domain.ParsedReceipt
import com.l0gic0l.larder.domain.ReceiptParser
import com.l0gic0l.larder.ocr.Ocr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import java.util.UUID

object LocalDateSerializer : KSerializer<LocalDate> {
    override val descriptor = PrimitiveSerialDescriptor("LocalDate", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalDate) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalDate = LocalDate.parse(decoder.decodeString())
}

/** One scanned receipt waiting to be read, being read, or ready to check. */
@Serializable
data class ScanJob(
    val id: String,
    val createdAt: Long,
    val images: List<String>,
    val status: Status = Status.QUEUED,
    val store: String = "",
    @Serializable(with = LocalDateSerializer::class) val date: LocalDate? = null,
    val subtotal: Double? = null,
    val tax: Double? = null,
    val total: Double? = null,
    val rows: List<String> = emptyList(),
    val drafts: List<DraftItem> = emptyList(),
    val error: String? = null,
    /** Live progress: shown while working, never saved. */
    @Transient val step: String = "",
    @Transient val aiDone: Int = 0,
    @Transient val aiTotal: Int = 0,
) {
    enum class Status { QUEUED, WORKING, READY, FAILED }

    val scannedOn: LocalDate get() = Instant.ofEpochMilli(createdAt).atZone(ZoneId.systemDefault()).toLocalDate()
}

/**
 * Receipts are read one at a time, in the order scanned: OCR and the AI model are both heavy
 * native code and must not run side by side. Jobs live in files so a scan survives the app
 * being closed; [ScanWorker] keeps the process alive while the queue drains.
 */
class ScanQueue(
    private val context: Context,
    private val repo: Repository,
    private val ocr: Ocr,
    private val enricher: Enricher,
    private val llm: LlmService,
    /** Read for the "Detailed scan logs" switch and the AI settings a log records. */
    private val settings: SettingsStore? = null,
    /** Saves a finished scan log (to the backup folder's Logs folder); false when it couldn't. */
    private val writeLog: suspend (name: String, text: String) -> Boolean = { _, _ -> false },
) {
    private val dir = File(context.filesDir, "scan_queue").apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val _jobs = MutableStateFlow(load())
    val jobs: StateFlow<List<ScanJob>> = _jobs.asStateFlow()

    private val runLock = Mutex()
    @Volatile private var skipAiFor: String? = null

    fun job(id: String): Flow<ScanJob?> = jobs.map { list -> list.firstOrNull { it.id == id } }.distinctUntilChanged()

    /** Copies the scanned pages into app storage and queues them as one receipt. */
    suspend fun enqueue(uris: List<Uri>): String? {
        val paths = repo.persistImages(uris)
        if (paths.isEmpty()) return null
        val job = ScanJob(id = UUID.randomUUID().toString(), createdAt = System.currentTimeMillis(), images = paths)
        put(job, persist = true)
        ScanWorker.start(context)
        return job.id
    }

    /** Take a job off the queue: after saving it, or to throw a scan away (with its photos). */
    fun remove(id: String, deleteImages: Boolean) {
        val job = synchronized(this) {
            val j = _jobs.value.firstOrNull { it.id == id } ?: return
            _jobs.value = _jobs.value.filterNot { it.id == id }
            File(dir, "$id.json").delete()
            j
        }
        if (job.status == ScanJob.Status.WORKING) { skipAiFor = id; llm.cancelCurrent() }
        if (deleteImages) job.images.forEach { File(it).delete() }
    }

    fun retry(id: String) {
        patch(id, persist = true) { it.copy(status = ScanJob.Status.QUEUED, error = null) }
        ScanWorker.start(context)
    }

    /** Stop asking the AI about this receipt; the lines it hasn't reached keep the quick guesses. */
    fun skipAi(id: String) {
        skipAiFor = id
        llm.cancelCurrent()
        patch(id) { it.copy(step = "Finishing without AI") }
    }

    fun hasQueued() = _jobs.value.any { it.status == ScanJob.Status.QUEUED }

    /** Reads queued receipts until none are left. Returns how many became ready to check. */
    suspend fun drain(): Int = runLock.withLock {
        var ready = 0
        while (true) {
            val next = _jobs.value.firstOrNull { it.status == ScanJob.Status.QUEUED } ?: break
            if (process(next)) ready++
        }
        ready
    }

    private suspend fun process(job: ScanJob): Boolean {
        val id = job.id
        skipAiFor = null
        val log = startLog(job)
        var store: String? = null
        patch(id, persist = true) { it.copy(status = ScanJob.Status.WORKING, step = "Reading text") }
        return try {
            log?.section("Reading the text")
            val rows = ArrayList<String>()
            job.images.forEachIndexed { i, path ->
                val f = File(path)
                val t0 = System.nanoTime()
                val page = ocr.rows(Uri.fromFile(f))
                log?.add("Page ${i + 1} (${f.name}, ${f.length() / 1024} KB, ${pixels(f)}): ${page.size} rows in ${ScanLog.since(t0)}")
                rows += page
            }
            log?.block("Text read, row by row:", rows.mapIndexed { i, r -> "${(i + 1).toString().padStart(3)}  $r" }.joinToString("\n").ifEmpty { "(nothing)" })
            val parsed = ReceiptParser.parse(rows)
            store = parsed.store
            val date = parsed.date ?: job.scannedOn
            log?.let { logReceipt(it, rows, parsed, date) }
            patch(id) {
                it.copy(
                    rows = rows, store = parsed.store ?: "", date = date,
                    subtotal = parsed.subtotal, tax = parsed.tax, total = parsed.total, step = "Matching products",
                )
            }
            if (parsed.lines.isEmpty()) {
                log?.add("No priced lines found, so there is nothing to match")
                patch(id, persist = true) {
                    it.copy(status = ScanJob.Status.READY, step = "", error = "No priced lines found. Try a flatter, brighter photo, or add items by hand.")
                }
                return true
            }
            val drafts = enricher.enrich(parsed.store, parsed.lines, date, onProgress = { p ->
                when (p) {
                    is Enricher.Progress.Step -> patch(id) { it.copy(step = p.label) }
                    is Enricher.Progress.Ai -> patch(id) { it.copy(aiDone = p.done, aiTotal = p.total) }
                }
            }, skipAi = { skipAiFor == id }, log = log)
            patch(id, persist = true) { it.copy(status = ScanJob.Status.READY, drafts = drafts, step = "", aiDone = 0, aiTotal = 0) }
            log?.add("Finished: ${drafts.size} items ready to check")
            true
        } catch (c: CancellationException) {
            // The system stopped the worker: put the receipt back so the next run starts it again.
            log?.add("Stopped by Android before the end; the receipt goes back in the queue and starts over")
            patch(id, persist = true) { it.copy(status = ScanJob.Status.QUEUED, step = "") }
            throw c
        } catch (t: Throwable) {
            Log.w("Larder", "Scan failed", t)
            log?.block("Failed:", t.stackTraceToString())
            patch(id, persist = true) { it.copy(status = ScanJob.Status.FAILED, step = "", error = t.message ?: "Scan failed") }
            false
        } finally {
            // Saved even when the scan was stopped: that is when a log helps most.
            if (log != null) withContext(NonCancellable) { saveLog(log, store) }
        }
    }

    /** A new log headed with the app, phone and AI settings while detailed scan logs are on; else null. */
    private suspend fun startLog(job: ScanJob): ScanLog? {
        val s = runCatching { settings?.current() }.getOrNull() ?: return null
        if (!s.scanLogs) return null
        val log = ScanLog()
        log.add("Larder ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) scan log, started ${log.started.format(SHOWN)}")
        log.add("Phone: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        val scanned = Instant.ofEpochMilli(job.createdAt).atZone(ZoneId.systemDefault()).toLocalDateTime()
        log.add("Receipt scanned ${scanned.format(SHOWN)}, ${job.images.size} page${if (job.images.size == 1) "" else "s"}, id ${job.id.take(8)}")
        val model = ModelCatalog.byId(s.modelId)?.name ?: "none chosen"
        val ai = when {
            !s.useAi -> "off"
            llm.isAvailable() -> "on"
            else -> "on, but its model isn't downloaded"
        }
        log.add("AI: $ai; model $model on the ${if (s.useGpu) "GPU" else "CPU"}")
        log.add("Online barcode lookup: ${if (s.onlineBarcodes) "on" else "off"}")
        return log
    }

    private fun logReceipt(log: ScanLog, rows: List<String>, p: ParsedReceipt, date: LocalDate) {
        log.section("The receipt as read")
        log.add("Store: ${p.store ?: "not found"}")
        log.add("Date: " + if (p.date != null) "${p.date}" else "$date (none could be read, so the scan date is used)")
        log.add("Subtotal ${ScanLog.money(p.subtotal)}, tax ${ScanLog.money(p.tax)}, total ${ScanLog.money(p.total)}")
        val sum = p.itemsSum
        val gap = p.subtotal?.let { it - sum }
        log.add(
            "${p.lines.size} priced lines adding up to ${ScanLog.money(sum)}" + when {
                gap == null -> ""
                abs(gap) < 0.005 -> ", the same as the subtotal"
                else -> ", ${ScanLog.money(abs(gap))} ${if (gap > 0) "less" else "more"} than the subtotal: a line may be missed or misread"
            },
        )
        p.lines.forEachIndexed { i, l ->
            log.add(
                "#${i + 1} \"${l.name}\" ${ScanLog.quantity(l.quantity)}${ScanLog.money(l.price)}" +
                    (if (l.discount > 0) ", discount ${ScanLog.money(l.discount)}" else "") +
                    (l.code?.let { ", code $it" } ?: "") + "  from \"${l.raw}\"",
            )
        }
        val unread = rows.map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { r -> r.isNotEmpty() && p.lines.none { it.raw.contains(r) } }
        log.block("Rows not read as items (the header, totals, payment, and anything missed):", unread.joinToString("\n").ifEmpty { "(none)" })
    }

    private suspend fun saveLog(log: ScanLog, store: String?) {
        val tag = store.orEmpty().lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(24)
        val name = "scan-${log.started.format(FILE_STAMP)}${if (tag.isEmpty()) "" else "-$tag"}.txt"
        val saved = runCatching { writeLog(name, log.text()) }
            .onFailure { Log.w("Larder", "Couldn't save the scan log", it) }.getOrDefault(false)
        if (!saved) Log.w("Larder", "The scan log $name wasn't saved: is the backup folder still there?")
    }

    /** "3024 x 4032 px", from the image's header without decoding it. */
    private fun pixels(f: File): String {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        return if (o.outWidth > 0) "${o.outWidth} x ${o.outHeight} px" else "size unknown"
    }

    /** Update a job that is still queued; a job removed meanwhile stays removed. */
    private fun patch(id: String, persist: Boolean = false, f: (ScanJob) -> ScanJob) = synchronized(this) {
        val cur = _jobs.value.firstOrNull { it.id == id } ?: return@synchronized
        put(f(cur), persist)
    }

    private fun put(job: ScanJob, persist: Boolean) = synchronized(this) {
        _jobs.value = (_jobs.value.filterNot { it.id == job.id } + job).sortedBy { it.createdAt }
        if (persist) {
            val tmp = File(dir, "${job.id}.json.tmp")
            tmp.writeText(json.encodeToString(ScanJob.serializer(), job))
            tmp.renameTo(File(dir, "${job.id}.json"))
        }
    }

    private companion object {
        val SHOWN: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        val FILE_STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss")
    }

    private fun load(): List<ScanJob> =
        dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty().mapNotNull { f ->
            runCatching { json.decodeFromString(ScanJob.serializer(), f.readText()) }
                .onFailure { Log.w("Larder", "Dropping unreadable scan ${f.name}", it); f.delete() }
                .getOrNull()
        }.map {
            // A receipt that was being read when the app died starts over.
            if (it.status == ScanJob.Status.WORKING) it.copy(status = ScanJob.Status.QUEUED) else it
        }.sortedBy { it.createdAt }
}
