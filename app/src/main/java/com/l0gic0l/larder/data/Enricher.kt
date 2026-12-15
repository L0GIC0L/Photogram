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
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt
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
        /** Where each decision is written down while detailed scan logs are on. */
        log: ScanLog? = null,
    ): List<DraftItem> {
        onProgress(Progress.Step("Matching products"))
        val chain = Stores.find(store)
        // The store's own catalogue; for a store without one, only barcodes are looked up (a name
        // match against another chain's products would bring the wrong brand).
        val matcher: ProductMatcher? = catalog.matcher(chain)
        val threshold = if (chain?.readableNames == true) 0.62 else 0.7
        log?.section("Matching products")
        log?.add(
            "Store: " + when {
                chain == null -> "${store ?: "not found on the receipt"}, not one Larder has a catalogue for: names come from the built-in rules and the AI"
                matcher == null -> "${chain.name}, no product catalogue: names come from the built-in rules and the AI"
                else -> "${chain.name}, matched against its product catalogue (lowest score that counts: $threshold, a strong match: $STRONG_MATCH)"
            },
        )
        // Undo OCR word splits ("Whi te Rice") before matching; the review screen still shows the OCR text.
        val words = matcher ?: catalog.matcher(Stores.find("Aldi"))
        val lines = parsedLines.map { if (words == null) it else it.copy(name = words.repairOcr(it.name)) }
        lines.forEachIndexed { i, l ->
            if (l.name != parsedLines[i].name) log?.add("#${i + 1}: joined split words \"${parsedLines[i].name}\" -> \"${l.name}\"")
        }
        // Product barcodes (UPC/EAN: 11+ digits; shorter numbers are a store's own item numbers)
        // that no catalogue knows, asked online if the user allowed it.
        val unknown = lines.indices.filter { i ->
            lines[i].code?.let { it.count(Char::isDigit) >= 11 && catalog.byCode(it, chain) == null } == true
        }
        val fromWeb = HashMap<Int, CatalogProduct>()
        val web = if (unknown.isEmpty()) null else online()
        if (unknown.isNotEmpty() && web == null) log?.add("${unknown.size} barcodes that no catalogue knows; online lookup is off in Settings")
        if (web != null) {
            onProgress(Progress.Step("Looking up barcodes online"))
            for (i in unknown) {
                val t0 = System.nanoTime()
                val found = web.lookup(lines[i].code!!)
                if (found != null) fromWeb[i] = found
                log?.add(
                    "#${i + 1}: barcode ${lines[i].code} online: " +
                        (found?.let { "\"${it.displayName}\" (${it.category?.label ?: "no category"})" } ?: "not found, or no connection") +
                        " in ${ScanLog.since(t0)}",
                )
            }
        }
        val out = ArrayList<DraftItem>(lines.size)
        val needsAi = mutableListOf<Int>()
        val lifeOnly = mutableSetOf<Int>()
        // Where an expiry came from when it isn't the shelf-life table or the category's default.
        val expiryFrom = HashMap<Int, String>()

        lines.forEachIndexed { idx, line ->
            val key = idx.toLong()
            val price = (line.price - line.discount).coerceAtLeast(0.0)
            val alias = aliases.get(aliasKey(parsedLines[idx].name)) ?: aliases.get(aliasKey(line.name))
            // A date the user once set for this product, if it's kept in the same place.
            val learnedDays = alias?.shelfDays
            var why = ""
            val draft: DraftItem = when {
                alias != null -> {
                    why = "learned from your edits"
                    make(key, line, price, alias.name, alias.brand, alias.category, alias.storage, MatchSource.LEARNED, purchase, chain, keepStorage = true)
                        .let { d ->
                            if (learnedDays != null && d.storage == alias.storage) {
                                expiryFrom[idx] = "your date for it"
                                d.copy(expiry = purchase.plusDays(learnedDays.toLong()))
                            } else d
                        }
                }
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
                        why = when {
                            idx in fromWeb -> "found online by its barcode ${line.code}: \"${m.product.displayName}\""
                            byCode != null -> "matched by its code ${line.code} to \"${m.product.displayName}\""
                            else -> "matched by name to \"${m.product.displayName}\"" + scoreText(m)
                        }
                        val cat = m.product.category ?: CategoryRules.categorize(m.product.displayName) ?: ruleCat ?: Category.OTHER
                        val source = if (idx in fromWeb) MatchSource.BARCODE else MatchSource.CATALOG
                        make(key, line, price, m.product.name, m.product.brand, cat, cat.defaultStorage, source, purchase, chain)
                    } else if (m != null) {
                        // Weak match ("Yellow Onions" -> "Onion"): the receipt's own words make the
                        // better name; the catalog only helps with the brand and, failing rules, the category.
                        why = "the closest catalogue product, \"${m.product.displayName}\"${scoreText(m)}, is only a hint; named from the receipt's words"
                        val g = Resolve.fromRules(line.name, chain)
                        val cat = ruleCat ?: m.product.category ?: Category.OTHER
                        if (ruleCat == null) needsAi += idx
                        val brand = g.brand.ifBlank { if (chain?.readableNames != false || m.coverage >= 0.6) m.product.brand else "" }
                        make(key, line, price, g.name, brand, cat, cat.defaultStorage, MatchSource.CATALOG, purchase, chain)
                    } else {
                        val g = Resolve.fromRules(line.name, chain)
                        why = "no catalogue match; named by the built-in rules" + if (g.fullyExpanded) "" else ", some words not understood"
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
            if (log != null) {
                log.add("#${idx + 1} \"${parsedLines[idx].name}\" ${ScanLog.quantity(line.quantity)}${ScanLog.money(price)}: $why")
                log.add(
                    "    -> ${describe(draft, purchase, expiryFrom[idx])}" + when (idx) {
                        in lifeOnly -> "; the AI will be asked how long it keeps"
                        in needsAi -> "; the AI will be asked what it is"
                        else -> ""
                    },
                )
            }
        }
        needsAi.sort()

        val useAi = needsAi.isNotEmpty() && llm.isAvailable()
        if (needsAi.isNotEmpty() && !useAi) log?.add("The AI is off or not downloaded: ${needsAi.size} lines keep these guesses")
        if (useAi) {
            onProgress(Progress.Step("Asking the on-device AI"))
            log?.section("Asking the on-device AI")
            log?.add("${needsAi.size} line${if (needsAi.size == 1) "" else "s"}, up to $AI_BATCH per request")
            log?.block("Instructions sent with each request:", AiPrompts.CLASSIFY_SYSTEM)
            var done = 0
            onProgress(Progress.Ai(0, needsAi.size))
            for (batch in needsAi.chunked(AI_BATCH)) {
                if (skipAi()) {
                    log?.add("You chose to finish without the AI: ${needsAi.size - done} lines keep their guesses")
                    break
                }
                val t0 = System.nanoTime()
                val results = try {
                    classify(store, chain, batch.map { lines[it].name }, log)
                } catch (c: kotlinx.coroutines.CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    Log.w("Larder", "AI classify failed", t)
                    log?.add("The AI request failed after ${ScanLog.since(t0)}: ${t.javaClass.simpleName}: ${t.message}")
                    emptyList()
                }
                batch.forEachIndexed { j, idx ->
                    val r = results.getOrNull(j)
                    if (r == null) {
                        log?.add("#${idx + 1}: no usable answer; keeps its guess")
                        return@forEachIndexed
                    }
                    log?.add("#${idx + 1}: the AI says name \"${r.name}\", brand \"${r.brand}\", ${r.category}, ${r.storage}, ${r.days} days")
                    val cur = out[idx]
                    // Already named and placed when only the shelf life was in question.
                    val base = if (idx in lifeOnly) cur else {
                        var m = Resolve.mergeAi(Resolved(cur.name, cur.brand, cur.category, cur.storage), r, lines[idx].name)
                        // A fee is a few cents (bag fee, deposit). Never let the AI hide a real purchase as one.
                        if (m.category == Category.FEE && cur.price >= 1.0 && cur.category != Category.FEE) {
                            log?.add("#${idx + 1}: not a fee at ${ScanLog.money(cur.price)}; stays ${cur.category.label}")
                            m = m.copy(category = cur.category, storage = cur.storage)
                        }
                        make(cur.key, lines[idx], cur.price, m.name, m.brand, m.category, m.storage, MatchSource.AI, purchase, chain)
                    }
                    val days = aiDays(base, r) { log?.add("#${idx + 1}: $it") }
                    out[idx] = if (days != null) {
                        expiryFrom[idx] = "the AI's estimate"
                        base.copy(expiry = purchase.plusDays(days.toLong()))
                    } else base
                    log?.add("    -> ${describe(out[idx], purchase, expiryFrom[idx])}")
                }
                done += batch.size
                onProgress(Progress.Ai(done, needsAi.size))
            }
        }
        val result = out.mapIndexed { i, d -> d.copy(raw = parsedLines[i].name) }
        if (log != null) {
            log.section("Ready to check")
            result.forEachIndexed { i, d ->
                log.add("#${i + 1} ${ScanLog.quantity(d.quantity)}${ScanLog.money(d.price)} ${describe(d, purchase, expiryFrom[i])} (${d.source.label})")
            }
        }
        return result
    }

    private fun needsShelfLife(d: DraftItem) =
        d.category in UNCERTAIN_LIFE && d.storage != Storage.NONE && ShelfLife.lookup(d.name, d.category) == null

    /**
     * The AI's days, used only where the table has nothing, the AI meant the same storage, and the
     * number is sane; [note] hears why an answer was not used.
     */
    private fun aiDays(d: DraftItem, r: AiPrompts.AiItem, note: (String) -> Unit = {}): Int? {
        if (!needsShelfLife(d)) return null
        val aiStorage = runCatching { Storage.valueOf(r.storage?.trim()?.uppercase() ?: "") }.getOrNull()
        if (aiStorage != null && aiStorage != d.storage) {
            note("its days were for the ${aiStorage.label.lowercase()}, not the ${d.storage.label.lowercase()}: not used")
            return null
        }
        return AiPrompts.plausibleDays(r.days, d.storage)
            .also { if (it == null) note("${r.days ?: "no"} days doesn't fit the ${d.storage.label.lowercase()}: not used") }
    }

    /** "Greek Yogurt [Friendly Farms], Dairy, Fridge, expires 2027-01-24 (40 days, shelf-life table)" */
    private fun describe(d: DraftItem, purchase: LocalDate, expiryFrom: String?): String = buildString {
        append('"').append(d.name).append('"')
        if (d.brand.isNotBlank()) append(" [").append(d.brand).append(']')
        append(", ").append(d.category.label)
        if (d.storage != Storage.NONE) append(", ").append(d.storage.label)
        d.expiry?.let { e ->
            val from = expiryFrom
                ?: if (ShelfLife.specificDays(d.name, d.category, d.storage) != null) "shelf-life table" else "${d.category.label} default"
            append(", expires ").append(e).append(" (").append(ChronoUnit.DAYS.between(purchase, e)).append(" days, ").append(from).append(')')
        }
        if (!d.include) append(", left out as a fee")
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

    private suspend fun classify(store: String?, chain: StoreInfo?, raws: List<String>, log: ScanLog?): List<AiPrompts.AiItem?> {
        val prompt = AiPrompts.classifyPrompt(chain?.name ?: store, raws, chain?.brands)
        log?.block("Prompt:", prompt)
        val t0 = System.nanoTime()
        val reply = llm.complete(system = AiPrompts.CLASSIFY_SYSTEM, prompt = prompt, maxTokens = 120 * raws.size)
        log?.block("Reply after ${ScanLog.since(t0)}:", reply)
        return AiPrompts.parseClassify(reply, raws.size)
    }

    private fun scoreText(m: MatchResult) =
        String.format(Locale.US, " (score %.2f, %d%% of its words found)", m.score, (m.coverage * 100).roundToInt())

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
