package com.l0gic0l.larder.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** A real Aldi receipt (Dec 2026), transcribed as OCR rows: SKU prefixes, tax codes, "2 x" lines. */
class AldiLynchburgReceiptTest {
    private val rows = """
ALDI
Store #070
2617 Lakeside Dr.
Lynchburg
https://help.aldi.us
399441 Parchment Paper  2.79 NC
595893 GF Stuffing  3.39 FB
356562 Flat Leaf Spinach  1.89 FB
383262 Protein Greek 4pk  3.69 FB
646846 Cleaning Eraser  1.59 NC
451131 Applesauce Cups  1.99 FB
385145 93% Organic Beef  7.29 FB
720897 Popz Protein  3.78 NB
2 x 1.89
751461 Fiber Soda  1.49 NB
738514 Yellowin Tuna  4.98 FB
2 x 2.49
356425 Mini Cucumbers  1.89 FB
731287 Chckn Mpl 15ct  14.99 FB
343825 Assorted Hummus  2.59 FB
398613 Organic Turkey  4.99 FB
399610 Holiday Qt/Gal Bag  2.99 NC
575465 Flavored Nut Mix  9.58 FB
2 x 4.79
356375 Gourmet Medley Tom  2.99 FB
750664 Gift Tape  2.49 NC
400549 Org Squash/Potato  2.49 FB
356585 Peeled Garlic  2.99 FB
662015 Popz Fall Flavors  1.49 FB
304648 Chocolate Waves  3.47 FB
381719 Xmas Tree Brioche  7.49 FB
565554 Paper Bags  0.14 NC
416986 Unsweetened Almond  2.29 FB
704626 Inst White Rice  2.89 FB
388137 Large Eggs  1.65 FB
341878 Yellow Onions  2.39 FB
SUBTOTAL  102.68
C-Taxable @5.300%  0.53
B-Taxable @1.000%  0.93
AMOUNT DUE  104.14
T O T A L  104.14
31 ITEMS
Mastercard  $ 104.14
*9865 FC98/005/802 12/06/26 03:39PM
""".trim().lines()

    @Test fun parsesEveryLineAndTotals() {
        val r = ReceiptParser.parse(rows)
        assertEquals("Aldi", r.store)
        assertEquals(LocalDate.of(2026, 12, 6), r.date)
        assertEquals(28, r.lines.size)
        assertEquals(102.68, r.lines.sumOf { it.price - it.discount }, 0.001)
        assertEquals(102.68, r.subtotal!!, 0.001)
        assertEquals(104.14, r.total!!, 0.001)
        val popz = r.lines.first { it.name.startsWith("Popz Protein") }
        assertEquals(2.0, popz.quantity, 0.0)
        assertEquals(3.78, popz.price, 0.001)
        assertEquals("720897", popz.code)
    }

    @Test fun applesauceCupsAreFoodNotPaperCups() {
        assertEquals(Category.CANNED, Resolve.fromRules("Applesauce Cups").category)
        assertEquals(Category.PAPER, Resolve.fromRules("Paper Bags").category)
        assertEquals(Category.PAPER, Resolve.fromRules("Holiday Qt/Gal Bag").category)
        assertEquals(Category.PAPER, Resolve.fromRules("Parchment Paper").category)
        assertEquals(Category.SNACKS, Resolve.fromRules("Popz Protein").category)
    }

    @Test fun commonProduceIsSettledByRulesWithoutTheAi() {
        for (line in listOf("Mini Cucumbers", "Flat Leaf Spinach", "Peeled Garlic")) {
            val r = Resolve.fromRules(line)
            assertEquals(Category.PRODUCE, r.category)
            assertTrue(line, r.fullyExpanded)
        }
    }
}

class TotalsReadAsItemsTest {
    private val base = listOf("ALDI", "BANANAS 0.50 FB", "MILK 2.89 FB", "EGGS 1.65 FB")

    @Test fun subtotalWithBrokenSpacingIsNotAnItem() {
        val r = ReceiptParser.parse(base + listOf("SUBTOT AL 5.04", "T O T A L 5.04"))
        assertEquals(3, r.lines.size)
        assertEquals(5.04, r.subtotal!!, 0.001)
        assertEquals(5.04, r.total!!, 0.001)
    }

    @Test fun unrecognisableTotalsRowIsDroppedBecauseItEqualsTheSumOfTheRest() {
        val r = ReceiptParser.parse(base + listOf("5UBT0TXL 5.04"))
        assertEquals(listOf("BANANAS", "MILK", "EGGS"), r.lines.map { it.name })
    }
}
