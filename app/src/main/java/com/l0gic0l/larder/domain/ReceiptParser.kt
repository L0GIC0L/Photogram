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
    /** The chain, when the receipt names one we know. */
    val chain: StoreInfo? = null,
) {
    val itemsSum: Double get() = lines.sumOf { it.price - it.discount }
}

/**
 * Turns OCR rows ("name ... price" on one row) into a structured receipt.
 * Pure Kotlin, no Android, so it is unit-tested directly.
 *
 * Handles the common US layouts: Aldi and Costco (item number first), Walmart (UPC after the name),
 * Target (item number first, "$" prices), Kroger and Food Lion (savings lines under the item),
 * weighed produce ("2.32 lb @ 0.54 /lb") and multiples ("2 @ 1.89", "2 AT 1 FOR 1.74").
 */
object ReceiptParser {

    private const val MONEY = """(?:\d{1,3}(?:,\d{3})+|\d{1,5})[.,]\d{2}"""
    private val priceAtEnd = Regex("""(-?\$?\s?-?$MONEY)\s*(-)?\s*([A-Z*]{0,3})\s*$""")
    /** A unit price: like [MONEY], but Kroger prints "@ .59 /lb". */
    private const val UNIT = """(?:\d{1,3}(?:,\d{3})+|\d{0,5})[.,]\d{2}"""

    /** "2 @ 1.89", "2 x 1.89", "QTY 2 @ 1.99 EA", "2 AT 1 FOR 1.74", "2 @ 2 FOR 5.00". */
    private val qtyRow = Regex(
        """^\s*(?:QTY\s*)?(\d{1,3}(?:\.\d+)?)\s*(?:EA\s*)?(?:@|X|x|\*|AT)\s*(?:(\d{1,2})\s*(?:FOR|/)\s*)?\$?($UNIT)""",
        RegexOption.IGNORE_CASE,
    )
    /** "2.32 lb @ 1 lb / 0.54", "2.11 lb @ 0.59 /lb", "1.234 lb x 0.59 /lb", "0.62 kg @ $2.18/kg". */
    private val weightRow = Regex(
        """(\d+[.,]\d{1,3})\s*(?:LB|LBS|KG|OZ)\b[^@]*?(?:@|\bx\b|\bX\b)\s*(?:\d+\s*(?:LB|KG)\s*/\s*)?\$?($UNIT)""",
        RegexOption.IGNORE_CASE,
    )
    /** The same, printed on the item's own row after its name: "GROUND BEEF 1.52 lb @ 4.99 /lb", "CHIPS 2 @ 1.89". */
    private val inlineMeasure = Regex(
        """\s(\d+[.,]\d{1,3}\s*(?:LB|LBS|KG)|\d{1,3})\s*(?:EA\s*)?(?:@|\bx\b|\bX\b|\*)\s*\$?($UNIT)\s*(?:(?:USD\s*)?/\s*(?:LB|KG)|EA)?\s*$""",
        RegexOption.IGNORE_CASE,
    )
    /** Costco's instant savings name the item they belong to: "/1234567 3.00-". */
    private val couponFor = Regex("""/\s?(\d{4,14})\b""")
    private val leadingCode = Regex("""^\s*(?:[A-Z]\s+)?(\d{4,14}|\d{3}-\d{2}-\d{4})\s+""")
    private val embeddedUpc = Regex("""\s(\d{8,14})\s*[A-Z]{0,2}\s*$""")
    private val taxFlagBeforePrice = Regex("""\s+(?:T|N|X|FN|NF|TF|FT)\s*$""")

    private val stopWords = listOf(
        "SUBTOTAL", "SUB TOTAL", "SUB-TOTAL", "TOTAL", "BALANCE", "AMOUNT DUE", "TAX",
    )
    private val squashedStops = listOf("SUBTOTAL", "TOTAL", "BALANCE", "AMOUNTDUE")
    private fun words(vararg w: String) = w.map { Regex("(?<![A-Z])" + Regex.escape(it) + "(?![A-Z])") }
    private val skipWords = words(
        "CHANGE", "CASH", "VISA", "MASTERCARD", "AMEX", "DISCOVER", "DEBIT", "CREDIT", "TENDER", "PAYMENT",
        "APPROVED", "AUTH", "ACCT", "ACCOUNT", "CARD", "REF#", "REF:", "REF NO", "TRANS", "TERMINAL", "CASHIER", "REGISTER", "STORE #",
        "ST#", "TC#", "OP#", "TE#", "TR#", "TEL", "PHONE", "WWW.", ".COM", "THANK", "ITEMS SOLD", "# ITEMS", "CHIP READ", "CONTACTLESS", "APPROVAL",
        "EBT", "SNAP", "RETURN POLICY", "SURVEY", "RECEIPT", "MEMBER", "REWARDS", "POINTS",
        "REG PRICE", "REGULAR PRICE", "ORIG PRICE", "ORIGINAL PRICE", "UNIT PRICE", "PRICE PER",
    )
    /** A line that takes money off the item above it. */
    private val discountWords = words(
        "SAVINGS", "SAVING", "COUPON", "CPN", "DISCOUNT", "DISC", "INSTANT SAV", "MARKDOWN", "PRICE CUT",
        "PROMOTION", "PROMO", "MVP", "BOGO", "CIRCLE", "TPD",
    )
    /** Savings totals ("YOU SAVED 5.00"): already counted on the lines above, so ignored. */
    private val summaryWords = words(
        "TOTAL SAVINGS", "TOTAL SAVED", "YOU SAVED", "YOUR SAVINGS", "TODAYS SAVINGS", "TODAY'S SAVINGS", "SAVINGS TOTAL",
        "ANNUAL SAVINGS", "YEAR TO DATE", "LIFETIME SAVINGS",
    )

