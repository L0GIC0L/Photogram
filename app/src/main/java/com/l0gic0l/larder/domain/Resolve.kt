package com.l0gic0l.larder.domain

import java.util.Locale

/** What we believe a receipt line is. Pure logic shared by the app and the off-device test harness. */
data class Resolved(
    val name: String,
    val brand: String,
    val category: Category,
    val storage: Storage,
    /** True when every word on the receipt line was known to the abbreviation dictionary. */
    val fullyExpanded: Boolean = false,
)

object Resolve {
    /** Offline guess from abbreviations + keyword rules (no catalogue, no AI). */
    fun fromRules(raw: String, store: StoreInfo? = null): Resolved {
        val stripped = ProductMatcher.stripBrandAbbrev(raw, store)
        val expanded = Abbreviations.expand(stripped)
        val cat = CategoryRules.categorize(expanded) ?: Category.OTHER
        return Resolved(
            titleCase(expanded), ProductMatcher.brandFromAbbrev(raw, store) ?: "", cat, storageFor(cat, null),
            fullyExpanded = Abbreviations.fullyKnown(stripped),
        )
    }

    /**
     * Combine the rules guess with the AI answer. Tested on real receipt lines: the AI is better at categorising
     * lines the rules don't know, the rules are more reliable when they do match, and the AI sometimes echoes the
     * abbreviation back instead of expanding it.
     */
    fun mergeAi(rules: Resolved, ai: AiPrompts.AiItem, raw: String): Resolved {
        val cat = if (rules.category != Category.OTHER) rules.category else Category.fromKey(ai.category) ?: rules.category
        val aiStorage = runCatching { Storage.valueOf(ai.storage?.trim()?.uppercase(Locale.US) ?: "") }.getOrNull()
        val rawTokens = Abbreviations.tokenize(raw)
        // A store brand only counts if its abbreviation is really on the line; small models like to invent "Great Value".
        val brand = rules.brand.ifBlank {
            ai.brand?.trim().orEmpty().takeUnless { b ->
                b.length < 3 || b.lowercase(Locale.US) in junkBrands || ProductMatcher.isStoreBrand(b) || !brandOnLine(b, raw)
            } ?: ""
        }
        var n = ai.name?.trim().orEmpty()
        ProductMatcher.storeBrandNames.filter { !it.equals(brand, ignoreCase = true) }.forEach { sb ->
            n = n.replace(Regex("(?i)\\b" + Regex.escape(sb) + "\\b"), "")
        }
        if (brand.isNotBlank()) n = n.replace(Regex("(?i)^" + Regex.escape(brand) + "\\b"), "")
        n = n.replace(Regex("\\s+"), " ").trim()
        val echoed = n.isBlank() || Abbreviations.tokenize(n).all { it in rawTokens }
        val name = when {
            echoed || rules.fullyExpanded -> rules.name
            n == n.uppercase(Locale.US) -> titleCase(n)
            else -> n
        }
        return Resolved(name, brand, cat, storageFor(cat, aiStorage))
    }

    /** Category default, except the AI may say "this one's frozen". */
    fun storageFor(cat: Category, aiSays: Storage?): Storage = when {
        cat.kind != Kind.FOOD -> Storage.NONE
        aiSays == Storage.FREEZER -> Storage.FREEZER
        else -> cat.defaultStorage
    }

    /** The brand must actually be written on the line: as a word, or as an abbreviation of its first word. */
    private fun brandOnLine(brand: String, raw: String): Boolean {
        val first = brand.uppercase(Locale.US).replace(Regex("[^A-Z0-9 ]"), "").split(' ').firstOrNull().orEmpty()
        return Abbreviations.tokenize(raw).any { t ->
            t == first || (t.length >= 3 && t.first() == first.firstOrNull() && isSubsequence(t, first))
        }
    }

    private fun isSubsequence(q: String, p: String): Boolean {
        var i = 0
        for (c in p) if (i < q.length && q[i] == c) i++
        return i == q.length
    }

    private val acronyms = setOf("LED", "HDMI", "USB", "AA", "AAA", "TV", "HDX", "GRK", "LCD", "BBQ", "XL", "2X", "3X")

    private val junkBrands = setOf("none", "null", "n/a", "unknown", "generic", "store brand")

    fun titleCase(s: String) = s.split(' ').filter { it.isNotBlank() }.joinToString(" ") { w ->
        when {
            w.uppercase(Locale.US) in acronyms -> w.uppercase(Locale.US)
            w.any(Char::isDigit) -> if (w.first().isDigit()) w.lowercase(Locale.US) else w.uppercase(Locale.US)
            else -> w.lowercase(Locale.US).replaceFirstChar { it.titlecase(Locale.US) }
        }
    }
}
