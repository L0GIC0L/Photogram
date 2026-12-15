package com.l0gic0l.larder.domain

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class OcrRepairTest {
    private val matcher by lazy {
        val rows = Json.parseToJsonElement(File("src/main/assets/catalog_aldi_us.json").readText()).jsonArray
        ProductMatcher(rows.map { r ->
            val a = r.jsonArray
            CatalogProduct(a[0].jsonPrimitive.content, a[1].jsonPrimitive.content, a[2].jsonPrimitive.content,
                Category.fromKey(a[3].jsonPrimitive.content), a.getOrNull(4)?.jsonPrimitive?.content ?: "")
        })
    }

    @Test fun rejoinsWordsSplitByOcr() {
        // Exactly as ML Kit read them off a real Aldi receipt.
        assertEquals("Inst White Rice", matcher.repairOcr("Inst Whi te Rice"))
        assertEquals("Yellow Onions", matcher.repairOcr("Yellow Oni ons"))
        assertEquals("Popz Fall Flavors", matcher.repairOcr("Popz Fal] Flavors"))
    }

    @Test fun leavesRealWordPairsAndCleanLinesAlone() {
        for (s in listOf("Mini Cucumbers", "Ice Cream", "Flat Leaf Spinach", "Protein Greek 4pk", "Org Squash/Potato", "93% Organic Beef", "Chckn Mpl 15ct"))
            assertEquals(s, matcher.repairOcr(s))
    }
}
