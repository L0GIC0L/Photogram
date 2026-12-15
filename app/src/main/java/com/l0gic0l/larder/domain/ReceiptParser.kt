package com.l0gic0l.larder.domain

import java.time.LocalDate
import java.util.Locale

data class ParsedLine(
    val raw: String,
    val name: String,
    val price: Double,
    val quantity: Double = 1.0,
    val code: String? = null,
    val discount: Double = 0.0,
)

data class ParsedReceipt(
    val store: String?,
    val date: LocalDate?,
    val subtotal: Double?,
    val tax: Double?,
    val total: Double?,
    val lines: List<ParsedLine>,
) {
    val itemsSum: Double get() = lines.sumOf { it.price - it.discount }
}

/**
 * Turns OCR rows ("name ... price" on one row) into a structured receipt.
 * Pure Kotlin, no Android, so it is unit-tested directly.
 */
object ReceiptParser {

    private val knownStores = listOf(
        "ALDI", "WALMART", "TARGET", "KROGER", "COSTCO", "SAM'S CLUB", "SAMS CLUB", "PUBLIX", "SAFEWAY", "MEIJER",
        "WEGMANS", "TRADER JOE'S", "TRADER JOES", "WHOLE FOODS", "LIDL", "FOOD LION", "GIANT", "STOP & SHOP",
        "HY-VEE", "H-E-B", "HEB", "WINCO", "SPROUTS", "HARRIS TEETER", "SHOPRITE", "ACME", "JEWEL", "ALBERTSONS",
        "RALPHS", "FRED MEYER", "PIGGLY WIGGLY", "DOLLAR GENERAL", "DOLLAR TREE", "FAMILY DOLLAR", "CVS", "WALGREENS",
        "RITE AID", "HOME DEPOT", "LOWE'S", "LOWES", "MENARDS", "BEST BUY", "IKEA", "BJ'S", "BJS", "FOOD 4 LESS",
        "SAVE A LOT", "INGLES", "WEIS", "GIANT EAGLE", "MARKET BASKET", "HANNAFORD", "AMAZON", "STAPLES", "PETSMART",
        "PETCO", "TRACTOR SUPPLY", "HARBOR FREIGHT", "ACE HARDWARE", "MICRO CENTER", "DICK'S", "KOHL'S", "TJ MAXX",
    )

    private val priceAtEnd = Regex("""(-?\$?\s?\d{1,5}[.,]\d{2})\s*(-)?\s*([A-Z*]{0,3})\s*$""")
    private val qtyAt = Regex("""^\s*(\d+(?:\.\d+)?)\s*(?:@|X|x|\*)\s*\$?(\d+[.,]\d{2})""")
    private val weightAt = Regex("""(\d+[.,]\d{1,3})\s*(?:LB|LBS|KG|lb|kg)\s*@\s*\$?(\d+[.,]\d{2})""", RegexOption.IGNORE_CASE)
    private val leadingCode = Regex("""^\s*(\d{4,14})\s+""")
    private val embeddedUpc = Regex("""\s(\d{8,14})\s*[A-Z]?\s*$""")

    private val stopWords = listOf(
        "SUBTOTAL", "SUB TOTAL", "SUB-TOTAL", "TOTAL", "BALANCE", "AMOUNT DUE", "TAX",
    )
    private val squashedStops = listOf("SUBTOTAL", "TOTAL", "BALANCE", "AMOUNTDUE")
    private val skipWords = listOf(
        "CHANGE", "CASH", "VISA", "MASTERCARD", "AMEX", "DISCOVER", "DEBIT", "CREDIT", "TENDER", "PAYMENT",
        "APPROVED", "AUTH", "ACCT", "ACCOUNT", "CARD", "REF#", "REF:", "REF NO", "TRANS", "TERMINAL", "CASHIER", "REGISTER", "STORE #",
        "ST#", "TEL", "PHONE", "WWW.", ".COM", "THANK", "ITEMS SOLD", "# ITEMS", "CHIP READ", "CONTACTLESS", "APPROVAL",
        "EBT", "SNAP", "RETURN POLICY", "SURVEY", "RECEIPT", "MEMBER", "REWARDS", "POINTS",
    ).map { Regex("(?<![A-Z])" + Regex.escape(it) + "(?![A-Z])") }
    private val discountWords = listOf("SAVINGS", "COUPON", "DISCOUNT", "INSTANT SAV", "YOU SAVED", "MARKDOWN", "PRICE CUT")

