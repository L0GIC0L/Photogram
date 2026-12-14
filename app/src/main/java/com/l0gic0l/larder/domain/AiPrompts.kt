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

    data class AiItem(val name: String?, val brand: String?, val category: String?, val storage: String?)

    fun classifyPrompt(store: String?, raws: List<String>): String = buildString {
        appendLine("Store: ${store ?: "unknown"}")
        appendLine("Allowed categories: ${Category.entries.joinToString(", ") { it.name }}")
        appendLine("Allowed storage: FRIDGE, FREEZER, PANTRY, NONE (NONE for anything that is not food or drink)")
        appendLine()
        appendLine("Each line below is a heavily abbreviated product from a shopping receipt.")
        appendLine("For each line give: the full product name in Title Case with every abbreviation written out (keep the size),")
        appendLine("the brand if one is written or implied (empty string if none), one category, and where it is normally stored at home.")
        appendLine("Common store brands: GV = Great Value, KS = Kirkland Signature, MM = Member's Mark, EQ = Equate, MS = Mainstays,")
        appendLine("UP = up&up, GG = Good & Gather, SN = Simply Nature, FF = Friendly Farms, HF = Happy Farms, SS = Specially Selected.")
        appendLine("Wine, beer and spirits are ALCOHOL. Cookies, chips and candy are SNACKS. Bag fees, deposits and coupons are FEE.")
        appendLine()
        appendLine("Examples:")
        appendLine("WHL WHT BRD 20OZ -> {\"name\":\"Whole Wheat Bread 20 oz\",\"brand\":\"\",\"category\":\"BAKERY\",\"storage\":\"PANTRY\"}")
        appendLine("GV FRZN PEAS 12OZ -> {\"name\":\"Frozen Peas 12 oz\",\"brand\":\"Great Value\",\"category\":\"FROZEN\",\"storage\":\"FREEZER\"}")
        appendLine("GRND TRKY 93/7 -> {\"name\":\"Ground Turkey 93/7\",\"brand\":\"\",\"category\":\"POULTRY\",\"storage\":\"FRIDGE\"}")
        appendLine("DAWN DSH SOAP -> {\"name\":\"Dish Soap\",\"brand\":\"Dawn\",\"category\":\"CLEANING\",\"storage\":\"NONE\"}")
        appendLine("DW 2X4X8 STUD -> {\"name\":\"2x4x8 Lumber Stud\",\"brand\":\"\",\"category\":\"TOOLS\",\"storage\":\"NONE\"}")
        appendLine()
        appendLine("Reply with ONLY a JSON array, one object per line in the same order, each with an \"i\" field for the line number:")
        appendLine("""[{"i":1,"name":"...","brand":"...","category":"...","storage":"..."}]""")
        appendLine()
        appendLine("Lines:")
        raws.forEachIndexed { i, r -> appendLine("${i + 1}. $r") }
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parseClassify(reply: String, expected: Int): List<AiItem?> {
        val start = reply.indexOf('[')
        val end = reply.lastIndexOf(']')
        if (start < 0 || end <= start) return emptyList()
        val arr = runCatching { json.parseToJsonElement(reply.substring(start, end + 1)) as JsonArray }.getOrNull()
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
                )
            }
        }
        return result.toList()
    }
}