    fun parse(rows: List<String>): ParsedReceipt {
        val clean = rows.map { it.replace('\t', ' ').replace(Regex("\\s+"), " ").trim() }.filter { it.isNotEmpty() }
        val merged = mergeSplitRows(clean)

        val chain = Stores.detect(merged)
        val store = chain?.name ?: fallbackStoreName(merged)
        val date = merged.firstNotNullOfOrNull { findDate(it) }
        var subtotal: Double? = null
        var tax: Double? = null
        var total: Double? = null

        val lines = mutableListOf<ParsedLine>()
        var pendingQty: Measure? = null
        var pendingName: String? = null
        var reachedTotals = false

        for (row in merged) {
            val upper = row.uppercase(Locale.US)
            val priceMatch = priceAtEnd.find(row)
            val price = priceMatch?.let { parseMoney(it.groupValues[1], negative = it.groupValues[2] == "-") }

            if (summaryWords.any { it.containsMatchIn(upper) }) continue

            // Totals section. OCR often breaks these words on wide receipt fonts ("SUBTOT AL",
            // "T O T A L"), so the long ones are also checked with the spaces taken out.
            val squashed = upper.replace(" ", "")
            val stop = stopWords.firstOrNull { upper.contains(it) } ?: squashedStops.firstOrNull { squashed.contains(it) }
            if (stop != null && price != null && discountWords.none { it.containsMatchIn(upper) }) {
                when {
                    // "ORDER TOTAL" (Publix) is before tax; "GRAND TOTAL" after it.
                    (squashed.contains("SUB") && squashed.contains("TOT")) || squashed.contains("ORDERTOTAL") -> subtotal = price
                    upper.contains("TAX") && !squashed.contains("TOTAL") -> tax = (tax ?: 0.0) + price
                    squashed.contains("GRANDTOTAL") -> total = price
                    squashed.contains("TOTAL") || squashed.contains("BALANCE") || squashed.contains("AMOUNTDUE") -> {
                        if (total == null) total = price
                    }
                }
                reachedTotals = true
                continue
            }
            if (reachedTotals) continue

            // Savings, coupons and voids take money off an item above.
            if (price != null && (price < 0 || discountWords.any { it.containsMatchIn(upper) })) {
                val amount = kotlin.math.abs(price)
                if (upper.contains("VOID")) {
                    val i = lines.indexOfLast { kotlin.math.abs(it.price - it.discount - amount) < 0.005 }
                    if (i >= 0) { lines.removeAt(i); continue }
                }
                val target = couponFor.find(row)?.groupValues?.get(1)?.let { c -> lines.indexOfLast { it.code == c } }?.takeIf { it >= 0 }
                    ?: lines.lastIndex
                if (target >= 0) lines[target] = lines[target].let { it.copy(discount = it.discount + amount) }
                continue
            }
            if (skipWords.any { it.containsMatchIn(upper) }) continue

            // Multiples and weighed items: belong to the line above, or carry the price for a name above them.
            val measure = measureOf(row)
            if (measure != null) {
                val rowTotal = priceMatch?.takeIf { it.range.first >= measure.end }?.let { price }
                val last = lines.lastOrNull()
                when {
                    pendingName != null && rowTotal != null -> {
                        lines += ParsedLine(raw = "$pendingName $row", name = cleanName(pendingName), price = rowTotal, quantity = measure.quantityFor(rowTotal))
                        pendingName = null
                    }
                    // Printed under its item ("2 x 1.89" under a 3.78 line)...
                    last != null && (measure.fits(last.price) || (rowTotal != null && kotlin.math.abs(last.price - rowTotal) < 0.02)) ->
                        lines[lines.lastIndex] = last.copy(quantity = measure.quantityFor(last.price))
                    // ...or above it ("2 AT 1 FOR 1.74" then the 3.48 line).
                    else -> pendingQty = measure
                }
                continue
            }

            if (price == null || priceMatch == null) {
                pendingName = row.takeIf { r -> r.count { it.isLetter() } >= 3 }
                continue
            }
            pendingName = null
            var namePart = row.substring(0, priceMatch.range.first).trim()

            var code: String? = null
            leadingCode.find(namePart)?.let { code = it.groupValues[1].replace("-", ""); namePart = namePart.substring(it.range.last + 1) }
            embeddedUpc.find(" $namePart")?.let { m ->
                code = code ?: m.groupValues[1]
                namePart = (" $namePart").substring(0, m.range.first).trim()
            }
            namePart = cleanName(namePart)
            var inlineQty: Double? = null
            inlineMeasure.find(namePart)?.let { m ->
                val q = parseMoney(m.groupValues[1].filter { it.isDigit() || it == '.' || it == ',' })
                if (Measure(q, parseMoney(m.groupValues[2]), 0).fits(price) && m.range.first > 0) {
                    inlineQty = q
                    namePart = cleanName(namePart.substring(0, m.range.first))
                }
            }
            if (namePart.count { it.isLetter() } < 2) continue
            if (findDate(namePart) != null) continue

            val qty = inlineQty ?: pendingQty?.takeIf { it.fits(price) }?.qty ?: 1.0
            pendingQty = null
            lines += ParsedLine(raw = row, name = namePart, price = price, quantity = qty, code = code)
        }

        val combined = combineRepeats(lines)
        return ParsedReceipt(store, date, subtotal, tax, total, dropTotalsReadAsItems(combined, subtotal, total), chain)
    }

