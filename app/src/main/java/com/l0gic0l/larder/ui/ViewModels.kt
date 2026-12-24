package com.l0gic0l.larder.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.l0gic0l.larder.LarderApp
import com.l0gic0l.larder.ai.DownloadState
import com.l0gic0l.larder.ai.LlmState
import com.l0gic0l.larder.ai.ModelOption
import com.l0gic0l.larder.data.AppSettings
import com.l0gic0l.larder.data.DraftItem
import com.l0gic0l.larder.data.ScanJob
import com.l0gic0l.larder.data.Enricher
import com.l0gic0l.larder.data.ItemEntity
import com.l0gic0l.larder.data.Overview
import com.l0gic0l.larder.data.MatchSource
import com.l0gic0l.larder.data.ReceiptEntity
import com.l0gic0l.larder.data.ShoppingEntity
import com.l0gic0l.larder.data.UiPrefs
import com.l0gic0l.larder.domain.Category
import com.l0gic0l.larder.domain.ItemStatus
import com.l0gic0l.larder.domain.Duplicates
import com.l0gic0l.larder.domain.Kind
import com.l0gic0l.larder.ui.components.asMoney
import com.l0gic0l.larder.ui.components.long
import com.l0gic0l.larder.domain.PriceInsights
import com.l0gic0l.larder.domain.Prices
import com.l0gic0l.larder.domain.Purchase
import com.l0gic0l.larder.domain.ReceiptParser
import com.l0gic0l.larder.domain.Storage
import com.l0gic0l.larder.notify.ExpiryWorker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate

private val AndroidViewModel.c get() = getApplication<LarderApp>().container

private fun ItemEntity.toPurchase() = Purchase(id, name, brand, store, purchaseDate, price, quantity, category)

