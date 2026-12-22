package com.l0gic0l.larder.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.room.withTransaction
import com.l0gic0l.larder.domain.Category
import com.l0gic0l.larder.domain.ItemStatus
import com.l0gic0l.larder.domain.Kind
import com.l0gic0l.larder.domain.NameCase
import com.l0gic0l.larder.domain.Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID

class Repository(
    private val context: Context,
    val db: LarderDatabase,
) {
    companion object {
        /** A receipt is a page or two; anything longer is likely the wrong file. */
        const val MAX_PDF_PAGES = 10
    }

    val items get() = db.items()
    val receipts get() = db.receipts()
    val shopping get() = db.shopping()
    val aliases get() = db.aliases()

    /**
     * Copies scanner output, shared photos or PDF receipts (temporary URIs) into app storage so the
     * receipt image stays available. A PDF becomes one image per page.
     */
    suspend fun persistImages(uris: List<Uri>): List<String> = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "receipts").apply { mkdirs() }
        uris.flatMap { uri ->
            runCatching {
                if (isPdf(uri)) renderPdf(uri, dir)
                else {
                    val f = File(dir, "${UUID.randomUUID()}.jpg")
                    context.contentResolver.openInputStream(uri)!!.use { input -> f.outputStream().use { input.copyTo(it) } }
                    listOf(f.absolutePath)
                }
            }.onFailure { android.util.Log.w("Larder", "Couldn't import $uri", it) }.getOrDefault(emptyList())
        }
    }

    fun isPdf(uri: Uri): Boolean {
        val type = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        if (type == "application/pdf") return true
        // Trust a provider that says what the file is: opening one from a cloud drive means downloading it.
        if (type != null && type != "application/octet-stream") return false
        return runCatching {
            context.contentResolver.openInputStream(uri)!!.use { s -> ByteArray(5).also { s.read(it) }.decodeToString() == "%PDF-" }
        }.getOrDefault(false)
    }

    /** Each page of a PDF (an emailed e-receipt) as a white-backed image at about 200 dpi, for the OCR. */
    private fun renderPdf(uri: Uri, dir: File): List<String> {
        // PdfRenderer needs a seekable file; shared content often isn't one.
        val tmp = File(context.cacheDir, "import-${UUID.randomUUID()}.pdf")
        try {
            context.contentResolver.openInputStream(uri)!!.use { input -> tmp.outputStream().use { input.copyTo(it) } }
            return ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { pdf ->
                    (0 until minOf(pdf.pageCount, MAX_PDF_PAGES)).map { i ->
                        pdf.openPage(i).use { page ->
                            val scale = minOf(200f / 72f, 8000f / maxOf(page.width, page.height))
                            val bmp = Bitmap.createBitmap(
                                (page.width * scale).toInt().coerceAtLeast(1), (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888,
                            )
                            bmp.eraseColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val f = File(dir, "${UUID.randomUUID()}.jpg")
                            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                            bmp.recycle()
                            f.absolutePath
                        }
                    }
                }
            }
        } finally {
            tmp.delete()
        }
    }

    suspend fun saveScan(
        store: String,
        date: LocalDate,
        subtotal: Double?,
        tax: Double?,
        total: Double?,
        imagePaths: List<String>,
        rawText: String,
        drafts: List<DraftItem>,
    ): Long = db.withTransaction {
        val rid = receipts.insert(
            ReceiptEntity(
                store = store, date = date, subtotal = subtotal, tax = tax, total = total,
                imagePaths = imagePaths.joinToString("|"), rawText = rawText,
            )
        )
        val keep = drafts.filter { it.include }
        items.insertAll(keep.map { it.toEntity(rid, store, date) })
        // Learn from anything the user corrected, and from AI answers, so the same line is instant next time.
        keep.filter { it.edited || it.source == MatchSource.AI }.forEach { d ->
            remember(d.raw, d.name, d.brand, d.category, d.storage, shelfDays(d.category, date, d.expiry, d.expiryManual, null))
        }
        // Anything bought that was on the shopping list gets ticked off.
        keep.forEach { d -> shopping.findOpen(d.name)?.let { shopping.upsert(it.copy(done = true)) } }
        rid
    }

    suspend fun updateItem(item: ItemEntity, learn: Boolean = true) {
        items.upsert(item)
        if (learn && item.rawName.isNotBlank()) {
            remember(
                item.rawName, item.name, item.brand, item.category, item.storage,
                shelfDays(item.category, item.purchaseDate, item.expiryDate, !item.expiryEstimated, item.openedDate),
            )
        }
    }

    /** The date read from the package (typed or scanned): it replaces the estimate and is remembered. */
    suspend fun setExpiry(item: ItemEntity, date: LocalDate) = updateItem(item.copy(expiryDate = date, expiryEstimated = false))

    /**
     * Remember a receipt line's product. A shelf life learned earlier is kept unless a new one is
     * given, or the product now lives somewhere else (fridge days say nothing about the freezer).
     */
    private suspend fun remember(raw: String, name: String, brand: String, category: Category, storage: Storage, shelfDays: Int?) {
        val key = aliasKey(raw)
        val days = shelfDays ?: aliases.get(key)?.takeIf { it.storage == storage }?.shelfDays
        aliases.upsert(AliasEntity(key, name, brand, category, storage, shelfDays = days))
    }

    /** Days from purchase to a date the user set on a sealed food package, if it's believable. */
    private fun shelfDays(category: Category, purchase: LocalDate, expiry: LocalDate?, setByUser: Boolean, opened: LocalDate?): Int? {
        if (!setByUser || expiry == null || opened != null || category.kind != Kind.FOOD) return null
        return ChronoUnit.DAYS.between(purchase, expiry).toInt().takeIf { it in 1..1095 }
    }

    /** Returns the shopping list row it added, when it added one. */
    suspend fun setStatus(item: ItemEntity, status: ItemStatus, addToList: Boolean = false): Long? {
        items.upsert(item.copy(status = status, statusDate = if (status == ItemStatus.ACTIVE) null else LocalDate.now()))
        return if (addToList) addToShopping(item.name, item.category) else null
    }

    /**
     * Recomputes estimated dates with the current shelf-life table. Dates the user entered or
     * scanned, and opened items, are left alone. Returns how many items changed.
     */
    suspend fun reEstimateExpiries(): Int {
        var changed = 0
        for (item in items.activeNow()) {
            if (!item.expiryEstimated || item.openedDate != null || item.category.kind != Kind.FOOD) continue
            val learned = item.rawName.takeIf { it.isNotBlank() }?.let { aliases.get(aliasKey(it)) }
                ?.takeIf { it.storage == item.storage }?.shelfDays
            val fresh = learned?.let { item.purchaseDate.plusDays(it.toLong()) }
                ?: estimateExpiry(item.category, item.storage, item.purchaseDate, item.name) ?: continue
            if (fresh != item.expiryDate) { items.upsert(item.copy(expiryDate = fresh)); changed++ }
        }
        return changed
    }

    /**
     * Names saved from catalogues in capitals ("WHOLE MILK") in title case, as new scans now give
     * them. Names typed by hand stay as typed. Returns how many items changed.
     */
    suspend fun tidyNames(): Int = db.withTransaction {
        var changed = 0
        for (item in items.everything()) {
            if (item.source == MatchSource.MANUAL) continue
            val name = NameCase.tidy(item.name)
            val brand = NameCase.tidy(item.brand)
            if (name != item.name || brand != item.brand) { items.upsert(item.copy(name = name, brand = brand)); changed++ }
        }
        for (a in aliases.everything()) {
            val name = NameCase.tidy(a.name)
            val brand = NameCase.tidy(a.brand)
            if (name != a.name || brand != a.brand) aliases.upsert(a.copy(name = name, brand = brand))
        }
        changed
    }

    /** Moves food between fridge/freezer/pantry and re-estimates the date from today. */
    suspend fun move(item: ItemEntity, storage: Storage) {
        val newExpiry = if (item.expiryEstimated) estimateExpiry(item.category, storage, LocalDate.now(), item.name) ?: item.expiryDate else item.expiryDate
        items.upsert(item.copy(storage = storage, expiryDate = newExpiry))
    }

    suspend fun markOpened(item: ItemEntity) {
        // Opened items generally last a fraction of their sealed life; cap at a week for fridge items.
        val cap = when (item.storage) { Storage.FRIDGE -> 7L; Storage.PANTRY -> 60L; else -> null }
        val today = LocalDate.now()
        val newExpiry = cap?.let { c -> listOfNotNull(item.expiryDate, today.plusDays(c)).minOrNull() } ?: item.expiryDate
        items.upsert(item.copy(openedDate = today, expiryDate = newExpiry))
    }

    /** Returns the new row, or null when the name is already on the list. */
    suspend fun addToShopping(name: String, category: Category = Category.OTHER): Long? =
        if (shopping.findOpen(name) == null) shopping.insert(ShoppingEntity(name = name, category = category)) else null

    suspend fun addManual(item: ItemEntity): Long = items.insert(item)

    suspend fun deleteReceipt(r: ReceiptEntity, alsoItems: Boolean) = db.withTransaction {
        if (alsoItems) items.everything().filter { it.receiptId == r.id }.forEach { items.delete(it) }
        receipts.delete(r)
        r.images.forEach { File(it).delete() }
    }

    /** CSV export of everything, for spreadsheets or backup. */
    suspend fun exportCsv(): File = withContext(Dispatchers.IO) {
        val f = File(context.cacheDir, "larder-export-${LocalDate.now()}.csv")
        val rs = receipts.everything().associateBy { it.id }
        f.bufferedWriter().use { w ->
            w.appendLine("id,name,brand,category,kind,storage,quantity,price,store,purchase_date,expiry_date,status,return_by,warranty_until,location,notes,receipt_raw_line,receipt_total")
            items.everything().forEach { i ->
                fun q(s: Any?) = "\"" + (s?.toString() ?: "").replace("\"", "\"\"") + "\""
                w.appendLine(listOf(
                    i.id, q(i.name), q(i.brand), i.category.label.let(::q), i.kind, i.storage, i.quantity, "%.2f".format(i.price),
                    q(i.store), i.purchaseDate, i.expiryDate ?: "", i.status, i.returnBy ?: "", i.warrantyUntil ?: "",
                    q(i.location), q(i.notes), q(i.rawName), i.receiptId?.let { rs[it]?.total } ?: "",
                ).joinToString(","))
            }
        }
        f
    }
}

fun DraftItem.toEntity(receiptId: Long?, store: String, date: LocalDate) = ItemEntity(
    receiptId = receiptId, name = name, rawName = raw, brand = brand, category = category,
    storage = if (category.kind == Kind.FOOD) storage else Storage.NONE,
    quantity = quantity, price = price, store = store, purchaseDate = date,
    expiryDate = expiry, expiryEstimated = !expiryManual, returnBy = returnBy, warrantyUntil = warrantyUntil,
    barcode = code, source = source,
)
