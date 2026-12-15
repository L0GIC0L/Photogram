package com.l0gic0l.larder.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PricesTest {
    private val today = LocalDate.of(2026, 12, 15)
    private var id = 0L
    private fun p(name: String, store: String, daysAgo: Long, price: Double, qty: Double = 1.0, cat: Category = Category.DAIRY) =
        Purchase(++id, name, "", store, today.minusDays(daysAgo), price, qty, cat)

    @Test fun keyIgnoresSizesAndPlurals() {
        assertEquals("whole milk", Prices.key("Whole Milk 1 gal"))
        assertEquals("banana", Prices.key("Bananas"))
        assertEquals("swiss cheese", Prices.key("Swiss Cheese"))
    }

    @Test fun historyIsNewestFirst() {
        val all = listOf(p("Whole Milk", "Aldi", 30, 2.79), p("Whole milk", "Walmart", 10, 3.18), p("Eggs", "Aldi", 5, 2.00))
        assertEquals(listOf("Walmart", "Aldi"), Prices.history(all, "WHOLE MILK").map { it.store })
    }

    @Test fun priceChangesAtTheSameStore() {
        val all = listOf(
            p("Whole Milk", "Aldi", 40, 2.79), p("Whole Milk", "Aldi", 3, 3.09),
            p("Butter", "Aldi", 40, 3.49), p("Butter", "Aldi", 3, 3.52), // under 5%: not news
            p("Eggs", "Walmart", 40, 4.12), p("Eggs", "Aldi", 3, 2.50),   // different stores: a comparison, not a change
        )
        val r = Prices.insights(all, today)
        assertEquals(listOf("Whole Milk"), r.changes.map { it.after.name })
        assertEquals(0.1075, r.changes.single().change, 0.001)
    }

    @Test fun cheapestStoreComparesLikeForLike() {
        val all = listOf(
            p("Bananas", "Walmart", 20, 1.25, 2.32, Category.FRUIT), // $0.54/lb
            p("Bananas", "Kroger", 10, 1.18, 2.0, Category.FRUIT),   // by count: not comparable with the others
            p("Bananas", "Aldi", 5, 0.92, 1.84, Category.FRUIT),     // $0.50/lb
            p("Eggs", "Walmart", 40, 4.12), p("Eggs", "Aldi", 3, 2.50),
        )
        val r = Prices.insights(all, today)
        val bananas = r.comparisons.single { it.cheapest.name == "Bananas" }
        assertEquals("Aldi", bananas.cheapest.store)
        assertEquals("Walmart", bananas.dearest.store)
        assertEquals(2, bananas.stores)
        assertEquals("Aldi", r.cheapestFor("eggs")?.cheapest?.store)
        assertNull(r.cheapestFor("paper towels"))
        assertTrue(r.comparisons.all { it.saving > 0 })
    }
}
