package com.l0gic0l.larder.domain

import java.util.Locale

/**
 * Some catalogues and online answers write product names in capitals ("VITAMIN D WHOLE MILK").
 * [tidy] puts words written all in capitals into title case ("Vitamin D Whole Milk"). Words
 * already in mixed case stay as they are, and so do acronyms (BBQ, USDA) and single letters
 * (Vitamin D). Units go lower case (16 oz), as do small words inside a name (Salame di Parma).
 */
object NameCase {
    private val acronyms = setOf(
        "BBQ", "USDA", "USA", "US", "UK", "NY", "NYC", "GF", "DHA", "EPA", "GMO", "IPA", "PB", "PBJ", "BLT", "XL", "XXL",
        "XS", "LED", "HD", "TV", "AA", "AAA", "DIY", "UHT", "MSG", "BPA", "OJ", "EVOO", "SPF", "UV", "II", "III", "IV",
        "XO", "HEB", "MCT", "CBD", "ABC", "TLC", "PET", "NFC", "RTD", "K", "IQF", "UPC",
    )
    private val units = setOf(
        "OZ", "FL", "LB", "LBS", "CT", "PK", "ML", "G", "KG", "GAL", "QT", "PT", "L", "EA", "DZ", "PC", "PCS", "CL", "MG", "CM", "MM",
    )
    private val small = setOf(
        "AND", "OF", "OR", "THE", "WITH", "IN", "FOR", "TO", "ON", "AT", "BY", "FROM", "AN", "AS", "N",
        "DE", "DEL", "DI", "DU", "LA", "LE", "CON", "ET", "EN", "AL",
    )

    /** More than 60 percent of the letters are capitals, as in "SUPER SWEET Corn". */
    fun isShouting(s: String): Boolean {
        val letters = s.filter(Char::isLetter)
        return letters.length >= 4 && letters.count(Char::isUpperCase) * 10 > letters.length * 6
    }

    fun tidy(name: String): String {
        if (name.none(Char::isUpperCase)) return name
        val shouting = isShouting(name)
        val words = name.trim().split(Regex("\\s+"))
        val out = words.mapIndexed { i, w -> word(w, first = i == 0, shouting = shouting) }.joinToString(" ")
        // "wild AHI TUNA" -> "Wild Ahi Tuna"
        return if (shouting) out.replaceFirstChar { it.titlecase(Locale.US) } else out
    }

    private fun word(w: String, first: Boolean, shouting: Boolean): String {
        val start = w.indexOfFirst { it.isLetterOrDigit() }
        if (start < 0) return w
        val end = w.indexOfLast { it.isLetterOrDigit() } + 1
        val lead = w.substring(0, start)
        val core = w.substring(start, end)
        val tail = w.substring(end)
        val letters = core.filter(Char::isLetter)
        // Mixed or lower case is somebody's choice (McCormick, iPhone), and one letter is a letter (Vitamin D).
        if (letters.length < 2 || letters.any(Char::isLowerCase)) return w
        val bare = core.uppercase(Locale.US)
        val fixed = when {
            bare.filter(Char::isLetter) in acronyms && core.none { it == '\'' } -> core
            // In a name that is mostly in lower case, a short word in capitals is likely an acronym (CAB beef).
            !shouting && letters.length <= 3 && bare !in units && bare !in small -> core
            core.any(Char::isDigit) -> digits(core)
            core.contains('&') -> core.replace("'S", "'s")
            !first && bare in units -> core.lowercase(Locale.US)
            !first && bare in small -> core.lowercase(Locale.US)
            else -> core.split('-').joinToString("-") { a -> a.split('/').joinToString("/") { b -> b.split('.').joinToString(".") { title(it) } } }
        }
        return lead + fixed + tail
    }

    /** "16CT" -> "16ct", "12OZ" -> "12oz"; others with digits ("V8", "7UP") stay. */
    private fun digits(core: String): String {
        val m = Regex("^(\\d+(?:[.,]\\d+)?)([A-Z]+)$").find(core) ?: return core
        return if (m.groupValues[2] in units) m.groupValues[1] + m.groupValues[2].lowercase(Locale.US) else core
    }

    /** "COZZI'S" -> "Cozzi's", "O'BRIEN" -> "O'Brien", "MCCORMICK" -> "McCormick". */
    private fun title(part: String): String {
        if (part.isEmpty()) return part
        val pieces = part.lowercase(Locale.US).split('\'')
        val head = pieces.first().let { p ->
            if (p.length > 3 && p.startsWith("mc")) "Mc" + p.substring(2).replaceFirstChar { it.titlecase(Locale.US) }
            else p.replaceFirstChar { it.titlecase(Locale.US) }
        }
        val rest = pieces.drop(1).map { p -> if (p in setOf("s", "t", "d", "ll", "re", "ve", "m", "n")) p else p.replaceFirstChar { it.titlecase(Locale.US) } }
        return (listOf(head) + rest).joinToString("'")
    }
}
