package com.l0gic0l.larder.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Receipt layouts of the big US chains, typed from the way each one prints. */
class StoreReceiptsTest {

    private fun parse(s: String) = ReceiptParser.parse(s.trimIndent().lines())
    private fun ParsedReceipt.line(name: String) = lines.single { it.name == name }

    @Test fun walmart() {
        val r = parse("""
            Walmart
            Save money. Live better.
            ( 434 ) 555 - 0100
            LYNCHBURG VA 24502
            ST# 01234 OP# 009012 TE# 12 TR# 04567
            GV WHL MLK 007874235186 F 3.18 N
            BANANAS 000000004011 KF 1.25 N
            2.32 lb @ 1 lb / 0.54
            MKTSD SALAD 068113100236 F 2.98 N
            GV SPRING WTR 007874201230 F 3.48 N
            2 AT 1 FOR 1.74
            PAPER TOWEL 003700074656 15.97 X
            PAPER TOWEL 003700074656 15.97 X
            SUBTOTAL 42.83
            TAX 1 5.300 % 1.69
            TOTAL 44.52
            VISA TEND 44.52
            CHANGE DUE 0.00
            # ITEMS SOLD 7
            TC# 1234 5678 9012 3456 7890
            12/14/26 18:42:10
        """)
        assertEquals("Walmart", r.store)
        assertEquals("walmart", r.chain?.key)
        assertEquals(LocalDate.of(2026, 12, 14), r.date)
        assertEquals(listOf("GV WHL MLK", "BANANAS", "MKTSD SALAD", "GV SPRING WTR", "PAPER TOWEL"), r.lines.map { it.name })
        assertEquals("007874235186", r.line("GV WHL MLK").code)
        assertEquals(2.32, r.line("BANANAS").quantity, 0.001)
        assertEquals(2.0, r.line("GV SPRING WTR").quantity, 0.001)
        assertEquals(2.0, r.line("PAPER TOWEL").quantity, 0.001)
        assertEquals(31.94, r.line("PAPER TOWEL").price, 0.001)
        assertEquals(42.83, r.itemsSum, 0.001)
        assertEquals(1.69, r.tax!!, 0.001)
        assertEquals(44.52, r.total!!, 0.001)
    }

    @Test fun walmartVoidAndMultipleAbove() {
        val r = parse("""
            WALMART SUPERCENTER
            GV EGGS 18CT 007874213390 F 4.12 N
            CHEEZ IT 002410010685 F 4.98 N
            VOID CHEEZ IT 002410010685 F 4.98-
            2 AT 1 FOR 2.50
            TIDE PODS 003700087310 5.00 X
            SUBTOTAL 9.12
        """)
        assertEquals(listOf("GV EGGS 18CT", "TIDE PODS"), r.lines.map { it.name })
        assertEquals(2.0, r.line("TIDE PODS").quantity, 0.001)
    }

    @Test fun target() {
        val r = parse("""
            TARGET
            Lynchburg - 434-555-0100
            12/14/2026 06:31 PM
            GROCERY
            212040165 GG WHOLE MILK NF $3.59
            071010131 MKT PASTA T $1.19
            Circle 5% off -$0.18
            HEALTH AND BEAUTY
            047-08-0003 UP&UP IBUPROFEN T $4.99
            ELECTRONICS
            207050013 HDMI CABLE T $12.99
            SUBTOTAL $22.58
            T = VA TAX 5.3000 on $19.17 $1.02
            TOTAL $23.60
            *1234 VISA CHARGE $23.60
        """)
        assertEquals("Target", r.store)
        assertEquals(listOf("GG WHOLE MILK", "MKT PASTA", "UP&UP IBUPROFEN", "HDMI CABLE"), r.lines.map { it.name })
        assertEquals("212040165", r.line("GG WHOLE MILK").code)
        assertEquals("047080003", r.line("UP&UP IBUPROFEN").code)
        assertEquals(0.18, r.line("MKT PASTA").discount, 0.001)
        assertEquals(22.58, r.itemsSum, 0.001)
        assertEquals(23.60, r.total!!, 0.001)
    }

    @Test fun kroger() {
        val r = parse("""
            KROGER
            Lynchburg, VA
            KRO 2% MILK 3.29 B
            SC KROGER SAVINGS 0.50-
            BANANAS 1.26 B
            2.13 lb @ .59 /lb
            ST ORG EGGS 4.99 B
            **** BALANCE 9.04
            TOTAL SAVINGS 0.50
        """)
        assertEquals("Kroger", r.store)
        assertEquals(listOf("KRO 2% MILK", "BANANAS", "ST ORG EGGS"), r.lines.map { it.name })
        assertEquals(0.50, r.line("KRO 2% MILK").discount, 0.001)
        assertEquals(2.13, r.line("BANANAS").quantity, 0.001)
        assertEquals(9.04, r.itemsSum, 0.001)
        assertEquals(9.04, r.total!!, 0.001)
    }

    @Test fun costcoCouponGoesToTheItemItNames() {
        val r = parse("""
            COSTCO WHOLESALE
            Lynchburg #1234
            E 1234567 KS WATER 40PK 3.99 N
            E 987654 ORG EGGS 24CT 7.49 N
            E 330013 /1234567 1.00-
            E 512345 KS PAPER TOWEL 19.99 Y
            SUBTOTAL 30.47
            TAX 1.06
            **** TOTAL 31.53
        """)
        assertEquals("Costco", r.store)
        assertEquals(listOf("KS WATER 40PK", "ORG EGGS 24CT", "KS PAPER TOWEL"), r.lines.map { it.name })
        assertEquals("1234567", r.line("KS WATER 40PK").code)
        assertEquals(1.00, r.line("KS WATER 40PK").discount, 0.001)
        assertEquals(0.0, r.line("ORG EGGS 24CT").discount, 0.001)
        assertEquals(30.47, r.itemsSum, 0.001)
    }

