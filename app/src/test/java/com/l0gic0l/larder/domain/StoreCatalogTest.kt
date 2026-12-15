package com.l0gic0l.larder.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Matching abbreviated lines against the bundled store catalogues. */
class StoreCatalogTest {
    private fun load(name: String): ProductMatcher {
        val f = listOf(File("src/main/assets/$name"), File("app/src/main/assets/$name")).first { it.exists() }
        return ProductMatcher(Json.parseToJsonElement(f.readText()).jsonArray.map { r ->
            val a = r as JsonArray
            CatalogProduct(a[0].jsonPrimitive.content, a[1].jsonPrimitive.content, a[2].jsonPrimitive.content,
                Category.fromKey(a[3].jsonPrimitive.content), a.getOrNull(4)?.jsonPrimitive?.content ?: "")
        })
    }

    private val walmart = Stores.find("Walmart")!!
    private val target = Stores.find("Target")!!
    private val kroger = Stores.find("Kroger")!!

    @Test fun everyStoreCatalogueLoads() {
        Stores.all.mapNotNull { it.catalog }.distinct().forEach { assertTrue(it, load(it).size > 100) }
    }

    @Test fun houseBrandInitialsPickTheBrand() {
        val m = load(walmart.catalog!!)
        val milk = m.match("GV WHL MLK", 0.7, walmart)!!
        assertEquals("Great Value", milk.product.brand)
        assertEquals(Category.DAIRY, milk.product.category)
        // A line without GV isn't a Great Value product.
        val bananas = m.match("BANANAS", 0.7, walmart)
        assertTrue(bananas == null || !ProductMatcher.sameBrand(bananas.product.brand, "Great Value"))
        // At Target, GG is Good & Gather, never another Target brand.
        val t = load(target.catalog!!)
        listOf("GG WHOLE MILK", "GG GREEK YOGURT", "GG SHRD CHEDDAR").forEach { l ->
            t.match(l, 0.7, target)?.let { assertEquals(l, "Good & Gather", it.product.brand) }
        }
    }

    @Test fun aLooseMatchOnlyHints() {
        val k = load(kroger.catalog!!)
        val butter = k.match("KRO BUTTER", 0.7, kroger)
        assertNotNull(butter)
        // "Kroger Apple Butter" has words the line doesn't: the receipt's own words name the item.
        assertTrue(butter!!.product.name, butter.product.name.equals("Butter", true) || butter.coverage < 0.6)
    }
}
