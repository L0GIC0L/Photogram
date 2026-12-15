package com.l0gic0l.larder.domain

/** UPC / EAN helpers. */
object Barcodes {
    /** GS1 check digit for the digits before it. */
    fun checkDigit(body: String): Int {
        var sum = 0
        body.reversed().forEachIndexed { i, c -> sum += (c - '0') * if (i % 2 == 0) 3 else 1 }
        return (10 - sum % 10) % 10
    }

    fun isValid(code: String): Boolean =
        code.length in setOf(8, 12, 13, 14) && code.all(Char::isDigit) && checkDigit(code.dropLast(1)) == code.last() - '0'

    /**
     * Codes worth looking up for a number printed on a receipt. Walmart prints UPCs without their
     * check digit ("007874235186" for 078742351865), so that form is tried too. Short numbers are a
     * store's own item numbers and are only matched exactly.
     */
    fun candidates(printed: String): List<String> {
        val d = printed.filter(Char::isDigit)
        if (d.length < 11) return listOf(d)
        val withCheck = d + checkDigit(d)
        return if (isValid(d)) listOf(d, withCheck) else listOf(withCheck, d)
    }
}
