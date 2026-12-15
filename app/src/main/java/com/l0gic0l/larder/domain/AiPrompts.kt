package com.l0gic0l.larder.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Prompt text and reply parsing for receipt-line decoding. Pure Kotlin so it can be exercised off-device. */
object AiPrompts {
    const val CLASSIFY_SYSTEM = "You are a precise shopping-receipt decoder. You answer with JSON only, no commentary."

    data class AiItem(val name: String?, val brand: String?, val category: String?, val storage: String?, val days: Int? = null)

    fun classifyPrompt(store: String?, raws: List<String>, houseBrands: Map<String, String>? = null): String = buildString {
        appendLine("Store: ${store ?: "unknown"}")
        appendLine("Allowed categories: ${Category.entries.joinToString(", ") { it.name }}")
        appendLine("Allowed storage: FRIDGE, FREEZER, PANTRY, NONE (NONE for anything that is not food or drink)")
        appendLine()
        appendLine("Each line below is a heavily abbreviated product from a shopping receipt.")
        appendLine("For each line give: the full product name in Title Case with every abbreviation written out (keep the size),")
        appendLine("the brand if one is written or implied (empty string if none), one category, where it is normally stored at home,")
        appendLine("and \"days\": days from purchase until the date printed on the SEALED package, as a US supermarket label")
        appendLine("typically shows it on the day it is bought: not a cautious guess, and not the time after opening.")
        appendLine("Typical: milk 14, yogurt and sour cream 30-40, hard cheese 60, bread 7, leafy greens 7, raw meat 3-5,")
        appendLine("bacon and hot dogs 35-45, frozen food 365. 0 if not food.")
        if (!houseBrands.isNullOrEmpty()) {
            // Only this store's initials: shorter, and "HF" can't be mistaken for another chain's brand.
            appendLine("${store ?: "This store"}'s own brands, printed as initials: " +
                houseBrands.entries.distinctBy { it.value }.take(12).joinToString(", ") { "${it.key} = ${it.value}" } + ".")
        } else {
            appendLine("Common store brands: GV = Great Value, KS = Kirkland Signature, MM = Member's Mark, EQ = Equate, MS = Mainstays,")
            appendLine("UP = up&up, GG = Good & Gather, SN = Simply Nature, FF = Friendly Farms, HF = Happy Farms, SS = Specially Selected.")
        }
        appendLine("Wine, beer and spirits are ALCOHOL. Cookies, chips and candy are SNACKS. Bag fees, deposits and coupons are FEE.")
        appendLine()
        appendLine("Examples:")
        appendLine("WHL WHT BRD 20OZ -> {\"name\":\"Whole Wheat Bread 20 oz\",\"brand\":\"\",\"category\":\"BAKERY\",\"storage\":\"PANTRY\",\"days\":7}")
        appendLine("GV FRZN PEAS 12OZ -> {\"name\":\"Frozen Peas 12 oz\",\"brand\":\"Great Value\",\"category\":\"FROZEN\",\"storage\":\"FREEZER\",\"days\":365}")
        appendLine("FF GRK YGRT 32OZ -> {\"name\":\"Greek Yogurt 32 oz\",\"brand\":\"Friendly Farms\",\"category\":\"DAIRY\",\"storage\":\"FRIDGE\",\"days\":40}")
        appendLine("GRND TRKY 93/7 -> {\"name\":\"Ground Turkey 93/7\",\"brand\":\"\",\"category\":\"POULTRY\",\"storage\":\"FRIDGE\",\"days\":3}")
        appendLine("DAWN DSH SOAP -> {\"name\":\"Dish Soap\",\"brand\":\"Dawn\",\"category\":\"CLEANING\",\"storage\":\"NONE\",\"days\":0}")
        appendLine("DW 2X4X8 STUD -> {\"name\":\"2x4x8 Lumber Stud\",\"brand\":\"\",\"category\":\"TOOLS\",\"storage\":\"NONE\",\"days\":0}")
        appendLine()
        appendLine("Reply with ONLY a JSON array, one object per line in the same order, each with an \"i\" field for the line number:")
        appendLine("""[{"i":1,"name":"...","brand":"...","category":"...","storage":"...","days":0}]""")
        appendLine()
        appendLine("Lines:")
        raws.forEachIndexed { i, r -> appendLine("${i + 1}. $r") }
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parseClassify(reply: String, expected: Int): List<AiItem?> {
        val start = reply.indexOf('[')
        val end = reply.lastIndexOf(']')
        if (start < 0 || end <= start) return emptyList()
        val body = reply.substring(start, end + 1)
        // Small models sometimes drop the commas between objects ("}\n{"); put them back before giving up.
        val arr = runCatching { json.parseToJsonElement(body) as JsonArray }.getOrNull()
            ?: runCatching { json.parseToJsonElement(body.replace(Regex("\\}\\s*\\{"), "},{")) as JsonArray }.getOrNull()
            ?: return emptyList()
        val result = arrayOfNulls<AiItem>(expected)
        arr.forEachIndexed { pos, el ->
            val o = el as? JsonObject ?: return@forEachIndexed
            val i = (o["i"]?.jsonPrimitive?.intOrNull ?: (pos + 1)) - 1
            if (i in 0 until expected) {
                result[i] = AiItem(
                    name = o["name"]?.jsonPrimitive?.contentOrNull,
                    brand = o["brand"]?.jsonPrimitive?.contentOrNull,
                    category = o["category"]?.jsonPrimitive?.contentOrNull,
                    storage = o["storage"]?.jsonPrimitive?.contentOrNull,
                    days = o["days"]?.jsonPrimitive?.let { it.intOrNull ?: it.contentOrNull?.filter(Char::isDigit)?.take(4)?.toIntOrNull() },
                )
            }
        }
        return result.toList()
    }

    /** The AI's shelf-life answer, if it is believable for where the item is kept. */
    fun plausibleDays(days: Int?, storage: Storage): Int? {
        val range = when (storage) {
            Storage.FRIDGE -> 1..120
            Storage.FREEZER -> 7..730
            Storage.PANTRY -> 1..1095
            Storage.NONE -> return null
        }
        return days?.takeIf { it in range }
    }
}
