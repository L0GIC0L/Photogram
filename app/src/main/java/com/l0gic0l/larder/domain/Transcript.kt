package com.l0gic0l.larder.domain

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A plain-text copy of a receipt: the decoded lines, the totals, and the text exactly as scanned. */
object Transcript {
    data class Line(val name: String, val raw: String, val quantity: Double, val price: Double)

    private const val WIDTH = 40

    fun build(
        store: String, date: LocalDate, lines: List<Line>,
        subtotal: Double?, tax: Double?, total: Double?, rawText: String,
    ): String = buildString {
        appendLine(store)
        appendLine(date.format(DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", Locale.US)))
        appendLine("-".repeat(WIDTH))
        lines.forEach { l ->
            val qty = if (l.quantity > 1.0) " x" + (if (l.quantity % 1.0 == 0.0) l.quantity.toInt().toString() else "%.2f".format(Locale.US, l.quantity)) else ""
            appendLine(row(l.name + qty, l.price))
            if (l.raw.isNotBlank() && !l.raw.equals(l.name, ignoreCase = true)) appendLine("  " + l.raw)
        }
        appendLine("-".repeat(WIDTH))
        appendLine(row("${lines.size} item${if (lines.size == 1) "" else "s"}", lines.sumOf { it.price }))
        subtotal?.let { appendLine(row("Subtotal", it)) }
        tax?.let { appendLine(row("Tax", it)) }
        total?.let { appendLine(row("Total", it)) }
        if (rawText.isNotBlank()) {
            appendLine()
            appendLine("Scanned text")
            appendLine("-".repeat(WIDTH))
            append(rawText.trimEnd())
            appendLine()
        }
    }.trimEnd() + "\n"

    private fun row(label: String, amount: Double): String {
        val money = "%.2f".format(Locale.US, amount)
        val room = WIDTH - money.length - 1
        val text = if (label.length > room) label.take(room - 1) + "…" else label
        return text.padEnd(room) + " " + money
    }
}
