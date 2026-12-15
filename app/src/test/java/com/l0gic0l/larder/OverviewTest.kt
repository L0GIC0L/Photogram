package com.l0gic0l.larder

import com.l0gic0l.larder.data.AppSettings
import com.l0gic0l.larder.data.BackupPrefs
import com.l0gic0l.larder.data.ItemEntity
import com.l0gic0l.larder.data.Overview
import com.l0gic0l.larder.domain.Category
import com.l0gic0l.larder.domain.Storage
import com.l0gic0l.larder.ui.Tab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class OverviewTest {
    private val today = LocalDate.of(2026, 12, 15)
    private var id = 0L
    private fun food(name: String, cat: Category, days: Long?) =
        ItemEntity(id = ++id, name = name, category = cat, storage = Storage.FRIDGE, purchaseDate = today.minusDays(3), expiryDate = days?.let { today.plusDays(it) })
    private fun thing(name: String, returnIn: Long?) =
        ItemEntity(id = ++id, name = name, category = Category.TOOLS, storage = Storage.NONE, purchaseDate = today.minusDays(20), returnBy = returnIn?.let { today.plusDays(it) })

    @Test fun useSoonIsFoodDueInTheNextThreeDaysSoonestFirst() {
        val o = Overview.of(
            listOf(
                food("Greek Yogurt", Category.DAIRY, 2), food("Whole Milk", Category.DAIRY, 0), food("Large Eggs", Category.EGGS, 5),
                food("Rice", Category.GRAINS, null), thing("Cordless Drill", 2),
            ),
            today,
        )
        assertEquals(listOf("Whole Milk", "Greek Yogurt"), o.useSoon.map { it.name })
    }

    @Test fun foodPastItsDateIsCountedNotListed() {
        val o = Overview.of(listOf(food("Sour Cream", Category.DAIRY, -1), food("Ham", Category.DELI, -9), food("Bread", Category.BAKERY, 1)), today)
        assertEquals(listOf("Bread"), o.useSoon.map { it.name })
        assertEquals(2, o.pastDate)
    }

    @Test fun returnWindowsClosingThisWeekSoonestFirst() {
        val o = Overview.of(listOf(thing("Lamp", 6), thing("Cordless Drill", 1), thing("Jacket", 12), thing("Kettle", -1), thing("Rug", null)), today)
        assertEquals(listOf("Cordless Drill", "Lamp"), o.returns.map { it.name })
    }

    @Test fun ideasUseTheFoodInStock() {
        val o = Overview.of(listOf(food("Large Eggs", Category.EGGS, 4), food("Shredded Cheddar", Category.CHEESE, 30), thing("Cordless Drill", 2)), today)
        val omelette = o.ideas.singleOrNull { it.name == "Omelette" }
        assertEquals(listOf("Large Eggs", "Shredded Cheddar"), omelette?.uses?.map { it.name })
    }

    @Test fun aFreshInstallOpensOnHome() {
        assertEquals(Tab.HOME.name, AppSettings().startTab)
        assertEquals(Tab.HOME.name, BackupPrefs().startTab)
        assertTrue(Tab.entries.first() == Tab.HOME)
    }
}
