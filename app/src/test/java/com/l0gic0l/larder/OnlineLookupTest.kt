package com.l0gic0l.larder

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.l0gic0l.larder.data.Enricher
import com.l0gic0l.larder.data.MatchSource
import com.l0gic0l.larder.data.OnlineLookup
import com.l0gic0l.larder.data.OnlineLookup.Entry
import com.l0gic0l.larder.domain.Category
import com.l0gic0l.larder.domain.ParsedLine
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class OnlineLookupTest {
    private val app = ApplicationProvider.getApplicationContext<LarderApp>()
    private val cacheFile get() = File(app.filesDir, "barcode_cache.json")

    @Before fun clean() { cacheFile.delete() }
    @After fun cleanUp() { cacheFile.delete() }

    @Test fun readsOpenFoodFactsAnswers() {
        val nutella = OnlineLookup.parse(
            """{"code":"3017620422003","product":{"brands":"Ferrero, Nutella","categories_tags":["en:breakfasts","en:spreads",""" +
                """"en:sweet-spreads","en:hazelnut-spreads"],"product_name":"Nutella","quantity":"400 g"},"status":1,"status_verbose":"product found"}""",
            at = 5,
        )
        assertEquals(Entry(true, "Nutella", "Ferrero", "CONDIMENTS", "400 g", 5), nutella)
        // The English name wins over the label's own language.
        val milk = OnlineLookup.parse(
            """{"product":{"product_name":"Lait demi-écrémé","product_name_en":"Semi-skimmed milk","brands":"Lactel","categories_tags":["en:dairies","en:milks"]},"status":1}""",
            at = 0,
        )
        assertEquals("Semi-skimmed milk", milk.name)
        assertEquals("DAIRY", milk.category)
        // Missing fields are fine; a product with no name or an unknown code is a miss.
        assertEquals(
            Entry(true, "Mystery item", "", "", "", 0),
            OnlineLookup.parse("""{"product":{"product_name":"Mystery item","brands":null,"categories_tags":null},"status":1}""", 0),
        )
        assertFalse(OnlineLookup.parse("""{"product":{"product_name":" "},"status":1}""", 0).found)
        assertFalse(OnlineLookup.parse("""{"code":"00000017","status":0,"status_verbose":"no code or invalid code"}""", 0).found)
    }

    @Test fun asksOnceAndRemembers(): Unit = runBlocking {
        var now = 1_000L
        val asked = mutableListOf<String>()
        val eggs = Entry(true, "Large White Eggs", "Great Value", "EGGS", "12 ct", 1)
        val first = OnlineLookup(app, { code -> asked += code; if (code == "0078742351865") eggs else Entry(false, at = now) }, { now })
        // Walmart prints UPCs without the check digit: the full code is the one asked about.
        val p = first.lookup("007874235186")!!
        assertEquals(listOf("0078742351865"), asked)
        assertEquals("Large White Eggs", p.name)
        assertEquals(Category.EGGS, p.category)
        first.lookup("007874235186")
        assertEquals(1, asked.size)

        // Answers outlive the app: a fresh start reads them from the phone, not the server.
        val later = OnlineLookup(app, { error("asked again: $it") }, { now })
        assertEquals("Great Value", later.lookup("0078742351865")!!.brand)

        // A miss is remembered for a month, then asked about again.
        assertNull(first.lookup("4006381333931"))
        assertNull(first.lookup("4006381333931"))
        assertEquals(2, asked.size)
        now += OnlineLookup.RETRY_MISS_MS + 1
        assertNull(first.lookup("4006381333931"))
        assertEquals(3, asked.size)
    }

    @Test fun failuresAreNotRemembered(): Unit = runBlocking {
        var calls = 0
        val offline = OnlineLookup(app, { calls++; null }, { 0L })
        assertNull(offline.lookup("4006381333931"))
        assertNull(offline.lookup("4006381333931"))
        assertEquals(2, calls)
        // Store item numbers aren't product barcodes and are never sent.
        assertNull(offline.lookup("123456"))
        assertEquals(2, calls)
        // A code read by the camera is asked about as it is, with no check-digit guessing.
        val asked = mutableListOf<String>()
        OnlineLookup(app, { asked += it; null }, { 0L }).lookup("078742351865", exact = true)
        assertEquals(listOf("078742351865"), asked)
    }

    @Test fun receiptBarcodesUseTheLookupOnlyWhenAllowed(): Unit = runBlocking {
        val c = app.container
        val code = "4006381333931"
        assertNull(c.catalog.byCode(code))
        val line = ParsedLine(raw = "SEA SALT CHIPS $code 3.48", name = "SEA SALT CHIPS", price = 3.48, code = code)
        val chips = Entry(true, "Kettle Cooked Sea Salt Potato Chips", "Cape Cod", "SNACKS", "8 oz", 0)
        val lookup = OnlineLookup(app, { if (it == code) chips else null }, { 0L })

        val allowed = Enricher(c.catalog, c.db.aliases(), c.llm) { lookup }
        val d = allowed.enrich("Walmart", listOf(line), LocalDate.of(2026, 12, 1)).single()
        assertEquals("Kettle Cooked Sea Salt Potato Chips", d.name)
        assertEquals("Cape Cod", d.brand)
        assertEquals(Category.SNACKS, d.category)
        assertEquals(MatchSource.BARCODE, d.source)

        val off = Enricher(c.catalog, c.db.aliases(), c.llm) { null }
        assertNotEquals(MatchSource.BARCODE, off.enrich("Walmart", listOf(line), LocalDate.of(2026, 12, 1)).single().source)
    }
}