data class Stats(
    val monthSpend: Double = 0.0,
    val lastMonthSpend: Double = 0.0,
    val byCategory: List<Pair<Category, Double>> = emptyList(),
    val byStore: List<Triple<String, Double, Int>> = emptyList(),
    val byMonth: List<Pair<String, Double>> = emptyList(),
    val used90: Int = 0,
    val wasted90: Int = 0,
    val wastedValue90: Double = 0.0,
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = c.repo
    private fun <T> kotlinx.coroutines.flow.Flow<T>.state(initial: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), initial)

    val settings: StateFlow<AppSettings?> = c.settings.flow.map<AppSettings, AppSettings?> { it }.state(null)
    val active: StateFlow<List<ItemEntity>?> = repo.items.active().map<List<ItemEntity>, List<ItemEntity>?> { it }.state(null)
    val history = repo.items.history().state(emptyList())
    val receipts = repo.receipts.summaries().state(null)
    val shopping = repo.shopping.all().state(emptyList())
    val llmState: StateFlow<LlmState> = c.llm.state
    val download = c.models.progress().state(DownloadState.Idle)
    val installedModels = c.models.installed
    val importing = c.models.importing
    val aliasCount = repo.aliases.count().state(0)
    /** For Home: food to use soon, what to cook, closing return windows. Matching ideas takes a moment, so off the main thread. */
    val overview: StateFlow<Overview?> = repo.items.active().map<List<ItemEntity>, Overview?> { Overview.of(it, LocalDate.now()) }
        .flowOn(Dispatchers.Default).state(null)

    val query = MutableStateFlow("")
    /** Null until the first search has an answer: "nothing matches" only once it's known. */
    val searchResults: StateFlow<List<ItemEntity>?> = query.debounce(150).flatMapLatest { q ->
        if (q.isBlank()) flowOf(null) else repo.items.search(q.trim())
    }.state(null)

    /** Items you have used up recently that are not back in stock: shopping suggestions. */
    val restock = combine(repo.items.history(), repo.items.active(), repo.shopping.all()) { hist, act, shop ->
        // Compared without sizes or plurals: "Eggs 12ct" is already on the list as "Eggs".
        val have = act.map { Prices.key(it.name) }.toSet()
        val listed = shop.filter { !it.done }.map { Prices.key(it.name) }.toSet()
        hist.filter { it.status == ItemStatus.USED && it.statusDate?.isAfter(LocalDate.now().minusDays(30)) == true }
            .filter { Prices.key(it.name) !in have && Prices.key(it.name) !in listed }
            .distinctBy { Prices.key(it.name) }.take(12)
    }.flowOn(Dispatchers.Default).state(emptyList())

    val stats: StateFlow<Stats> = run {
        val today = LocalDate.now()
        val monthStart = today.withDayOfMonth(1)
        val from90 = today.minusDays(90)
        combine(
            repo.receipts.spendByMonth(monthStart.minusMonths(11)),
            repo.items.spendByCategory(monthStart.minusMonths(2)),
            repo.receipts.spendByStore(monthStart.minusMonths(2)),
            combine(repo.items.usedSince(from90), repo.items.wastedSince(from90), repo.items.wastedValueSince(from90)) { a, b, v -> Triple(a, b, v) },
        ) { months, cats, stores, waste ->
            val thisKey = "%04d-%02d".format(today.year, today.monthValue)
            val last = monthStart.minusMonths(1)
            val lastKey = "%04d-%02d".format(last.year, last.monthValue)
            Stats(
                monthSpend = months.firstOrNull { it.month == thisKey }?.total ?: 0.0,
                lastMonthSpend = months.firstOrNull { it.month == lastKey }?.total ?: 0.0,
                byCategory = cats.mapNotNull { cs -> Category.fromKey(cs.category)?.let { it to cs.total } }.filter { it.first != Category.FEE },
                byStore = stores.map { Triple(it.store, it.total, it.visits) },
                byMonth = months.map { it.month to it.total },
                used90 = waste.first, wasted90 = waste.second, wastedValue90 = waste.third,
            )
        }.state(Stats())
    }

    /** Every purchase, for price history and store comparisons. */
    // Worked out off the main thread: years of purchases are thousands of rows.
    private val purchases: StateFlow<List<Purchase>> = repo.items.all().map { l -> l.map { it.toPurchase() } }.flowOn(Dispatchers.Default).state(emptyList())
    val prices: StateFlow<PriceInsights> = purchases.map { Prices.insights(it, LocalDate.now()) }.flowOn(Dispatchers.Default).state(PriceInsights())
    fun priceHistory(name: String) = purchases.map { Prices.history(it, name) }.flowOn(Dispatchers.Default)

    fun item(id: Long) = repo.items.observe(id)
    fun receipt(id: Long) = repo.receipts.observe(id)
    fun receiptItems(id: Long) = repo.items.forReceipt(id)

    // ---- item actions
    /** Shopping list rows added because food was used up, by item: undo takes them off again. */
    private val autoListed = mutableMapOf<Long, Long>()

    fun setStatus(item: ItemEntity, status: ItemStatus, addToList: Boolean = false) = viewModelScope.launch {
        val auto = !addToList && status == ItemStatus.USED && item.category.isFood && c.settings.current().autoList
        val added = repo.setStatus(item, status, addToList || auto)
        if (auto && added != null) autoListed[item.id] = added
        if (status == ItemStatus.ACTIVE) autoListed.remove(item.id)?.let { repo.shopping.deleteById(it) }
    }
    fun restore(item: ItemEntity) = viewModelScope.launch {
        repo.items.upsert(item)
        autoListed.remove(item.id)?.let { repo.shopping.deleteById(it) }
    }
    fun move(item: ItemEntity, storage: Storage) = viewModelScope.launch { repo.move(item, storage) }
    fun opened(item: ItemEntity) = viewModelScope.launch { repo.markOpened(item) }
    fun save(item: ItemEntity) = viewModelScope.launch { repo.updateItem(item) }
    fun delete(item: ItemEntity) = viewModelScope.launch { repo.items.delete(item) }
    fun addManual(item: ItemEntity) = viewModelScope.launch { repo.addManual(item) }
    fun setExpiry(item: ItemEntity, date: LocalDate) = viewModelScope.launch { repo.setExpiry(item, date) }
    fun deleteReceipt(r: ReceiptEntity, alsoItems: Boolean) = viewModelScope.launch { repo.deleteReceipt(r, alsoItems) }

    // ---- shopping
    fun addShopping(name: String) = viewModelScope.launch {
        if (name.isNotBlank()) {
            val cat = com.l0gic0l.larder.domain.CategoryRules.categorize(com.l0gic0l.larder.domain.Abbreviations.expand(name)) ?: Category.OTHER
            repo.addToShopping(name.trim(), cat)
        }
    }
    fun toggleShopping(s: ShoppingEntity) = viewModelScope.launch { repo.shopping.upsert(s.copy(done = !s.done)) }
    fun deleteShopping(s: ShoppingEntity) = viewModelScope.launch { repo.shopping.delete(s) }
    fun clearDone() = viewModelScope.launch { repo.shopping.clearDone() }

    // ---- catalog lookups (barcode / add)
    suspend fun lookupBarcode(code: String) = c.catalog.byCode(code)
    /** Open Food Facts, for a barcode no catalogue has. Sends only the number. */
    suspend fun lookupOnline(code: String) = c.onlineLookup.lookup(code, exact = true)
    /** Tens of thousands of products: searched off the main thread, or typing stutters. */
    suspend fun searchCatalog(text: String) = withContext(Dispatchers.Default) { c.catalog.all().search(text, 8) }

    // ---- expiry stamp scan
    suspend fun readExpiry(uri: Uri): LocalDate? = ReceiptParser.findExpiryDate(c.ocr.plain(uri))

    // ---- settings
    fun setModel(id: String) = viewModelScope.launch { c.settings.setModel(id); c.llm.release() }
    fun download(opt: ModelOption) = viewModelScope.launch { c.models.start(opt) }
    fun cancelDownload() = viewModelScope.launch { c.models.cancel() }
    fun deleteModel(opt: ModelOption) = viewModelScope.launch {
        c.llm.release(); c.models.delete(opt)
    }
    fun importModel(uri: Uri) = c.models.import(uri)
    fun cancelImport() = c.models.cancelImport()
    fun setGpu(v: Boolean) = viewModelScope.launch { c.settings.setGpu(v); c.llm.release() }
    fun setAi(v: Boolean) = viewModelScope.launch { c.settings.setAi(v) }
    fun setRemindDays(v: Int) = viewModelScope.launch { c.settings.setRemindDays(v) }
    fun setReminderHour(v: Int) = viewModelScope.launch { c.settings.setReminderHour(v); ExpiryWorker.schedule(getApplication(), v) }
    fun changeLook(change: UiPrefs.() -> UiPrefs) = viewModelScope.launch { c.settings.changeLook(change) }
    fun resetSettings() = viewModelScope.launch {
        c.settings.reset()
        c.llm.release()
        ExpiryWorker.schedule(getApplication(), c.settings.current().reminderHour)
    }
    fun setMonthlyBudget(v: Int) = viewModelScope.launch { c.settings.setMonthlyBudget(v) }
    fun setStartTab(v: Tab) = viewModelScope.launch { c.settings.setStartTab(v.name) }
    fun setAutoList(v: Boolean) = viewModelScope.launch { c.settings.setAutoList(v) }
    fun setReturnReminders(v: Boolean) = viewModelScope.launch { c.settings.setReturnReminders(v) }
    fun setOnboarded() = viewModelScope.launch { c.settings.setOnboarded() }
    fun setOnlineBarcodes(v: Boolean) = viewModelScope.launch { c.settings.setOnlineBarcodes(v) }
    fun clearAliases() = viewModelScope.launch { repo.aliases.clear() }
    suspend fun exportCsv(): File = repo.exportCsv()
    suspend fun backup(to: Uri) = c.backup.write(to)
    suspend fun stageRestore(from: Uri) = c.backup.stage(from)

    /** The folder for weekly backups and scan logs: kept accessible across restarts. */
    fun setBackupFolder(uri: Uri) = viewModelScope.launch {
        val cr = getApplication<Application>().contentResolver
        val rw = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { cr.takePersistableUriPermission(uri, rw) }
        val old = c.settings.current().backupFolder
        if (old.isNotBlank() && old != uri.toString()) runCatching { cr.releasePersistableUriPermission(Uri.parse(old), rw) }
        c.settings.setBackupFolder(uri.toString())
    }
    fun setAutoBackup(on: Boolean) = viewModelScope.launch {
        c.settings.setAutoBackup(on)
        runCatching { com.l0gic0l.larder.data.AutoBackupWorker.schedule(getApplication(), on) }
    }
    suspend fun backUpToFolder() = c.backupFolder.backUpNow()
    suspend fun backupsInFolder() = c.backupFolder.list()
    fun setScanLogs(on: Boolean) = viewModelScope.launch { c.settings.setScanLogs(on) }
    fun confirmRestore(info: com.l0gic0l.larder.data.BackupInfo) = c.backup.confirmStaged(info)
    fun discardRestore() = c.backup.discardStaged()

    val testResult = MutableStateFlow<String?>(null)
    fun testModel() = viewModelScope.launch {
        testResult.value = "Loading model…"
        val t0 = System.currentTimeMillis()
        testResult.value = runCatching {
            val reply = c.llm.complete("Answer in one short sentence.", "What does the receipt line \"GV WHL MLK 1G\" mean?")
            "\"$reply\"\n(${(System.currentTimeMillis() - t0) / 100 / 10.0}s including load)"
        }.getOrElse { "Failed: ${it.message}" }
    }
}

