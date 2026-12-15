package com.l0gic0l.larder.domain

data class CatalogProduct(
    val code: String,
    val name: String,
    val brand: String,
    val category: Category?,
    val size: String,
) {
    val displayName: String get() = if (brand.isBlank() || name.contains(brand, ignoreCase = true)) name else "$brand $name"
    internal val tokens: List<String> by lazy { ProductMatcher.words(displayName) }
}

/** [coverage]: how much of the product's own name the receipt line accounts for (1.0 = all of it). */
data class MatchResult(val product: CatalogProduct, val score: Double, val coverage: Double = 1.0)

/**
 * Fuzzy matcher between abbreviated receipt text and full product names.
 * Receipt abbreviations are mostly prefixes ("ORG" -> organic) or dropped vowels ("HMMS" -> hummus),
 * so each query token is scored against each product word with those two rules.
 */
class ProductMatcher(val products: List<CatalogProduct>) {

    private val byCode: Map<String, CatalogProduct> = buildMap {
        products.forEach { p -> if (p.code.isNotBlank()) { put(p.code, p); put(p.code.trimStart('0'), p) } }
    }
    private val byFirstLetter: Map<Char, List<CatalogProduct>> =
        products.flatMap { p -> p.tokens.map { it.first() to p } }.groupBy({ it.first }, { it.second })
            .mapValues { (_, v) -> v.distinct() }

    val size get() = products.size

    /** Every word in the catalog's product names, lowercase: a grocery dictionary. */
    val vocabulary: Set<String> by lazy { products.flatMap { it.tokens }.toSet() }

    /** Rejoins words the OCR split ("Whi te Rice" -> "White Rice") using the catalog's words. */
    fun repairOcr(name: String): String = OcrRepair.repair(name) { w ->
        listOf(w, w.removeSuffix("s"), w.removeSuffix("es")).any { it.length >= 3 && it in vocabulary } || Abbreviations.isPlainWord(w)
    }

    fun byBarcode(code: String): CatalogProduct? = byCode[code] ?: byCode[code.trimStart('0')]

    fun search(text: String, limit: Int = 20): List<CatalogProduct> {
        val q = words(text)
        if (q.isEmpty()) return emptyList()
        return candidates(q).map { it to score(q, it.tokens, it.brand) }
            .filter { it.second > 0.3 }
            .sortedByDescending { it.second }
            .take(limit).map { it.first }
    }

    /** Best match for a raw receipt line, or null if nothing is convincing. */
    fun match(rawLine: String, threshold: Double = 0.62, store: StoreInfo? = null): MatchResult? {
        val brandHint = brandFromAbbrev(rawLine, store)
        val expanded = Abbreviations.expand(stripBrandAbbrev(rawLine, store))
        val q = words(expanded).filter { it !in noise }
        if (q.isEmpty()) return null
        // Stores that print abbreviated lines also print their house brand's initials ("GV" at
        // Walmart): a line with them is that brand, a line without them isn't.
        val strictBrands = store != null && !store.readableNames && store.brands.isNotEmpty()
        val houseBrands = store?.let { it.brands.values + it.name }.orEmpty()
        var best: MatchResult? = null
        for (p in candidates(q)) {
            if (strictBrands) {
                if (brandHint != null) { if (p.brand.isNotBlank() && !sameBrand(p.brand, brandHint)) continue }
                else if (houseBrands.any { sameBrand(it, p.brand) }) continue
            }
            val (base, coverage) = scoreParts(q, p.tokens, p.brand)
            var s = base
            if (brandHint != null && sameBrand(p.brand, brandHint)) s += 0.12
            if (best == null || s > best.score) best = MatchResult(p, s, coverage)
        }
        return best?.takeIf { it.score >= threshold }
    }

    private fun candidates(q: List<String>): Collection<CatalogProduct> {
        val set = LinkedHashSet<CatalogProduct>()
        q.forEach { t -> byFirstLetter[t.first()]?.let(set::addAll) }
        return set
    }

    private fun score(q: List<String>, p: List<String>, brand: String): Double = scoreParts(q, p, brand).first

    /** The match score and the share of the product's name (brand aside) the query covers. */
    private fun scoreParts(q: List<String>, p: List<String>, brand: String): Pair<Double, Double> {
        if (p.isEmpty()) return 0.0 to 0.0
        var sum = 0.0
        val used = BooleanArray(p.size)
        for (qt in q) {
            var bestTok = 0.0
            var bestIdx = -1
            for ((i, pt) in p.withIndex()) {
                if (used[i]) continue
                val s = tokenScore(qt, pt)
                if (s > bestTok) { bestTok = s; bestIdx = i }
            }
            if (bestIdx >= 0) used[bestIdx] = true
            sum += bestTok
        }
        val brandWords = words(brand).size
        val coverageQ = sum / q.size
        val coverageP = (sum / (p.size - brandWords).coerceAtLeast(1)).coerceAtMost(1.0)
        return coverageQ * 0.75 + coverageP * 0.25 to coverageP
    }

    companion object {
        private val noise = setOf("the", "and", "of", "a", "oz", "ct", "lb", "pk", "ea", "g", "kg", "fl", "gal", "1g")

        fun words(s: String): List<String> =
            s.lowercase().replace("'", "").split(Regex("[^a-z0-9]+")).filter { it.length >= 2 && !it.all(Char::isDigit) }

        internal fun tokenScore(q: String, p: String): Double = when {
            q == p -> 1.0
            p.length > q.length && p.startsWith(q) && q.length >= 3 -> 0.85
            q.length > p.length && q.startsWith(p) && p.length >= 4 -> 0.8 // plural/singular
            q.length >= 3 && q.first() == p.first() && isSubsequence(q, p) -> 0.65
            else -> 0.0
        }

        private fun isSubsequence(q: String, p: String): Boolean {
            var i = 0
            for (c in p) if (i < q.length && q[i] == c) i++
            return i == q.length
        }

        /** Store brands, so a brand the AI names can be checked against what is really on the line. */
        val storeBrandNames: Set<String> get() = Stores.houseBrandNames
        fun isStoreBrand(b: String) = storeBrandNames.any { it.equals(b.trim(), ignoreCase = true) }

        /** "Simple Truth" and "Simple Truth Organic", "Kirkland" and "Kirkland Signature". */
        fun sameBrand(a: String, b: String) =
            a.isNotBlank() && b.isNotBlank() && (a.startsWith(b.trim(), ignoreCase = true) || b.startsWith(a.trim(), ignoreCase = true))

        /** The house brand a line starts with ("GV" at Walmart, "SN" at Aldi), if any. */
        fun brandFromAbbrev(raw: String, store: StoreInfo? = null): String? {
            val first = Abbreviations.tokenize(raw).firstOrNull() ?: return null
            return Stores.brandAbbreviations(store)[first]
        }

        fun stripBrandAbbrev(raw: String, store: StoreInfo? = null): String {
            val toks = Abbreviations.tokenize(raw)
            return if (toks.isNotEmpty() && toks.first() in Stores.brandAbbreviations(store)) toks.drop(1).joinToString(" ") else raw
        }
    }
}