    fun parse(rows: List<String>): ParsedReceipt {
        val clean = rows.map { it.replace('\t', ' ').replace(Regex("\\s+"), " ").trim() }.filter { it.isNotEmpty() }
        val merged = mergeSplitRows(clean)

        val store = detectStore(merged)
        val date = merged.firstNotNullOfOrNull { findDate(it) }
        var subtotal: Double? = null
        var tax: Double? = null
        var total: Double? = null

        val lines = mutableListOf<ParsedLine>()
        var pendingQty: Pair<Double, Double>? = null
        var reachedTotals = false

        for (row in merged) {
            val upper = row.uppercase(Locale.US)
            val priceMatch = priceAtEnd.find(row)
            val price = priceMatch?.let { parseMoney(it.groupValues[1], negative = it.groupValues[2] == "-") }

            // Totals section. OCR often breaks these words on wide receipt fonts ("SUBTOT AL",
            // "T O T A L"), so the long ones are also checked with the spaces taken out.
            val squashed = upper.replace(" ", "")
            val stop = stopWords.firstOrNull { upper.contains(it) } ?: squashedStops.firstOrNull { squashed.contains(it) }
            if (stop != null && price != null && !discountWords.any { upper.contains(it) }) {
                when {
                    squashed.contains("SUB") && squashed.contains("TOT") -> subtotal = price
                    upper.contains("TAX") && !squashed.contains("TOTAL") -> tax = (tax ?: 0.0) + price
                    squashed.contains("TOTAL") || squashed.contains("BALANCE") || squashed.contains("AMOUNTDUE") -> {
                        if (total == null) total = price
                    }
                }
                reachedTotals = true
                continue
            }
            if (reachedTotals) continue
            if (skipWords.any { it.containsMatchIn(upper) }) continue

            // Quantity line, e.g. "2 @ 1.29" (belongs to previous or next item)
            val q = qtyAt.find(row)
            if (q != null && row.count { it.isLetter() } <= 3) {
                val qty = q.groupValues[1].toDouble()
                val unit = parseMoney(q.groupValues[2])
                val last = lines.lastOrNull()
                if (last != null && price != null && kotlin.math.abs(last.price - qty * unit) < 0.02) {
                    lines[lines.lastIndex] = last.copy(quantity = qty)
                } else if (last != null && price == null) {
                    lines[lines.lastIndex] = last.copy(quantity = qty)
                } else {
                    pendingQty = qty to unit
                }
                continue
            }
            val w = weightAt.find(row)
            if (w != null && row.count { it.isLetter() } <= 6) {
                val last = lines.lastOrNull()
                if (last != null) lines[lines.lastIndex] = last.copy(quantity = parseMoney(w.groupValues[1]))
                continue
            }

            if (price == null || priceMatch == null) continue
            var namePart = row.substring(0, priceMatch.range.first).trim()

            // Discounts reduce the previous item
            if (price < 0 || discountWords.any { upper.contains(it) }) {
                val last = lines.lastOrNull()
                if (last != null) lines[lines.lastIndex] = last.copy(discount = last.discount + kotlin.math.abs(price))
                continue
            }

            var code: String? = null
            leadingCode.find(namePart)?.let { code = it.groupValues[1]; namePart = namePart.substring(it.range.last + 1) }
            embeddedUpc.find(" $namePart")?.let { m ->
                code = code ?: m.groupValues[1]
                namePart = (" $namePart").substring(0, m.range.first).trim()
            }
            namePart = namePart.trim(' ', '-', '*', '.', ':', '#')
            if (namePart.count { it.isLetter() } < 2) continue
            if (findDate(namePart) != null) continue

            var qty = 1.0
            pendingQty?.let { (pq, unit) -> if (kotlin.math.abs(pq * unit - price) < 0.02) qty = pq }
            pendingQty = null
            lines += ParsedLine(raw = row, name = namePart, price = price, quantity = qty, code = code)
        }

        return ParsedReceipt(store, date, subtotal, tax, total, dropTotalsReadAsItems(lines, subtotal, total))
    }

    /**
     * Safety net: a "line" whose price equals the sum of all the others, or the receipt's
     * subtotal/total, is a totals row the OCR garbled beyond recognition. Drop it.
     */
    private fun dropTotalsReadAsItems(lines: List<ParsedLine>, subtotal: Double?, total: Double?): List<ParsedLine> {
        if (lines.size < 3) return lines
        val sum = lines.sumOf { it.price - it.discount }
        return lines.filterNot { l ->
            val rest = sum - (l.price - l.discount)
            val near = { x: Double? -> x != null && kotlin.math.abs(l.price - x) < 0.015 }
            l.price > 0 && (kotlin.math.abs(l.price - rest) < 0.015 || (near(subtotal) && rest > 0) || near(total))
        }
    }