// --------------------------------------------------------------------------------------------

data class ScanState(
    val jobId: String? = null,
    val busy: Boolean = false,
    val step: String = "",
    val aiProgress: Pair<Int, Int>? = null,
    /** Receipts ahead of this one in the queue. */
    val ahead: Int = 0,
    val images: List<String> = emptyList(),
    val rows: List<String> = emptyList(),
    val store: String = "",
    val date: LocalDate = LocalDate.now(),
    val subtotal: Double? = null,
    val tax: Double? = null,
    val total: Double? = null,
    val drafts: List<DraftItem> = emptyList(),
    val error: String? = null,
    val failed: Boolean = false,
    val saved: Boolean = false,
    /** A receipt already saved (or waiting in the queue) that this one looks like. */
    val duplicateOf: String? = null,
) {
    val includedSum get() = drafts.filter { it.include }.sumOf { it.price }
}

/**
 * The review screen for one receipt. The reading itself happens in [com.l0gic0l.larder.data.ScanQueue],
 * so leaving this screen never loses a scan: it waits in the queue until checked.
 */
class ScanViewModel(app: Application) : AndroidViewModel(app) {
    private val _state = MutableStateFlow(ScanState())
    val state = _state.asStateFlow()
    val queue = c.queue.jobs
    private var nextKey = 10_000L
    private var watch: kotlinx.coroutines.Job? = null