    @Test fun lidlWeighedItemUnderItsName() {
        val r = parse("""
            LIDL
            Bananas
            1.234 lb x 0.59 USD/lb 0.73 A
            Milk 2% gallon 2.79 A
            Pringles original 2 x 1.89 3.78 A
            SUBTOTAL 7.30
        """)
        assertEquals("Lidl", r.store)
        assertEquals(listOf("Bananas", "Milk 2% gallon", "Pringles original"), r.lines.map { it.name })
        assertEquals(1.234, r.line("Bananas").quantity, 0.001)
        assertEquals(0.73, r.line("Bananas").price, 0.001)
        assertEquals(2.0, r.line("Pringles original").quantity, 0.001)
        assertEquals(7.30, r.itemsSum, 0.001)
    }

    @Test fun publixOrderTotalIsBeforeTax() {
        val r = parse("""
            Publix
            Lynchburg, VA
            PUB WHOLE MILK GAL 4.29 F
            GREEK YOGURT 5.99 F
            Promotion -1.50
            GROUND BEEF 1.52 lb @ 4.99 /lb 7.58 F
            Order Total 16.36
            Sales Tax 0.46
            Grand Total 16.82
            Your Savings at Publix 1.50
        """)
        assertEquals("Publix", r.store)
        assertEquals(listOf("PUB WHOLE MILK GAL", "GREEK YOGURT", "GROUND BEEF"), r.lines.map { it.name })
        assertEquals(1.50, r.line("GREEK YOGURT").discount, 0.001)
        assertEquals(1.52, r.line("GROUND BEEF").quantity, 0.001)
        assertEquals(16.36, r.subtotal!!, 0.001)
        assertEquals(16.82, r.total!!, 0.001)
    }

    @Test fun thousandsAndSavingsSummaries() {
        val r = parse("""
            BEST BUY
            INSIGNIA 55IN 4K TV 1,299.99
            HDMI CABLE 19.99
            YOU SAVED 100.00
            SUBTOTAL 1,319.98
        """)
        assertEquals("Best Buy", r.store)
        assertEquals(1299.99, r.line("INSIGNIA 55IN 4K TV").price, 0.001)
        assertEquals(1319.98, r.itemsSum, 0.001)
    }

    @Test fun storeDetection() {
        fun detect(vararg rows: String) = Stores.detect(rows.toList())?.key
        // A store's own product further down doesn't change the store.
        assertEquals("walmart", detect("WALMART", "SAMS CHOICE COLA 1.98", "SAMS CLUB MEMBER"))
        assertEquals("samsclub", detect("SAM'S CLUB", "MM WATER 4.98"))
        // Product names that are also store names.
        assertNull(detect("LOCAL MARKET", "BRUSSELS SPROUTS 2.99", "GIANT PEACH 1.00"))
        assertEquals("sprouts", detect("SPROUTS", "BRUSSELS SPROUTS 2.99"))
        assertEquals("kroger", detect("RALPHS", "APPLES 3.00"))
        assertEquals("traderjoes", detect("TRADER JOE'S #123", "CHEESE 4.99"))
        assertEquals("aldi", detect("ALDI", "SN ORG HUMMUS 3.49"))
        assertEquals("homedepot", Stores.find("The Home Depot")?.key)
        assertEquals("walmart", Stores.find("WALMART SUPERCENTER")?.key)
    }

    @Test fun storeBrandsAndReturns() {
        val target = Stores.find("Target")
        val walmart = Stores.find("Walmart")
        val costco = Stores.find("Costco")
        assertEquals("Good & Gather", Resolve.fromRules("GG WHOLE MILK", target).brand)
        assertEquals("up&up", Resolve.fromRules("UP&UP IBUPROFEN", target).brand)
        assertEquals("Ibuprofen", Resolve.fromRules("UP&UP IBUPROFEN", target).name)
        assertEquals("Great Value", Resolve.fromRules("GV WHL MLK", walmart).brand)
        // "GV" means nothing at Target.
        assertEquals("", Resolve.fromRules("GV WHL MLK", target).brand)

        assertEquals(90, Stores.returnDays("Walmart", Category.TOOLS))
        assertEquals(30, Stores.returnDays("Walmart", Category.ELECTRONICS))
        assertEquals(365, Stores.returnDays("Target", Category.HOME, "Threshold"))
        assertNull(Stores.returnDays("Costco", Category.HOME))
        assertEquals(90, costco!!.returnDays(Category.ELECTRONICS))
        assertEquals(15, Stores.returnDays("Best Buy", Category.ELECTRONICS))
        assertNull(Stores.returnDays("Walmart", Category.DAIRY))
        assertEquals(Category.TOOLS.returnDays, Stores.returnDays("Corner Shop", Category.TOOLS))
        assertTrue(walmart!!.catalog != null)
    }

    @Test fun walmartUpcWithoutCheckDigit() {
        assertEquals(listOf("0078742351865", "007874235186"), Barcodes.candidates("007874235186"))
        assertTrue(Barcodes.isValid("078742351865"))
        assertEquals(listOf("1234567"), Barcodes.candidates("1234567"))
    }
}
