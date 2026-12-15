@file:UseSerializers(LocalDateSerializer::class)

package com.l0gic0l.larder.data

import android.util.Log
import com.l0gic0l.larder.ai.LlmService
import com.l0gic0l.larder.domain.Abbreviations
import com.l0gic0l.larder.domain.AiPrompts
import com.l0gic0l.larder.domain.CatalogProduct
import com.l0gic0l.larder.domain.Category
import com.l0gic0l.larder.domain.ShelfLife
import com.l0gic0l.larder.domain.CategoryRules
import com.l0gic0l.larder.domain.Kind
import com.l0gic0l.larder.domain.ParsedLine
import com.l0gic0l.larder.domain.ProductMatcher
import com.l0gic0l.larder.domain.Resolve
import com.l0gic0l.larder.domain.Resolved
import com.l0gic0l.larder.domain.Storage
import com.l0gic0l.larder.domain.StoreInfo
import com.l0gic0l.larder.domain.Stores
import com.l0gic0l.larder.domain.MatchResult
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

/** An item on the review screen, before it is saved. */
@Serializable
data class DraftItem(
    val key: Long,
    val raw: String,
    val name: String,
    val brand: String,
    val category: Category,
    val storage: Storage,
    val quantity: Double,
    val price: Double,
    val expiry: LocalDate?,
    val returnBy: LocalDate?,
    val warrantyUntil: LocalDate?,
    val source: MatchSource,
    val code: String = "",
    val include: Boolean = true,
    val edited: Boolean = false,
    /** The user set the date (from the package), so it isn't an estimate. */
    val expiryManual: Boolean = false,
)

fun estimateExpiry(category: Category, storage: Storage, from: LocalDate, name: String = ""): LocalDate? =
    ShelfLife.days(name, category, storage)?.let { from.plusDays(it.toLong()) }

/** Storage for a food item: the product's usual place (onions: pantry), else the category default. */
fun defaultStorageFor(name: String, category: Category): Storage =
    ShelfLife.preferredStorage(name, category) ?: category.defaultStorage

fun DraftItem.withCategory(c: Category, purchase: LocalDate, store: String? = null): DraftItem {
    val st = if (c.kind == Kind.FOOD) (if (storage == Storage.NONE) defaultStorageFor(name, c) else storage) else Storage.NONE
    return copy(
        category = c, storage = st, expiry = if (expiryManual) expiry else estimateExpiry(c, st, purchase, name),
        returnBy = Stores.returnDays(store, c, brand)?.let { purchase.plusDays(it.toLong()) },
        warrantyUntil = c.warrantyDays?.let { purchase.plusDays(it.toLong()) },
        include = c != Category.FEE, edited = true,
    )
}

fun DraftItem.withStorage(s: Storage, purchase: LocalDate) =
    copy(storage = s, expiry = if (expiryManual) expiry else estimateExpiry(category, s, purchase, name), edited = true)

