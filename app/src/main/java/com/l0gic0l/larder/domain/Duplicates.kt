package com.l0gic0l.larder.domain

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToLong

/** Spotting the same receipt scanned twice. */
object Duplicates {
    /** The receipt's line prices in cents, as the parser reads them: two scans of one receipt agree on these. */
    fun prices(rows: List<String>): List<Long> = ReceiptParser.parse(rows).lines.map { (it.price * 100).roundToLong() }

    /** Share of the shorter list's prices that the other list also has (each price counted once per line). */
    fun overlap(a: List<Long>, b: List<Long>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val left = b.groupingBy { it }.eachCount().toMutableMap()
        var common = 0
        for (p in a) { val n = left[p] ?: 0; if (n > 0) { common++; left[p] = n - 1 } }
        return common.toDouble() / min(a.size, b.size)
    }

    /**
     * Same day, and either the same total with lines that don't disagree, or nearly the same lines
     * (one scan may have misread the total).
     */
    fun likelySame(aDate: LocalDate?, aTotal: Double?, aPrices: List<Long>, bDate: LocalDate?, bTotal: Double?, bPrices: List<Long>): Boolean {
        if (aDate == null || aDate != bDate) return false
        val enoughLines = min(aPrices.size, bPrices.size) >= 3
        val overlap = overlap(aPrices, bPrices)
        val sameTotal = aTotal != null && bTotal != null && abs(aTotal - bTotal) < 0.005
        return when {
            sameTotal -> !enoughLines || overlap >= 0.5
            enoughLines -> overlap >= 0.8
            else -> false
        }
    }
}
