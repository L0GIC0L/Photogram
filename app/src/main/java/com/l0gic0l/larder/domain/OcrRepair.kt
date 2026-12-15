package com.l0gic0l.larder.domain

/**
 * Undoes the two OCR slips that wide receipt fonts cause most:
 *  - a glyph read as punctuation inside a word ("Fal]" -> "Fall", "Ch|ps" -> "Chips")
 *  - a word broken in two ("Whi te" -> "White", "Oni ons" -> "Onions")
 *
 * A split is rejoined only when the joined word is known and at least one half is not,
 * so genuine word pairs ("Pea Nut", "Ice Cream") are left alone. [isWord] should accept whole
 * words only: abbreviations such as "ONI" are exactly the fragments this is meant to join.
 */
object OcrRepair {
    private val glyphL = Regex("""(?<=[A-Za-z])[\]|](?=[A-Za-z]|$|\s)""")
    private val zeroInWord = Regex("""(?<=[A-Za-z])0(?=[A-Za-z])""")

    fun repair(name: String, isWord: (String) -> Boolean): String {
        val fixed = zeroInWord.replace(glyphL.replace(name, "l"), "o")
        val toks = fixed.split(' ').filter { it.isNotEmpty() }.toMutableList()
        fun known(t: String) = isWord(t.lowercase())
        fun letters(t: String) = t.isNotEmpty() && t.all { it.isLetter() }
        var i = 0
        while (i < toks.size - 1) {
            val a = toks[i]; val b = toks[i + 1]
            val joined = a + b.lowercase()
            if (letters(a) && letters(b) && known(joined) && (!known(a) || !known(b))) {
                toks[i] = if (a.all { it.isUpperCase() }) joined.uppercase() else joined
                toks.removeAt(i + 1)
            } else i++
        }
        return toks.joinToString(" ")
    }
}