    /** Queue freshly scanned pages as one receipt and show its progress. */
    fun process(uris: List<Uri>) {
        watch?.cancel()
        _state.value = ScanState(busy = true, step = "Saving scan")
        watch = viewModelScope.launch {
            val id = c.queue.enqueue(uris)
            if (id == null) _state.value = ScanState(error = "Couldn't open that. Use a photo or a PDF without a password.", failed = true)
            else open(id)
        }
    }

    /** Queue each file (photo or PDF) as its own receipt, and show the first. */
    fun importSeparately(uris: List<Uri>) {
        watch?.cancel()
        _state.value = ScanState(busy = true, step = "Saving ${uris.size} receipts")
        watch = viewModelScope.launch {
            val ids = uris.mapNotNull { c.queue.enqueue(listOf(it)) }
            if (ids.isEmpty()) _state.value = ScanState(error = "Couldn't open those files. Photos and PDFs work.", failed = true)
            else open(ids.first())
        }
    }

    fun isPdf(uri: Uri) = c.repo.isPdf(uri)

    /** Show a queued receipt: live progress while it is read, then its items to check. */
    fun open(id: String) {
        watch?.cancel()
        _state.value = ScanState(jobId = id, busy = true, step = "Waiting its turn")
        watch = viewModelScope.launch {
            // first { } keeps listening until the receipt is read, then stops so edits aren't overwritten.
            c.queue.jobs.first { list ->
                val j = list.firstOrNull { it.id == id } ?: return@first false
                when (j.status) {
                    ScanJob.Status.QUEUED, ScanJob.Status.WORKING -> { _state.update {
                        it.copy(
                            busy = true, images = j.images, store = j.store, date = j.date ?: it.date,
                            step = if (j.status == ScanJob.Status.QUEUED) "Waiting its turn" else j.step,
                            aiProgress = if (j.aiTotal > 0) j.aiDone to j.aiTotal else null,
                            ahead = list.count { o -> o.createdAt < j.createdAt && (o.status == ScanJob.Status.QUEUED || o.status == ScanJob.Status.WORKING) },
                        )
                    }; false }
                    ScanJob.Status.READY, ScanJob.Status.FAILED -> {
                        _state.value = ScanState(
                            jobId = id, images = j.images, rows = j.rows, store = j.store, date = j.date ?: j.scannedOn,
                            subtotal = j.subtotal, tax = j.tax, total = j.total, drafts = j.drafts, error = j.error,
                            failed = j.status == ScanJob.Status.FAILED,
                        )
                        if (j.status == ScanJob.Status.READY) checkDuplicate(j)
                        true
                    }
                }
            }
        }
    }

