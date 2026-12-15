package com.l0gic0l.larder.widget

import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.glance.appwidget.compose
import com.l0gic0l.larder.LarderApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.testing.unit.hasStartActivityClickAction
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasText
import androidx.glance.testing.unit.hasTextEqualTo
import androidx.test.core.app.ApplicationProvider
import com.l0gic0l.larder.MainActivity
import com.l0gic0l.larder.Shortcut
import com.l0gic0l.larder.data.ItemEntity
import com.l0gic0l.larder.data.Overview
import com.l0gic0l.larder.domain.Category
import com.l0gic0l.larder.domain.CookIdea
import com.l0gic0l.larder.domain.CookIdeas
import com.l0gic0l.larder.domain.Ingredient
import com.l0gic0l.larder.domain.Storage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** The home-screen widget: what it shows, and where each tap goes. */
@RunWith(RobolectricTestRunner::class)
class WidgetTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val today = LocalDate.of(2026, 12, 15)

    /** Food with its date printed on the pack, so no "~" before the days left. */
    private fun food(id: Long, name: String, category: Category, days: Long) = ItemEntity(
        id = id, name = name, category = category, storage = Storage.FRIDGE, purchaseDate = today,
        expiryDate = today.plusDays(days), expiryEstimated = false,
    )

    @Test fun showsFoodToUseSoonAndWhatToCookWithIt() = runGlanceAppWidgetUnitTest {
        setContext(context)
        val overview = Overview.of(listOf(food(1, "Large Eggs", Category.EGGS, 1), food(2, "Shredded Cheddar", Category.CHEESE, 40)), today)
        provideComposable { WidgetContent(overview, today, empty = false) }

        // Its own row (the idea below also lists it).
        onNode(hasTextEqualTo("Large Eggs")).assertExists()
        onNode(hasTextEqualTo("1 day")).assertExists()
        onNode(hasStartActivityClickAction(WidgetLinks.item(context, 1))).assertExists()
        val omelette = overview.ideas.first { it.name == "Omelette" }
        onNode(hasText("Omelette")).assertExists()
        onNode(hasStartActivityClickAction(WidgetLinks.cook(context, omelette))).assertExists()
        onNode(hasStartActivityClickAction(WidgetLinks.scan(context))).assertExists()
        onNode(hasStartActivityClickAction(WidgetLinks.home(context))).assertExists()
    }

    @Test fun nothingDueSoonSaysSoAndFoodPastItsDateIsCounted() = runGlanceAppWidgetUnitTest {
        setContext(context)
        val overview = Overview.of(listOf(food(1, "Whole Milk", Category.DAIRY, -2), food(2, "Shredded Cheddar", Category.CHEESE, 40)), today)
        provideComposable { WidgetContent(overview, today, empty = false) }

        onNode(hasText("Nothing due in the next 3 days")).assertExists()
        onNode(hasText("1 item past its date")).assertExists()
        onAllNodes(hasText("Whole Milk")).assertCountEquals(0)
    }

    @Test fun aSmallWidgetKeepsTheSoonestFood() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(DpSize(180.dp, 110.dp))
        val overview = Overview.of(
            listOf(food(1, "Large Eggs", Category.EGGS, 1), food(2, "Whole Milk", Category.DAIRY, 2), food(3, "Shredded Cheddar", Category.CHEESE, 40)),
            today,
        )
        provideComposable { WidgetContent(overview, today, empty = false) }

        onNode(hasText("Large Eggs")).assertExists()
        onAllNodes(hasText("Whole Milk")).assertCountEquals(0)
    }

    @Test fun aThreeByTwoWidgetShowsTwoFoodsAndAnIdea() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(DpSize(300.dp, 200.dp))
        val overview = Overview.of(
            listOf(
                food(1, "Whole Milk", Category.DAIRY, 0), food(2, "Chicken Breast", Category.POULTRY, 2), food(3, "Bananas", Category.FRUIT, 3),
                food(4, "Organic Hummus", Category.DELI, -1), food(5, "Basmati Rice", Category.GRAINS, 500),
            ),
            today,
        )
        provideComposable { WidgetContent(overview, today, empty = false) }

        onNode(hasTextEqualTo("Whole Milk")).assertExists()
        onNode(hasTextEqualTo("Chicken Breast")).assertExists()
        onAllNodes(hasTextEqualTo("Bananas")).assertCountEquals(0)
        onNode(hasTextEqualTo(overview.ideas.first().name)).assertExists()
    }

    @Test fun anEmptyLarderAsksForAReceipt() = runGlanceAppWidgetUnitTest {
        setContext(context)
        provideComposable { WidgetContent(Overview.of(emptyList(), today), today, empty = true) }

        onNode(hasText("Scan a receipt")).assertExists()
        onNode(hasStartActivityClickAction(WidgetLinks.scan(context))).assertExists()
    }

    @Test fun theWidgetDrawsWhatIsInTheLarder() = runBlocking {
        val app = context as LarderApp
        withContext(Dispatchers.IO) {
            app.container.db.clearAllTables()
            app.container.db.items().insert(food(0, "Large Eggs", Category.EGGS, 1).copy(purchaseDate = LocalDate.now(), expiryDate = LocalDate.now().plusDays(1)))
        }
        // As a launcher would: Glance's views for a 3×2 widget, put on screen.
        val views = LarderWidget().compose(context, size = DpSize(300.dp, 200.dp))
        val drawn = views.apply(context, FrameLayout(context))
        fun texts(v: View): List<String> = when (v) {
            is TextView -> listOf(v.text.toString())
            is ViewGroup -> (0 until v.childCount).flatMap { texts(v.getChildAt(it)) }
            else -> emptyList()
        }
        assertTrue(texts(drawn).toString(), "Large Eggs" in texts(drawn))
    }

    @Test fun eachTapSaysWhatToOpen() {
        val idea = CookIdea("Omelette", "🍳", listOf(Ingredient(1, "Large Eggs", Category.EGGS, today)))
        assertEquals(Shortcut(MainActivity.ACTION_ITEM, itemId = 42), Shortcut.from(WidgetLinks.item(context, 42)))
        assertEquals(Shortcut(MainActivity.ACTION_ASK, prompt = CookIdeas.recipePrompt(idea)), Shortcut.from(WidgetLinks.cook(context, idea)))
        assertEquals(Shortcut(MainActivity.ACTION_HOME), Shortcut.from(WidgetLinks.home(context)))
        assertEquals(Shortcut(MainActivity.ACTION_SCAN), Shortcut.from(WidgetLinks.scan(context)))
        assertNull(Shortcut.from(Intent(Intent.ACTION_MAIN)))
        assertNull(Shortcut.from(null))
        // Android treats links that differ only in extras as one: each food needs its own.
        assertFalse(WidgetLinks.item(context, 1).filterEquals(WidgetLinks.item(context, 2)))
    }

    @Test fun tapsReachTheOpenAppRatherThanStackingAnotherCopy() {
        val idea = CookIdea("Omelette", "🍳", emptyList())
        for (link in listOf(WidgetLinks.home(context), WidgetLinks.item(context, 1), WidgetLinks.cook(context, idea), WidgetLinks.scan(context))) {
            assertTrue(link.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP != 0)
            assertTrue(link.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP != 0)
        }
    }
}