    /** A multiples or weight row: how many (or how heavy), at what unit price, and where that price ends. */
    private class Measure(val qty: Double, val unit: Double, val end: Int) {
        /** True when [lineTotal] is this many at this price (allowing for rounding on weighed items). */
        fun fits(lineTotal: Double) = qty > 0 && kotlin.math.abs(lineTotal - qty * unit) <= 0.03 + lineTotal * 0.02

        /**
         * How many, for a line costing [lineTotal]. A count the camera read as 0 ("6 @ 1.99" as
         * "0 @ 1.99") is worked out from the total; with nothing to work from, it's one.
         */
        fun quantityFor(lineTotal: Double): Double {
            if (qty > 0) return qty
            if (unit <= 0 || lineTotal <= 0) return 1.0
            val q = lineTotal / unit
            val whole = kotlin.math.round(q)
            return if (whole >= 1 && kotlin.math.abs(q - whole) < 0.05) whole else kotlin.math.round(q * 1000) / 1000
        }
    }

    private fun measureOf(row: String): Measure? {
        val letters = row.count { it.isLetter() }
        qtyRow.find(row)?.takeIf { letters <= 6 }?.let { m ->
            val per = m.groupValues[2].toIntOrNull()?.coerceAtLeast(1) ?: 1
            return Measure(parseMoney(m.groupValues[1]), parseMoney(m.groupValues[3]) / per, m.range.last + 1)
        }
        weightRow.find(row)?.takeIf { letters <= 10 }?.let { m ->
            return Measure(parseMoney(m.groupValues[1]), parseMoney(m.groupValues[2]), m.range.last + 1)
        }
        return null
    }

    private fun cleanName(s: String): String =
        s.replace(Regex("<[A-Z]>"), " ").replace(taxFlagBeforePrice, "").replace(Regex("\\s+"), " ")
            .trim(' ', '-', '*', '.', ':', '#')

    /**
     * Walmart and Costco print one line per unit: two identical lines (same item number, same price)
     * become one line with quantity 2.
     */
    private fun combineRepeats(lines: List<ParsedLine>): List<ParsedLine> {
        val out = mutableListOf<ParsedLine>()
        for (l in lines) {
            val prev = out.lastOrNull()
            if (prev != null && l.code != null && prev.code == l.code && l.discount == 0.0 &&
                kotlin.math.abs(prev.price / prev.quantity - l.price / l.quantity) < 0.005
            ) {
                out[out.lastIndex] = prev.copy(quantity = prev.quantity + l.quantity, price = prev.price + l.price)
            } else {
                out += l
            }
        }
        return out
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
        val priceOnly = Regex("""^-?\$?\s?-?$MONEY\s*-?\s*[A-Z]{0,2}$""")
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

    /** The store's name for a receipt: a known chain, else the first line that reads like a name. */
    fun detectStore(rows: List<String>): String? = Stores.detect(rows)?.name ?: fallbackStoreName(rows)

    private fun fallbackStoreName(rows: List<String>): String? =
        rows.take(4).firstOrNull { r -> r.count { it.isLetter() } >= 3 && priceAtEnd.find(r) == null }?.let { pretty(it) }

    private fun pretty(s: String): String =
        s.lowercase(Locale.US).split(' ').joinToString(" ") { w ->
            if (w.length <= 3 && w.all { it.isLetter() } && w in setOf("cvs", "heb", "bjs", "tj")) w.uppercase()
            else w.replaceFirstChar { it.titlecase(Locale.US) }
        }

    fun parseMoney(s: String, negative: Boolean = false): Double {
        var t = s.replace("$", "").replace(" ", "")
        val minus = t.startsWith("-") || t.endsWith("-")
        t = t.trim('-')
        // "1,234.56" has a thousands comma; "3,49" is a decimal comma.
        t = if (t.contains('.') && t.contains(',')) t.replace(",", "") else t.replace(',', '.')
        val v = t.toDouble()
        return if (negative || minus) -kotlin.math.abs(v) else v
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