    private fun checkDuplicate(j: ScanJob) = viewModelScope.launch(Dispatchers.Default) {
        // Only a warning: if it can't be worked out, the review carries on without it.
        runCatching { findDuplicate(j) }.getOrNull()?.let { text ->
            _state.update { if (it.jobId == j.id) it.copy(duplicateOf = text) else it }
        }
    }

    private suspend fun findDuplicate(j: ScanJob): String? {
        val date = j.date ?: return null
        val mine = Duplicates.prices(j.rows)
        fun same(d: LocalDate?, total: Double?, rows: List<String>) = Duplicates.likelySame(date, j.total, mine, d, total, Duplicates.prices(rows))
        return c.repo.receipts.onDate(date).firstOrNull { same(it.date, it.total, it.rawText.lines()) }
            ?.let { r -> "${r.store} · ${r.date.long()}" + (r.total?.let { " · ${it.asMoney()}" } ?: "") + ", already saved" }
            ?: c.queue.jobs.value.firstOrNull { o -> o.id != j.id && o.status == ScanJob.Status.READY && same(o.date, o.total, o.rows) }
                ?.let { "Another scan waiting to be checked has the same lines" }
    }

    /** "Keep both": the user knows best. */
    fun dismissDuplicate() = _state.update { it.copy(duplicateOf = null) }

    fun update(d: DraftItem) = _state.update { s -> s.copy(drafts = s.drafts.map { if (it.key == d.key) d else it }) }
    fun toggle(d: DraftItem) = update(d.copy(include = !d.include))
    fun setStore(v: String) = _state.update { it.copy(store = v) }
    fun setDate(v: LocalDate) = _state.update { s ->
        val shift = java.time.temporal.ChronoUnit.DAYS.between(s.date, v)
        s.copy(date = v, drafts = s.drafts.map { d ->
            d.copy(expiry = d.expiry?.plusDays(shift), returnBy = d.returnBy?.plusDays(shift), warrantyUntil = d.warrantyUntil?.plusDays(shift))
        })
    }
    fun setTotal(v: Double?) = _state.update { it.copy(total = v) }
    fun addBlank() = _state.update { s ->
        s.copy(drafts = s.drafts + DraftItem(
            key = nextKey++, raw = "", name = "", brand = "", category = Category.OTHER, storage = Storage.NONE,
            quantity = 1.0, price = 0.0, expiry = null, returnBy = null, warrantyUntil = null, source = MatchSource.MANUAL, edited = true,
        ))
    }
    fun remove(d: DraftItem) = _state.update { s -> s.copy(drafts = s.drafts.filterNot { it.key == d.key }) }

