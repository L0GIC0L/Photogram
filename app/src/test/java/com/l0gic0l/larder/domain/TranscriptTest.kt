package com.l0gic0l.larder.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TranscriptTest {
    @Test fun listsLinesTotalsAndScannedText() {
        val t = Transcript.build(
            "Aldi", LocalDate.of(2026, 12, 6),
            listOf(
                Transcript.Line("Protein Greek Yogurt 4 pk", "Protein Greek 4pk", 1.0, 3.69),
                Transcript.Line("Popz Protein Popcorn", "Popz Protein", 2.0, 3.78),
                Transcript.Line("Parchment Paper", "PARCHMENT PAPER", 1.0, 2.79),
            ),
            subtotal = 10.26, tax = 0.10, total = 10.36, rawText = "ALDI\n399441 Parchment Paper 2.79 NC\n",
        )
        val lines = t.lines()
        assertEquals("Aldi", lines[0])
        assertEquals("Sun, Dec 6, 2026", lines[1])
        assertTrue(t.contains("Popz Protein Popcorn x2"))
        assertTrue("raw shown when it differs", t.contains("  Protein Greek 4pk"))
        assertTrue("raw hidden when it only differs in case", !t.contains("  PARCHMENT PAPER"))
        assertTrue(lines.any { it.startsWith("Total") && it.endsWith("10.36") })
        assertTrue(t.contains("Scanned text") && t.contains("399441 Parchment Paper 2.79 NC"))
        // Columns line up.
        assertTrue(lines.filter { it.isNotBlank() && it.last().isDigit() && it.contains('.') && !it.startsWith("399441") }.all { it.length == 40 })
    }
}