    /** OCR sometimes puts a name and its price on separate rows: "BANANAS" / "1.29". Join them back up. */
    private fun mergeSplitRows(rows: List<String>): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        val priceOnly = Regex("""^-?\$?\s?\d{1,5}[.,]\d{2}\s*-?\s*[A-Z]{0,2}$""")
        while (i < rows.size) {
            val r = rows[i]
            val next = rows.getOrNull(i + 1)
            if (next != null && priceAtEnd.find(r) == null && r.count { it.isLetter() } >= 3 && priceOnly.matches(next)) {
                out += "$r $next"
                i += 2
            } else {
                out += r
                i++
            }
        }
        return out
    }

    fun detectStore(rows: List<String>): String? {
        val head = rows.take(12).joinToString("\n").uppercase(Locale.US)
        val all = rows.joinToString("\n").uppercase(Locale.US)
        knownStores.firstOrNull { Regex("\\b${Regex.escape(it)}\\b").containsMatchIn(head) }?.let { return pretty(it) }
        knownStores.firstOrNull { Regex("\\b${Regex.escape(it)}\\b").containsMatchIn(all) }?.let { return pretty(it) }
        return rows.take(4).firstOrNull { r -> r.count { it.isLetter() } >= 3 && priceAtEnd.find(r) == null }
            ?.let { pretty(it) }
    }

    private fun pretty(s: String): String =
        s.lowercase(Locale.US).split(' ').joinToString(" ") { w ->
            if (w.length <= 3 && w.all { it.isLetter() } && w in setOf("cvs", "heb", "bjs", "tj")) w.uppercase()
            else w.replaceFirstChar { it.titlecase(Locale.US) }
        }

    fun parseMoney(s: String, negative: Boolean = false): Double {
        val v = s.replace("$", "").replace(" ", "").replace(',', '.').toDouble()
        return if (negative) -kotlin.math.abs(v) else v
    }

    private val datePatterns = listOf(
        Regex("""\b(\d{1,2})[/\-.](\d{1,2})[/\-.](\d{2,4})\b""") to "MDY",
        Regex("""\b(\d{4})[/\-.](\d{1,2})[/\-.](\d{1,2})\b""") to "YMD",
        Regex("""\b(JAN|FEB|MAR|APR|MAY|JUN|JUL|AUG|SEP|SEPT|OCT|NOV|DEC)[A-Z]*\.?\s+(\d{1,2}),?\s+(\d{2,4})\b""", RegexOption.IGNORE_CASE) to "MON_D_Y",
        Regex("""\b(\d{1,2})\s+(JAN|FEB|MAR|APR|MAY|JUN|JUL|AUG|SEP|SEPT|OCT|NOV|DEC)[A-Z]*\.?\s+(\d{2,4})\b""", RegexOption.IGNORE_CASE) to "D_MON_Y",
    )
    private val months = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")

    /** Finds a full date (day, month, year) in free text. Used for receipts and "best by" stamps. */
    fun findDate(text: String): LocalDate? {
        for ((re, kind) in datePatterns) {
            for (m in re.findAll(text)) {
                val g = m.groupValues
                val d = try {
                    when (kind) {
                        "MDY" -> safeDate(year(g[3]), g[1].toInt(), g[2].toInt())
                            ?: safeDate(year(g[3]), g[2].toInt(), g[1].toInt())
                        "YMD" -> safeDate(g[1].toInt(), g[2].toInt(), g[3].toInt())
                        "MON_D_Y" -> safeDate(year(g[3]), monthOf(g[1]), g[2].toInt())
                        else -> safeDate(year(g[3]), monthOf(g[2]), g[1].toInt())
                    }
                } catch (_: Exception) { null }
                if (d != null) return d
            }
        }
        return null
    }

    /** Best-by stamps often omit the day ("BEST BY DEC 2027", "EXP 03/27"). Returns the last day of that month. */
    fun findExpiryDate(text: String): LocalDate? {
        val upper = text.uppercase(Locale.US).replace('O', '0').let { fixed ->
            // only undo O->0 inside month names
            months.fold(fixed) { acc, m -> acc.replace(m.replace('O', '0'), m) }
        }
        findDate(upper)?.let { return it }
        Regex("""\b(JAN|FEB|MAR|APR|MAY|JUN|JUL|AUG|SEP|OCT|NOV|DEC)[A-Z]*\.?\s*(\d{2,4})\b""").find(upper)?.let {
            return safeDate(year(it.groupValues[2]), monthOf(it.groupValues[1]), 1)?.let { d -> d.withDayOfMonth(d.lengthOfMonth()) }
        }
        Regex("""\b(?:EXP|BB|BEST BY|USE BY|SELL BY|BBD)\W*(\d{1,2})[/\-.](\d{2,4})\b""").find(upper)?.let {
            return safeDate(year(it.groupValues[2]), it.groupValues[1].toInt(), 1)?.let { d -> d.withDayOfMonth(d.lengthOfMonth()) }
        }
        return null
    }

    private fun monthOf(s: String) = months.indexOf(s.uppercase(Locale.US).take(3)) + 1
    private fun year(s: String): Int = s.toInt().let { if (it < 100) 2000 + it else it }
    private fun safeDate(y: Int, m: Int, d: Int): LocalDate? =
        if (y !in 2000..2099 || m !in 1..12 || d !in 1..31) null
        else try { LocalDate.of(y, m, d) } catch (_: Exception) { null }
}
