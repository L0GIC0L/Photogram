package com.l0gic0l.larder.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Layouts found by running the reader over a few hundred real receipts (OCR text from a public dataset).
 * Each test is a small made-up receipt in the same layout, not the receipt itself.
 */
class RealReceiptLayoutsTest {
    private fun parse(vararg rows: String) = ReceiptParser.parse(rows.toList())
    private fun names(r: ParsedReceipt) = r.lines.map { it.name }

    @Test fun walmartTaxFlagReadAsZeroStillCounts() {
        val r = parse(
            "Walmart",
            "CANNED CORN 007874200011 F 0.88 0",
            "CANNED CORN 007874200011 F 0.88 0",
            "PAPER TOWEL 003700000222 6.47 X",
            "COUPON 37000 053700000222 1.00-0",
            "SUBTOTAL 7.23",
            "TAX 1 7.000 % 0.38",
            "TOTAL 7.61",
        )
        assertEquals(listOf("CANNED CORN", "PAPER TOWEL"), names(r))
        assertEquals(2.0, r.lines[0].quantity, 0.0)
        assertEquals(1.0, r.lines[1].discount, 0.001)
        assertEquals(7.23, r.itemsSum, 0.001)
    }

    @Test fun twoFlagsAfterThePrice() {
        val r = parse(
            "Walmart",
            "ORANGE JUICE 002500000777 F 2.98 R X",
            "RED TOMATOES",
            "0.62 lb @ 1.69 / lb 1.05 ** *",
            "TOTAL 4.03",
        )
        assertEquals(listOf("ORANGE JUICE", "RED TOMATOES"), names(r))
        assertEquals(4.03, r.itemsSum, 0.001)
    }

    @Test fun targetSavingsNotesAreNeitherItemsNorDiscounts() {
        val r = parse(
            "TARGET",
            "GROCERY 211000111 GREEK YOGURT FN $ 4.48",
            "Saved $ 1.00 off $ 5.98",
            "Cartwheel 10 % off $ 4.98",
            "211000222 PASTA SAUCE FN $ 5.97",
            "3 @ $ 1.99 ea",
            "211000333 WAFFLES FN 2 $ 2.50",
            "SUBTOTAL $ 12.95",
            "T = MN TAX 6.8750 % on $ 0.00 $ 0.00",
            "TOTAL $ 12.95",
        )
        assertEquals(listOf("GREEK YOGURT", "PASTA SAUCE", "WAFFLES"), names(r))
        assertEquals("211000111", r.lines[0].code)
        assertEquals(0.0, r.lines[0].discount, 0.0)
        assertEquals(3.0, r.lines[1].quantity, 0.0)
        assertEquals(12.95, r.itemsSum, 0.001)
    }

    @Test fun productNamesWithTotalsWordsAreStillProducts() {
        // "STAX" chips are not tax; "PURE BALANCE" dog food is not the balance.
        val r = parse(
            "Walmart",
            "STAX ORIGINAL 002840000333 F 1.00 X",
            "PURE BALANCE 068113100444 12.98 X",
            "SUBTOTAL 13.98",
            "TAX 1 7.000 % 0.98",
            "TOTAL 14.96",
        )
        assertEquals(listOf("STAX ORIGINAL", "PURE BALANCE"), names(r))
        assertEquals(0.98, r.tax!!, 0.001)
        assertEquals(14.96, r.total!!, 0.001)
    }

    @Test fun moreItemsAfterAnEarlySubtotal() {
        val r = parse(
            "Walmart",
            "SHOVEL 004436500555 29.96 X",
            "SUBTOTAL 29.96",
            "BIRD SEED 007874200666 8.97 X",
            "SUBTOTAL 38.93",
            "TAX 1 6.000 % 2.34",
            "TOTAL 41.27",
        )
        assertEquals(listOf("SHOVEL", "BIRD SEED"), names(r))
        assertEquals(38.93, r.subtotal!!, 0.001)
    }

    @Test fun repeatedItemsAreNotTakenForATotal() {
        // Three waters cost what the other lines add up to; they are still three waters.
        val r = parse(
            "Walmart",
            "SPARKLING WATER 007874200777 1.97 X",
            "SPARKLING WATER 007874200777 1.97 X",
            "SPARKLING WATER 007874200777 1.97 X",
            "MAC CHEESE 002100000888 F 1.96 T",
            "SPARKLING WATER 007874200777 1.97 X",
            "SPARKLING WATER 007874200777 1.97 X",
            "SUBTOTAL 11.81",
            "TOTAL 11.81",
        )
        assertEquals(11.81, r.itemsSum, 0.001)
        assertEquals(3.0, r.lines.first().quantity, 0.0)
    }

    @Test fun totalTaxIsTaxNotTheTotal() {
        val r = parse("Hannaford", "LENTILS DRIED 1.39 *", "BUNCH SPINACH 1.59 *", "TOTAL TAX 0.00", "BALANCE DUE 2.98")
        assertEquals(0.0, r.tax!!, 0.001)
        assertEquals(2.98, r.total!!, 0.001)
        assertEquals(2.98, r.itemsSum, 0.001)
    }

