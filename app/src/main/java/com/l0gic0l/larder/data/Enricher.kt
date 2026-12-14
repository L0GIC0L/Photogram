package com.l0gic0l.larder.data

import android.util.Log
import com.l0gic0l.larder.ai.LlmService
import com.l0gic0l.larder.domain.Abbreviations
import com.l0gic0l.larder.domain.AiPrompts
import com.l0gic0l.larder.domain.Category
import com.l0gic0l.larder.domain.CategoryRules
import com.l0gic0l.larder.domain.Kind
import com.l0gic0l.larder.domain.ParsedLine
import com.l0gic0l.larder.domain.ProductMatcher
import com.l0gic0l.larder.domain.Resolve
import com.l0gic0l.larder.domain.Resolved
import com.l0gic0l.larder.domain.Storage
import java.time.LocalDate

/** An item on the review screen, before it is saved. */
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
)

fun estimateExpiry(category: Category, storage: Storage, from: LocalDate): LocalDate? =
    category.shelfLifeDays(storage)?.let { from.plusDays(it.toLong()) }

fun DraftItem.withCategory(c: Category, purchase: LocalDate): DraftItem {
    val st = if (c.kind == Kind.FOOD) (if (storage == Storage.NONE) c.defaultStorage else storage) else Storage.NONE
    return copy(
        category = c, storage = st, expiry = estimateExpiry(c, st, purchase),
        returnBy = c.returnDays?.let { purchase.plusDays(it.toLong()) },
        warrantyUntil = c.warrantyDays?.let { purchase.plusDays(it.toLong()) },
        include = c != Category.FEE, edited = true,
    )
}

fun DraftItem.withStorage(s: Storage, purchase: LocalDate) =
    copy(storage = s, expiry = estimateExpiry(category, s, purchase), edited = true)

class Enricher(
    private val catalog: Catalog,
    private val aliases: AliasDao,
    private val llm: LlmService,
) {
    sealed interface Progress {
        data class Step(val label: String) : Progress
        data class Ai(val done: Int, val total: Int) : Progress
    }

    suspend fun enrich(
        store: String?,
        lines: List<ParsedLine>,
        purchase: LocalDate,
        onProgress: (Progress) -> Unit = {},
    ): List<DraftItem> {
        onProgress(Progress.Step("Matching products"))
        val matcher: ProductMatcher = catalog.matcher()
        val out = ArrayList<DraftItem>(lines.size)
        val needsAi = mutableListOf<Int>()

        lines.forEachIndexed { idx, line ->
            val key = idx.toLong()
            val price = (line.price - line.discount).coerceAtLeast(0.0)
            val alias = aliases.get(aliasKey(line.name))
            val draft: DraftItem = when {
                alias != null -> make(key, line, price, alias.name, alias.brand, alias.category, alias.storage, MatchSource.LEARNED, purchase)
                else -> {
                    val byCode = line.code?.let { matcher.byBarcode(it) }
                    val m = byCode?.let { com.l0gic0l.larder.domain.MatchResult(it, 1.0) }
                        ?: if (isAldi(store)) matcher.match(line.name) else matcher.match(line.name, threshold = 0.8)
                    val expanded = Abbreviations.expand(ProductMatcher.stripBrandAbbrev(line.name))
                    val ruleCat = CategoryRules.categorize(expanded)
                    if (m != null) {
                        val cat = m.product.category ?: CategoryRules.categorize(m.product.displayName) ?: ruleCat ?: Category.OTHER
                        make(key, line, price, m.product.name, m.product.brand, cat, cat.defaultStorage, MatchSource.CATALOG, purchase)
                    } else {
                        needsAi += idx
                        val g = Resolve.fromRules(line.name)
                        make(key, line, price, g.name, g.brand, g.category, g.storage, MatchSource.RULES, purchase)
                    }
                }
            }
            out += draft
        }

        if (needsAi.isNotEmpty() && llm.isAvailable()) {
            onProgress(Progress.Step("Asking the on-device AI"))
            needsAi.chunked(10).forEach { batch ->
                onProgress(Progress.Ai(needsAi.indexOf(batch.first()), needsAi.size))
                val results = runCatching { classify(store, batch.map { lines[it].name }) }
                    .onFailure { Log.w("Larder", "AI classify failed", it) }
                    .getOrNull().orEmpty()
                batch.forEachIndexed { j, idx ->
                    val r = results.getOrNull(j) ?: return@forEachIndexed
                    val cur = out[idx]
                    val m = Resolve.mergeAi(Resolved(cur.name, cur.brand, cur.category, cur.storage), r, lines[idx].name)
                    out[idx] = make(cur.key, lines[idx], cur.price, m.name, m.brand, m.category, m.storage, MatchSource.AI, purchase)
                }
            }
            onProgress(Progress.Ai(needsAi.size, needsAi.size))
        }
        return out
    }

    private fun isAldi(store: String?) = store?.contains("aldi", ignoreCase = true) == true

    private fun make(
        key: Long, line: ParsedLine, price: Double, name: String, brand: String,
        category: Category, storage: Storage, source: MatchSource, purchase: LocalDate,
    ): DraftItem {
        val st = if (category.kind == Kind.FOOD) storage.takeIf { it != Storage.NONE } ?: category.defaultStorage else Storage.NONE
        return DraftItem(
            key = key, raw = line.name, name = name, brand = brand, category = category, storage = st,
            quantity = line.quantity, price = price,
            expiry = estimateExpiry(category, st, purchase),
            returnBy = category.returnDays?.let { purchase.plusDays(it.toLong()) },
            warrantyUntil = category.warrantyDays?.let { purchase.plusDays(it.toLong()) },
            source = source, code = line.code ?: "", include = category != Category.FEE,
        )
    }

    private suspend fun classify(store: String?, raws: List<String>): List<AiPrompts.AiItem?> {
        val reply = llm.complete(system = AiPrompts.CLASSIFY_SYSTEM, prompt = AiPrompts.classifyPrompt(store, raws))
        return AiPrompts.parseClassify(reply, raws.size)
    }

}
