package com.l0gic0l.larder.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.time.LocalDate
import kotlin.random.Random

/**
 * Random and garbled receipts, as a bad photo or an odd printer can produce: nothing that reads
 * receipt text may throw, and what it returns must be usable numbers.
 */
class FuzzTest {
    private fun load(name: String): ProductMatcher {
        val f = listOf(File("src/main/assets/$name"), File("app/src/main/assets/$name")).first { it.exists() }
        return ProductMatcher(Json.parseToJsonElement(f.readText()).jsonArray.map { r ->
            val a = r as JsonArray
            CatalogProduct(a[0].jsonPrimitive.content, a[1].jsonPrimitive.content, a[2].jsonPrimitive.content,
                Category.fromKey(a[3].jsonPrimitive.content), a.getOrNull(4)?.jsonPrimitive?.content ?: "")
        })
    }

    private val words = listOf(
        "ALDI", "WALMART", "Walmart", "TARGET", "KROGER", "COSTCO", "WHOLESALE", "Publix", "LIDL", "SPROUTS", "Food Lion",
        "GV", "KRO", "KS", "MM", "GG", "FD", "SIMPLY", "BAREFOOT", "HAPPY FARMS", "Friendly Farms",
        "MILK", "WHL", "2%", "EGGS", "LG", "18CT", "BANANAS", "GRND", "BEEF", "BREAST", "CHKN", "BRSL", "SPRTS", "TP", "PPR TWL",
        "SUBTOTAL", "SUB TOTAL", "TOTAL", "ORDER TOTAL", "GRAND TOTAL", "TAX", "TAX1", "BALANCE DUE", "CHANGE", "CASH", "VISA",
        "DEBIT", "TEND", "SAVINGS", "YOU SAVED", "COUPON", "VOID", "RETURN", "REFUND", "BOTTLE DEPOSIT", "BAG FEE", "ITEMS SOLD",
        "@", "x", "X", "/lb", "lb", "LB", "kg", "ea", "/", "-", "--", "*", "**", "#", "N", "F", "T", "FT", "TF", "B", "E",
        "2 x", "3 @", "1.52 lb @ 4.99 /lb", "0.00", "-0.50", "0.50-", "(1.00)", "1,234.56", "12,34", "$4.99", "4.99 F",
        ".59", "5.", "00", "007874235186", "0078742351865", "4006381333931", "/1234567", "123456", "21204 0123",
        "12/14/2026", "12-14-26", "2026-12-14", "14 DEC 2026", "Dec 14, 2026", "13/45/2026", "02/30/2026", "99/99/99",
        "EXP", "BEST BY", "USE BY", "SELL BY", "12:34 PM", "TC#", "ST#", "OP#", "TE#", "TR#", "999999999999999999999.99",
        "1e9", "NaN", "Infinity", "-", "€", "£", "ñ", "é", "日本", "🍎", "\t", "  ", "|", "\\", "\"", "'", ",", ";", ":",
    )

    private fun row(r: Random): String {
        if (r.nextInt(40) == 0) return ""
        if (r.nextInt(200) == 0) return "W".repeat(r.nextInt(1, 3000))
        if (r.nextInt(100) == 0) return (1..r.nextInt(1, 60)).map { (r.nextInt(32, 0x2FF)).toChar() }.joinToString("")
        val n = r.nextInt(1, 7)
        val parts = (1..n).map { words[r.nextInt(words.size)] }.toMutableList()
        if (r.nextBoolean()) parts += "%d.%02d".format(r.nextInt(0, 300), r.nextInt(0, 100))
        if (r.nextInt(6) == 0) parts += listOf("N", "F", "T", "X", "B").random(r)
        return parts.joinToString(if (r.nextInt(5) == 0) "  " else " ")
    }

    private fun finite(v: Double?) = v == null || v.isFinite()

    @Test fun garbledReceiptsNeverBreakTheReader() {
        val r = Random(20261215)
        val matchers = listOf("Walmart", "Aldi", "Kroger", "Target").map { name ->
            val s = Stores.find(name)!!
            s to load(s.catalog!!)
        }
        val today = LocalDate.of(2026, 12, 15)
        repeat(3000) { i ->
            val rows = (1..r.nextInt(0, 45)).map { row(r) }
            try {
                val p = ReceiptParser.parse(rows)
                assertTrue("total $i", finite(p.total) && finite(p.subtotal) && finite(p.tax))
                p.lines.forEach { l ->
                    assertTrue("line $i: $l", l.price.isFinite() && l.discount.isFinite() && l.quantity.isFinite() && l.quantity > 0)
                }
                Stores.detect(rows)
                ReceiptParser.detectStore(rows)
                ReceiptParser.findExpiryDate(rows.joinToString("\n"))
                Duplicates.prices(rows)
                Transcript.build(
                    p.store ?: "Store", p.date ?: today, p.lines.map { Transcript.Line(it.name, it.raw, it.quantity, it.price) },
                    p.subtotal, p.tax, p.total, rows.joinToString("\n"),
                )
                val (store, m) = matchers[i % matchers.size]
                p.lines.forEach { l ->
                    Resolve.fromRules(l.name, store)
                    Resolve.fromRules(l.name, null)
                    val ex = Abbreviations.expand(l.name)
                    val cat = CategoryRules.categorize(ex) ?: Category.OTHER
                    ShelfLife.days(ex, cat, cat.defaultStorage)
                    m.match(l.name, 0.62, store)
                    m.repairOcr(l.name)
                    Prices.key(l.name)
                    l.code?.let { Barcodes.candidates(it).forEach(Barcodes::isValid) }
                }
                if (i % 10 == 0) rows.firstOrNull()?.let { m.search(it, 8) }
                Prices.insights(
                    p.lines.mapIndexed { k, l -> Purchase(k.toLong(), l.name, "", store.name, today.minusDays(k.toLong()), l.price, l.quantity, Category.OTHER) },
                    today,
                )
                AiPrompts.parseClassify(rows.joinToString("\n"), r.nextInt(0, 6))
                OffCategories.categorize(rows.map { "en:" + it.lowercase() }, rows.firstOrNull().orEmpty())
            } catch (t: Throwable) {
                fail("receipt $i threw $t\n" + rows.joinToString("\n") { "  [$it]" })
            }
        }
    }
}