    @Test fun aVoidedEntryCancelsItsItem() {
        val r = parse(
            "Walmart",
            "CILANTRO 000000004889KF 0.98 N",
            "CILANTRO 000000004889KF 0.98 N",
            "** VOIDED ENTRY **",
            "CILANTRO 000000004889KF 0.98 - N",
            "LIMES 000000004048KI",
            "2 AT 1 FOR 0.68 1.36 N",
            "SUBTOTAL 2.34",
        )
        assertEquals(listOf("CILANTRO", "LIMES"), names(r))
        assertEquals("000000004048", r.lines[1].code)
        assertEquals(2.0, r.lines[1].quantity, 0.0)
        assertEquals(2.34, r.itemsSum, 0.001)
    }

    @Test fun aPriceWhosePointWasMissed() {
        val r = parse("Walmart", "ROLLED OATS 007874200999 F 2 48 N", "TOTAL 2.48")
        assertEquals(2.48, r.lines.single().price, 0.001)
    }

    @Test fun aProductWithACardWordIsStillAProduct() {
        val r = parse("Walmart", "GIFT CARD 087458600111 25.00 0", "SUBTOTAL 25.00", "TOTAL 25.00", "VISA TEND 25.00")
        assertEquals(listOf("GIFT CARD"), names(r))
    }

    @Test fun meijerWasNowRowsPriceTheItemAbove() {
        val r = parse(
            "meijer",
            "* 4125000111 TORTILLA CHIPS",
            "was 3.49 now 2.99 F",
            "* 4900000222 COLA 12PK",
            "2 @ 5.99",
            "was 13.98 now 11.98 F.",
            "TOTAL 14.97",
        )
        assertEquals(listOf("TORTILLA CHIPS", "COLA 12PK"), names(r))
        assertEquals("4125000111", r.lines[0].code)
        assertEquals(2.0, r.lines[1].quantity, 0.0)
        assertEquals(14.97, r.itemsSum, 0.001)
    }

    @Test fun albertsonsSalePricesAndSavingsNotes() {
        val r = parse(
            "Albertsons",
            "ALB SPAGHETTI",
            "WAS 2.09 1.49 F",
            "ALB SHRED CHEDDAR 2.49 F",
            "WAS 3.49 BB SAVINGS 1.00",
            "*** SUBTOTAL 3.98",
        )
        assertEquals("Albertsons", r.store)
        assertEquals(listOf("ALB SPAGHETTI", "ALB SHRED CHEDDAR"), names(r))
        assertEquals(0.0, r.lines[1].discount, 0.0)
        assertEquals(3.98, r.itemsSum, 0.001)
    }

    @Test fun krogerCouponThatMadeAnItemFreeIsNotTakenOffTwice() {
        val r = parse(
            "Kroger",
            "RAZOR BLADES 0.00 T",
            "SC 3291 AUTOMATIC COUPON 4.49",
            "RAZOR BLADES 4.49 T",
            "MC SCANNED COUPON 4.00-",
            "TAX 0.04",
            "**** BALANCE 0.53",
        )
        assertEquals(0.49, r.itemsSum, 0.001)
    }

    @Test fun aWeighedItemWithoutItsAtSign() {
        val r = parse("Publix", "GINGER ROOT", "0.13 lb 4.99 / lb 0.65 F", "Order Total 0.65")
        assertEquals("GINGER ROOT", r.lines.single().name)
    }

    @Test fun aTotalsWordWithItsAmountOnTheNextRowIsNotAnItem() {
        val r = parse("CORNER CAFE", "SOUP 6.50", "SALAD 6.75", "SUBTOTAL", "£ 13.25", "20 % VAT 2.65", "TOTAL £ 15.90")
        assertEquals(listOf("SOUP", "SALAD"), names(r))
        assertEquals(2.65, r.tax!!, 0.001)
    }

    @Test fun smudgesBeforeAnItemNumberAreDropped() {
        val r = parse("COSTCO", "ليالي 27664 FROZEN BERRIES 8.99", "TOTAL 8.99")
        assertEquals("FROZEN BERRIES", r.lines.single().name)
        assertEquals("27664", r.lines.single().code)
    }

    @Test fun moneyWithTwoCommasDoesNotBreakTheReader() {
        assertEquals(1234.56, ReceiptParser.parseMoney("1,234,56"), 0.001)
        assertEquals(1234.56, ReceiptParser.parseMoney("1.234,56"), 0.001)
        assertEquals(3.49, ReceiptParser.parseMoney("3,49"), 0.001)
        ReceiptParser.parse(listOf("WARUNG", "1 NASI GORENG 32,000", "TOTAL 1,234,560"))
    }

    @Test fun storeBannersShowTheirOwnName() {
        val ralphs = parse("RALPHS", "MILK 2.99", "TOTAL 2.99")
        assertEquals("Ralphs", ralphs.store)
        assertEquals("kroger", ralphs.chain?.key)
        assertEquals("Hannaford", parse("Hannaford", "MILK 2.99", "TOTAL 2.99").store)
        assertEquals("kroger", Stores.find("Fry's")?.key)
        assertEquals("ahold", Stores.find("Giant")?.key)
        assertEquals("gianteagle", Stores.find("Giant Eagle")?.key)
    }
}