class Enricher(
    private val catalog: Catalog,
    private val aliases: AliasDao,
    private val llm: LlmService,
    /** Online barcode lookup, or null while the user hasn't allowed it. */
    private val online: suspend () -> OnlineLookup? = { null },
) {
    sealed interface Progress {
        data class Step(val label: String) : Progress
        data class Ai(val done: Int, val total: Int) : Progress
    }

    suspend fun enrich(
        store: String?,
        parsedLines: List<ParsedLine>,
        purchase: LocalDate,
        onProgress: (Progress) -> Unit = {},
        skipAi: () -> Boolean = { false },
    ): List<DraftItem> {
        onProgress(Progress.Step("Matching products"))
        val chain = Stores.find(store)
        // The store's own catalogue; for a store without one, only barcodes are looked up (a name
        // match against another chain's products would bring the wrong brand).
        val matcher: ProductMatcher? = catalog.matcher(chain)
        val threshold = if (chain?.readableNames == true) 0.62 else 0.7
        // Undo OCR word splits ("Whi te Rice") before matching; the review screen still shows the OCR text.
        val words = matcher ?: catalog.matcher(Stores.find("Aldi"))
        val lines = parsedLines.map { if (words == null) it else it.copy(name = words.repairOcr(it.name)) }
        // Product barcodes (UPC/EAN: 11+ digits; shorter numbers are a store's own item numbers)
        // that no catalogue knows, asked online if the user allowed it.
        val unknown = lines.indices.filter { i ->
            lines[i].code?.let { it.count(Char::isDigit) >= 11 && catalog.byCode(it, chain) == null } == true
        }
        val fromWeb = HashMap<Int, CatalogProduct>()
        val web = if (unknown.isEmpty()) null else online()
        if (web != null) {
            onProgress(Progress.Step("Looking up barcodes online"))
            for (i in unknown) web.lookup(lines[i].code!!)?.let { fromWeb[i] = it }
        }
        val out = ArrayList<DraftItem>(lines.size)
        val needsAi = mutableListOf<Int>()
        val lifeOnly = mutableSetOf<Int>()

        lines.forEachIndexed { idx, line ->
            val key = idx.toLong()
            val price = (line.price - line.discount).coerceAtLeast(0.0)
            val alias = aliases.get(aliasKey(parsedLines[idx].name)) ?: aliases.get(aliasKey(line.name))
            // A date the user once set for this product, if it's kept in the same place.
            val learnedDays = alias?.shelfDays
            val draft: DraftItem = when {
                alias != null -> make(key, line, price, alias.name, alias.brand, alias.category, alias.storage, MatchSource.LEARNED, purchase, chain, keepStorage = true)
                    .let { d -> if (learnedDays != null && d.storage == alias.storage) d.copy(expiry = purchase.plusDays(learnedDays.toLong())) else d }
                else -> {
                    val byCode = line.code?.let { catalog.byCode(it, chain) } ?: fromWeb[idx]
                    val m = byCode?.let { MatchResult(it, 1.0) } ?: matcher?.match(line.name, threshold, chain)
                    val expanded = Abbreviations.expand(ProductMatcher.stripBrandAbbrev(line.name, chain))
                    val ruleCat = CategoryRules.categorize(expanded)
                    // On stores that abbreviate, a product with many words the line doesn't have ("KRO BUTTER"
                    // vs "Kroger Apple Butter") is only a hint: the receipt's own words name it.
                    val strong = m != null && m.score >= STRONG_MATCH &&
                        (byCode != null || chain?.readableNames != false || m.coverage >= 0.6)
                    if (m != null && strong) {
                        val cat = m.product.category ?: CategoryRules.categorize(m.product.displayName) ?: ruleCat ?: Category.OTHER
                        val source = if (idx in fromWeb) MatchSource.BARCODE else MatchSource.CATALOG
                        make(key, line, price, m.product.name, m.product.brand, cat, cat.defaultStorage, source, purchase, chain)
                    } else if (m != null) {
                        // Weak match ("Yellow Onions" -> "Onion"): the receipt's own words make the
                        // better name; the catalog only helps with the brand and, failing rules, the category.
                        val g = Resolve.fromRules(line.name, chain)
                        val cat = ruleCat ?: m.product.category ?: Category.OTHER
                        if (ruleCat == null) needsAi += idx
                        val brand = g.brand.ifBlank { if (chain?.readableNames != false || m.coverage >= 0.6) m.product.brand else "" }
                        make(key, line, price, g.name, brand, cat, cat.defaultStorage, MatchSource.CATALOG, purchase, chain)
                    } else {
                        val g = Resolve.fromRules(line.name, chain)
                        // The rules already know names like "Mini Cucumbers": only ask the AI about
                        // lines they couldn't place or couldn't fully expand.
                        if (g.category == Category.OTHER || !g.fullyExpanded) needsAi += idx
                        make(key, line, price, g.name, g.brand, g.category, g.storage, MatchSource.RULES, purchase, chain)
                    }
                }
            }
            out += draft
            // Fresh food the shelf-life table doesn't know (sour cream, kimchi...): let the AI judge,
            // unless the user already told us.
            if (idx !in needsAi && learnedDays == null && needsShelfLife(draft)) { needsAi += idx; lifeOnly += idx }
        }
        needsAi.sort()

        if (needsAi.isNotEmpty() && llm.isAvailable()) {
            onProgress(Progress.Step("Asking the on-device AI"))
            var done = 0
            onProgress(Progress.Ai(0, needsAi.size))
            for (batch in needsAi.chunked(AI_BATCH)) {
                if (skipAi()) break
                val results = try {
                    classify(store, chain, batch.map { lines[it].name })
                } catch (c: kotlinx.coroutines.CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    Log.w("Larder", "AI classify failed", t)
                    emptyList()
                }
                batch.forEachIndexed { j, idx ->
                    val r = results.getOrNull(j) ?: return@forEachIndexed
                    val cur = out[idx]
                    if (idx in lifeOnly) {
                        // Already named and placed; only the shelf life was in question.
                        out[idx] = withAiDays(cur, r, purchase)
                        return@forEachIndexed
                    }
                    var m = Resolve.mergeAi(Resolved(cur.name, cur.brand, cur.category, cur.storage), r, lines[idx].name)
                    // A fee is a few cents (bag fee, deposit). Never let the AI hide a real purchase as one.
                    if (m.category == Category.FEE && cur.price >= 1.0 && cur.category != Category.FEE) {
                        m = m.copy(category = cur.category, storage = cur.storage)
                    }
                    out[idx] = withAiDays(make(cur.key, lines[idx], cur.price, m.name, m.brand, m.category, m.storage, MatchSource.AI, purchase, chain), r, purchase)
                }
                done += batch.size
                onProgress(Progress.Ai(done, needsAi.size))
            }
        }
        return out.mapIndexed { i, d -> d.copy(raw = parsedLines[i].name) }
    }

    private fun needsShelfLife(d: DraftItem) =
        d.category in UNCERTAIN_LIFE && d.storage != Storage.NONE && ShelfLife.lookup(d.name, d.category) == null

    /** Use the AI's days only where the table has nothing, the AI meant the same storage, and the number is sane. */
    private fun withAiDays(d: DraftItem, r: AiPrompts.AiItem, purchase: LocalDate): DraftItem {
        if (!needsShelfLife(d)) return d
        val aiStorage = runCatching { Storage.valueOf(r.storage?.trim()?.uppercase() ?: "") }.getOrNull()
        if (aiStorage != null && aiStorage != d.storage) return d
        val days = AiPrompts.plausibleDays(r.days, d.storage) ?: return d
        return d.copy(expiry = purchase.plusDays(days.toLong()))
    }

    private fun make(
        key: Long, line: ParsedLine, price: Double, name: String, brand: String,
        category: Category, storage: Storage, source: MatchSource, purchase: LocalDate, chain: StoreInfo?, keepStorage: Boolean = false,
    ): DraftItem {
        val st = if (category.kind != Kind.FOOD) Storage.NONE
        else when (storage) {
            // A category default ("Produce: fridge") yields to the product's usual place; an explicit
            // choice (the AI saying FREEZER, a learned correction) is kept.
            Storage.NONE -> defaultStorageFor(name, category)
            category.defaultStorage -> if (keepStorage) storage else defaultStorageFor(name, category)
            else -> storage
        }
        return DraftItem(
            key = key, raw = line.name, name = name, brand = brand, category = category, storage = st,
            quantity = line.quantity, price = price,
            expiry = estimateExpiry(category, st, purchase, name),
            returnBy = (if (chain != null) chain.returnDays(category, brand) else category.returnDays)?.let { purchase.plusDays(it.toLong()) },
            warrantyUntil = category.warrantyDays?.let { purchase.plusDays(it.toLong()) },
            source = source, code = line.code ?: "", include = category != Category.FEE,
        )
    }

    private suspend fun classify(store: String?, chain: StoreInfo?, raws: List<String>): List<AiPrompts.AiItem?> {
        val reply = llm.complete(
            system = AiPrompts.CLASSIFY_SYSTEM,
            prompt = AiPrompts.classifyPrompt(chain?.name ?: store, raws, chain?.brands),
            maxTokens = 120 * raws.size,
        )
        return AiPrompts.parseClassify(reply, raws.size)
    }

    companion object {
        /**
         * Lines per AI request. Measured with Gemma 4 E2B on CPU: 5 lines take ~12 s, while
         * 10 lines push the prompt past the model's fast prefill size and took ~160 s.
         */
        const val AI_BATCH = 5

        /** Catalog matches below this score keep the receipt's wording for the name. */
        const val STRONG_MATCH = 0.75

        /**
         * Categories where a flat default is often far off and the AI's sense of the product helps.
         * Raw meat, poultry and fish stay on the cautious category defaults on purpose.
         */
        val UNCERTAIN_LIFE = setOf(
            Category.PRODUCE, Category.FRUIT, Category.DAIRY, Category.CHEESE, Category.DELI, Category.BAKERY,
        )
    }
}
