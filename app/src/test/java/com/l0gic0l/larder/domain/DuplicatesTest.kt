package com.l0gic0l.larder.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DuplicatesTest {
    private val day = LocalDate.of(2026, 12, 12)
    private val scan1 = listOf("ALDI", "811208 SN ORG HUMMUS 3.49 FA", "702114 FF WHL MILK 1G 2.89 FA", "BANANAS 0.50 FA", "448812 CHKN BRST 9.87 FA", "TOTAL 16.75")
    // The same receipt again, with OCR slips in the names and a misread total.
    private val scan2 = listOf("ALDI", "811208 SN 0RG HUMMUS 3.49 FA", "702114 FF WHL MLK 1G 2.89 FA", "BANANA5 0.50 FA", "448812 CHKN BRST 9.87 FA", "TOTAL 16.15")
    private val other = listOf("ALDI", "EGGS 2.12 FA", "BREAD 1.89 FA", "BUTTER 3.49 FA", "CHEESE 2.79 FA", "TOTAL 10.29")

    @Test fun sameReceiptScannedTwice() {
        assertTrue(Duplicates.likelySame(day, 16.75, Duplicates.prices(scan1), day, 16.15, Duplicates.prices(scan2)))
        assertTrue(Duplicates.likelySame(day, 16.75, emptyList(), day, 16.75, emptyList()))
    }

    @Test fun differentReceipts() {
        assertFalse(Duplicates.likelySame(day, 16.75, Duplicates.prices(scan1), day, 10.29, Duplicates.prices(other)))
        // Same lines on another day is a repeat shop, not a duplicate.
        assertFalse(Duplicates.likelySame(day, 16.75, Duplicates.prices(scan1), day.plusDays(7), 16.75, Duplicates.prices(scan1)))
        // Same total by chance, different lines.
        assertFalse(Duplicates.likelySame(day, 10.29, Duplicates.prices(scan1), day, 10.29, Duplicates.prices(other)))
    }
}
