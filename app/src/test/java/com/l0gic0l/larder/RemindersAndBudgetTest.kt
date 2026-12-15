package com.l0gic0l.larder

import com.l0gic0l.larder.data.AppSettings
import com.l0gic0l.larder.data.ItemEntity
import com.l0gic0l.larder.domain.Category
import com.l0gic0l.larder.domain.Storage
import com.l0gic0l.larder.notify.ExpiryWorker
import com.l0gic0l.larder.ui.insights.budgetLeft
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class RemindersAndBudgetTest {
    private val today = LocalDate.of(2026, 12, 15)

    private fun food(name: String, expires: LocalDate) =
        ItemEntity(name = name, category = Category.DAIRY, storage = Storage.FRIDGE, purchaseDate = today.minusDays(5), expiryDate = expires)

    private val drill = ItemEntity(
        name = "Cordless Drill", category = Category.TOOLS, storage = Storage.NONE, purchaseDate = today.minusDays(27), returnBy = today.plusDays(3),
    )

    @Test fun foodAndReturnWindowsBothRemind() {
        val n = ExpiryWorker.notices(today, AppSettings(returnReminders = true), listOf(food("Milk", today.plusDays(1))), listOf(drill))
        assertEquals(listOf("Use soon: 1 item", "Return window closing"), n.map { it.title })
        assertEquals("Cordless Drill (by Dec 18)", n[1].text)
    }

    @Test fun returnRemindersCanBeSwitchedOff() {
        val n = ExpiryWorker.notices(today, AppSettings(returnReminders = false), listOf(food("Milk", today.plusDays(1))), listOf(drill))
        assertEquals(listOf("Use soon: 1 item"), n.map { it.title })
        assertEquals(emptyList<ExpiryWorker.Notice>(), ExpiryWorker.notices(today, AppSettings(returnReminders = false), emptyList(), listOf(drill)))
    }

    @Test fun outOfDateFoodSaysSo() {
        val one = ExpiryWorker.notices(today, AppSettings(), listOf(food("Milk", today.minusDays(1))), emptyList())
        assertEquals("1 item is out of date", one.single().title)
        val two = ExpiryWorker.notices(today, AppSettings(), listOf(food("Milk", today.minusDays(1)), food("Cream", today.minusDays(2))), emptyList())
        assertEquals("2 items are out of date", two.single().title)
        assertEquals("Milk, Cream", two.single().text)
        // Some out of date, some not yet: all of it is to use soon.
        val mixed = ExpiryWorker.notices(today, AppSettings(), listOf(food("Milk", today.minusDays(1)), food("Cream", today.plusDays(2))), emptyList())
        assertEquals("Use soon: 2 items", mixed.single().title)
    }

    @Test fun budgetLeftForTheMonth() {
        assertEquals("$88.00 left · 16 days to go", budgetLeft(312.0, 400, today))
        assertEquals("$300.00 left · 1 day to go", budgetLeft(100.0, 400, LocalDate.of(2026, 12, 30)))
        assertEquals("$300.00 left · last day", budgetLeft(100.0, 400, LocalDate.of(2026, 12, 31)))
        assertEquals("$12.50 over", budgetLeft(412.5, 400, today))
        assertEquals("$0.00 left · 16 days to go", budgetLeft(400.0, 400, today))
    }
}