    /** Stop asking the AI; lines it hasn't reached keep the rule-based guess. */
    fun skipAi() { _state.value.jobId?.let(c.queue::skipAi) }

    fun retry() { _state.value.jobId?.let { c.queue.retry(it); open(it) } }

    /** Leave the screen. The receipt stays in the queue (still reading, or ready to check later). */
    fun close() {
        watch?.cancel()
        watch = null
        _state.value = ScanState()
    }

    /** Throw this scan away, photos included. */
    fun discard() {
        _state.value.jobId?.let { c.queue.remove(it, deleteImages = true) }
        close()
    }

    @androidx.annotation.VisibleForTesting
    internal fun showForPreview(s: ScanState) { _state.value = s }

    fun save() = viewModelScope.launch {
        val s = _state.value
        c.repo.saveScan(
            store = s.store.ifBlank { "Unknown store" }, date = s.date, subtotal = s.subtotal, tax = s.tax, total = s.total,
            imagePaths = s.images, rawText = s.rows.joinToString("\n"),
            drafts = s.drafts.filter { it.name.isNotBlank() }.map { d ->
                if (d.category.kind != Kind.FOOD) d.copy(storage = Storage.NONE) else d
            },
        )
        s.jobId?.let { c.queue.remove(it, deleteImages = false) }
        _state.update { it.copy(saved = true) }
    }
}

// --------------------------------------------------------------------------------------------

data class ChatMessage(val fromUser: Boolean, val text: String)

class ChatViewModel(app: Application) : AndroidViewModel(app) {
    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages = _messages.asStateFlow()
    val busy = MutableStateFlow(false)
    val llmState = c.llm.state

    suspend fun modelReady() = c.llm.isAvailable()

    fun send(text: String) {
        if (text.isBlank() || busy.value) return
        val history = _messages.value.chunked(2).filter { it.size == 2 && it[0].fromUser }.map { it[0].text to it[1].text }.takeLast(4)
        _messages.update { it + ChatMessage(true, text) + ChatMessage(false, "") }
        busy.value = true
        viewModelScope.launch {
            try {
                val system = buildSystem()
                c.llm.stream(system, history, text).collect { partial ->
                    _messages.update { list -> list.dropLast(1) + ChatMessage(false, partial) }
                }
            } catch (t: Throwable) {
                _messages.update { list -> list.dropLast(1) + ChatMessage(false, "Sorry, the on-device model failed: ${t.message}") }
            } finally {
                busy.value = false
            }
        }
    }

    fun clear() { _messages.value = emptyList() }

    private suspend fun buildSystem(): String {
        val today = LocalDate.now()
        val active = c.repo.items.activeNow()
        val receipts = c.repo.receipts.everything().sortedByDescending { it.date }.take(15)
        val food = active.filter { it.kind == Kind.FOOD }.sortedBy { it.expiryDate ?: LocalDate.MAX }.take(120)
        val things = active.filter { it.kind != Kind.FOOD }.take(80)
        return buildString {
            appendLine("You are Larder, a concise household assistant living on the user's phone. Today is $today.")
            appendLine("Answer using ONLY the inventory and receipts below. If something is not listed, say so. Keep answers short and practical.")
            appendLine()
            appendLine("FOOD IN STOCK (name | storage | expires):")
            food.forEach { appendLine("- ${it.name} | ${it.storage.label} | ${it.expiryDate ?: "no date"}${if (it.openedDate != null) " | opened" else ""}") }
            appendLine()
            appendLine("OTHER THINGS OWNED (name | category | bought | store | price):")
            things.forEach { appendLine("- ${it.name} | ${it.category.label} | ${it.purchaseDate} | ${it.store} | ${"%.2f".format(it.price)}") }
            appendLine()
            appendLine("RECENT RECEIPTS (store | date | total):")
            receipts.forEach { appendLine("- ${it.store} | ${it.date} | ${it.total?.let { t -> "%.2f".format(t) } ?: "?"}") }
        }
    }
}
