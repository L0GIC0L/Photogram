package com.l0gic0l.larder.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ReceiptParserTest {

    private val aldi = """
        ALDI
        1250 Commerce Pkwy
        Store #87 (555) 555-0100
        811208 SN ORG HUMMUS 3.49 FA
        702114 FF WHL MILK 1G 2.89 FA
        2 @ 0.25
        BANANAS 0.50 FA
        448812 CHKN BRST BNLS 9.87 FA
        INSTANT SAVINGS -1.00
        BAG FEE 0.10 B
        SUBTOTAL 16.75
        TAX 0.12
        TOTAL 16.87
        DEBIT 16.87
        CHANGE 0.00
        12/10/26 18:42
    """.trimIndent().lines()

    @Test fun parsesStoreDateAndTotals() {
        val r = ReceiptParser.parse(aldi)
        assertEquals("Aldi", r.store)
        assertEquals(LocalDate.of(2026, 12, 10), r.date)
        assertEquals(16.75, r.subtotal!!, 0.001)
        assertEquals(0.12, r.tax!!, 0.001)
        assertEquals(16.87, r.total!!, 0.001)
    }

    @Test fun parsesLineItemsWithCodesQuantitiesAndDiscounts() {
        val r = ReceiptParser.parse(aldi)
        val names = r.lines.map { it.name }
        assertEquals(listOf("SN ORG HUMMUS", "FF WHL MILK 1G", "BANANAS", "CHKN BRST BNLS", "BAG FEE"), names)
        assertEquals("811208", r.lines[0].code)
        assertEquals(2.0, r.lines[2].quantity, 0.0)
        assertEquals(1.0, r.lines[3].discount, 0.001)
    }

    @Test fun mergesNameAndPriceOnSeparateRows() {
        val r = ReceiptParser.parse(listOf("WALMART", "GV EGGS LG 18CT", "3.12 N", "TOTAL 3.12"))
        assertEquals(1, r.lines.size)
        assertEquals("GV EGGS LG 18CT", r.lines[0].name)
        assertEquals(3.12, r.lines[0].price, 0.001)
    }

    @Test fun stripsWalmartUpc() {
        val r = ReceiptParser.parse(listOf("Walmart", "GV WHL MLK 1G 007874235186 F 3.48 N", "TOTAL 3.48"))
        assertEquals("GV WHL MLK 1G", r.lines.single().name)
        assertEquals("007874235186", r.lines.single().code)
    }

    @Test fun doesNotSkipItemsThatContainSkipWordFragments() {
        val r = ReceiptParser.parse(listOf("ALDI", "REFRIED BEANS 1.09", "CARDAMOM 2.49", "TOTAL 3.58"))
        assertEquals(2, r.lines.size)
    }

    @Test fun findsExpiryStamps() {
        assertEquals(LocalDate.of(2027, 3, 14), ReceiptParser.findExpiryDate("BEST BY MAR 14 2027"))
        assertEquals(LocalDate.of(2027, 12, 31), ReceiptParser.findExpiryDate("BEST BY DEC 2027"))
        assertEquals(LocalDate.of(2027, 6, 30), ReceiptParser.findExpiryDate("EXP 06/27"))
        assertEquals(LocalDate.of(2026, 12, 24), ReceiptParser.findExpiryDate("USE BY 12/24/26"))
        assertNull(ReceiptParser.findExpiryDate("no date here"))
    }

    @Test fun aCountTheCameraReadAsZeroComesFromTheLineTotal() {
        // "6 @ 1.99" read as "0 @ 1.99": six yogurts, not none.
        val yogurt = ReceiptParser.parse(listOf("GREEK YOGURT", "0 @ 1.99 11.94", "TOTAL 11.94")).lines.single()
        assertEquals(6.0, yogurt.quantity, 0.0)
        assertEquals(11.94, yogurt.price, 0.001)
        val bananas = ReceiptParser.parse(listOf("BANANAS", "0.00 lb @ 0.59 /lb 1.18", "TOTAL 1.18")).lines.single()
        assertEquals(2.0, bananas.quantity, 0.0)
        // Printed under its line, or with nothing to work it out from: never zero.
        val under = ReceiptParser.parse(listOf("GREEK YOGURT 11.94", "0 @ 1.99", "TOTAL 11.94")).lines.single()
        assertEquals(1.0, under.quantity, 0.0)
        ReceiptParser.parse(listOf("SPARKLING WATER", "0.00 * 0.00 47.54", "MILK 11.94", "0 @ 0.00 11.94")).lines.forEach {
            assertEquals(it.toString(), true, it.quantity > 0)
        }
    }
}
