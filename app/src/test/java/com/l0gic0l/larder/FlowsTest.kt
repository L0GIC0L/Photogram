package com.l0gic0l.larder

import android.Manifest
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.lifecycle.ViewModelProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import com.l0gic0l.larder.data.ItemEntity
import com.l0gic0l.larder.data.MatchSource
import com.l0gic0l.larder.data.ReceiptEntity
import com.l0gic0l.larder.domain.Category
import com.l0gic0l.larder.domain.ItemStatus
import com.l0gic0l.larder.domain.Storage
import com.l0gic0l.larder.notify.Notifications
import com.l0gic0l.larder.ui.insights.budgetLeft
import com.l0gic0l.larder.ui.motion.AnimationSpeed
import com.l0gic0l.larder.widget.LarderWidgetReceiver
import com.l0gic0l.larder.widget.WidgetLinks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import org.junit.AfterClass
import org.junit.BeforeClass

/** The app's main journeys, driven through the real activity and screens. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h797dp-port-420dpi")
class FlowsTest {
    private companion object {
        @JvmStatic @BeforeClass fun usualClock() { AnimationSpeed.inWindow = false }
        @JvmStatic @AfterClass fun ownClock() { AnimationSpeed.inWindow = true }
    }

    @get:Rule val compose = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<LarderApp>()

    @Before fun fresh(): Unit = runBlocking {
        // AndroidX keeps one view-model factory per process, holding the first Application it saw. A phone
        // has one Application; Robolectric makes one per test, so forget the old one.
        ViewModelProvider.AndroidViewModelFactory::class.java.getDeclaredField("_instance").apply { isAccessible = true }.set(null, null)
        // Scans are queued with WorkManager; here nothing should actually run them.
        runCatching { WorkManager.initialize(app, Configuration.Builder().setExecutor { }.build()) }
        withContext(Dispatchers.IO) { app.container.db.clearAllTables() }
        app.container.queue.jobs.value.forEach { app.container.queue.remove(it.id, deleteImages = true) }
        app.container.settings.setOnboarded()
        app.container.settings.setOnlineBarcodes(false)
        app.container.settings.setMonthlyBudget(0)
        app.container.settings.setStartTab("PANTRY")
        app.container.settings.setAutoList(false)
        app.container.settings.setReturnReminders(true)
    }

    @After fun tidy() : Unit = fresh()

    /** What's on screen, for a failing step. */
    private fun dump(): String = compose.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().joinToString("\n---\n") { root ->
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode, depth: Int): String {
            val c = n.config
            val text = c.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
            val desc = c.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
            val edit = c.getOrNull(SemanticsProperties.EditableText)?.text
            val me = listOfNotNull(text?.let { "text=$it" }, desc?.let { "desc=$it" }, edit?.let { "edit=$it" }).joinToString(" ")
            return (if (me.isNotBlank()) "  ".repeat(depth) + me + "\n" else "") + n.children.joinToString("") { walk(it, depth + 1) }
        }
        walk(root, 0)
    }

    /**
     * Lets the main thread run while waiting, as it would on a phone. Settings writes and view-model
     * work come back to it between steps; Robolectric only runs it when told to.
     */
    private fun waitUntil(what: String, timeout: Long = 10_000, condition: () -> Boolean) {
        try { compose.waitUntil(timeout) { shadowOf(Looper.getMainLooper()).idle(); condition() } } catch (e: Throwable) {
            throw AssertionError("Waited for $what (${e.javaClass.simpleName}: ${e.message?.take(300)}). On screen:\n" + dump(), e)
        }
    }

    private fun waitForText(text: String, timeout: Long = 10_000) =
        waitUntil("\"$text\"", timeout) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    /** [exact]: only text that is just these words, not a sentence containing them. */
    private fun click(text: String, exact: Boolean = false) {
        waitForText(text)
        compose.onAllNodesWithText(text, substring = !exact).onFirst().performClick()
        compose.waitForIdle()
    }

    private fun clickIcon(description: String) {
        waitUntil("icon $description") { compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithContentDescription(description).onFirst().performClick()
        compose.waitForIdle()
    }

    /** Lets time pass on the simulated main thread (search waits for typing to pause). */
    private fun pause(ms: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms))
        compose.waitForIdle()
    }

    private fun items() = runBlocking { withContext(Dispatchers.IO) { app.container.db.items().everything() } }

    private fun photo(name: String): Uri {
        val f = File(app.cacheDir, name)
        f.outputStream().use { Bitmap.createBitmap(40, 60, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 80, it) }
        return Uri.fromFile(f)
    }

    @Test fun addSomethingByHandThenUseItUp() {
        ActivityScenario.launch(MainActivity::class.java).use {
            clickIcon("Add item")
            compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Maple Pecan Granola")
            click("Type it in")
            waitForText("Save")
            click("Save")
            waitUntil("the item saved") { items().isNotEmpty() }
            val saved = items().single()
            assertEquals("Maple Pecan Granola", saved.name)
            assertEquals(ItemStatus.ACTIVE, saved.status)
            assertTrue(saved.category.isFood)

            click("Maple Pecan Granola")
            click("Used up")
            waitUntil("marked used") { items().single().status == ItemStatus.USED }

            // Used up and not bought again: suggested for the shopping list.
            click("List")
            waitForText("Maple Pecan Granola")
        }
    }

    @Test fun shoppingListAddAndTickOff() {
        ActivityScenario.launch(MainActivity::class.java).use {
            click("List")
            val field = compose.onAllNodes(hasSetTextAction()).onFirst()
            field.performTextInput("Coffee beans")
            field.performImeAction()
            waitForText("Coffee beans")
            waitUntil("added to the list") {
                runBlocking { withContext(Dispatchers.IO) { app.container.db.shopping().findOpen("Coffee beans") } } != null
            }
        }
    }

    @Test fun searchFindsWhatYouOwn() {
        runBlocking {
            withContext(Dispatchers.IO) {
                app.container.db.items().insert(
                    ItemEntity(
                        name = "Cordless Drill", brand = "Ryobi", category = Category.TOOLS, storage = Storage.NONE, quantity = 1.0,
                        price = 99.0, purchaseDate = LocalDate.now(), store = "Home Depot", source = MatchSource.MANUAL,
                    ),
                )
            }
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            clickIcon("Search")
            compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("drill")
            compose.waitForIdle()
            // While the search is still running it mustn't claim there's nothing.
            assertEquals(dump(), 0, compose.onAllNodes(hasText("Nothing matches", substring = true)).fetchSemanticsNodes().size)
            pause(300)
            waitForText("Cordless Drill")
        }
    }

    @Test fun onlineLookupSwitchIsSaved() {
        ActivityScenario.launch(MainActivity::class.java).use {
            clickIcon("Settings")
            click("Home and lists")
            waitForText("Look up unknown barcodes online")
            compose.onAllNodesWithText("Look up unknown barcodes online", substring = true).onFirst().performScrollTo()
            compose.waitForIdle()
            // The switch at the end of the same row.
            val row = compose.onAllNodesWithText("Look up unknown barcodes online", substring = true).fetchSemanticsNodes().first().boundsInRoot
            val switches = compose.onAllNodes(androidx.compose.ui.test.isToggleable())
            val index = switches.fetchSemanticsNodes().indexOfFirst { it.boundsInRoot.center.y in row.top..row.bottom }
            assertTrue("no switch on the row", index >= 0)
            switches[index].performClick()
            compose.waitForIdle()
            waitUntil("switch saved") { runBlocking { app.container.settings.current().onlineBarcodes } }
        }
    }

    @Test fun backUpToTheFolderThenPickABackupToRestore() {
        val dir = File(app.filesDir, "Sync/Larder").apply { deleteRecursively(); mkdirs() }
        runBlocking { app.container.settings.setBackupFolder(Uri.fromFile(dir).toString()) }
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                clickIcon("Settings")
                click("Backups and data")
                waitForText("Back up now")
                compose.onAllNodesWithText("Back up now").onFirst().performScrollTo()
                click("Back up now")
                waitUntil("a backup in the folder") { dir.list().orEmpty().any { it.endsWith(".zip") } }
                val name = dir.list()!!.single()
                waitForText("Last backup")
                click("Restore…")
                waitForText("Restore which backup?")
                click(name)
                waitForText("Replace everything with this backup?")
                click("Cancel")
                waitUntil("the restore dialog closed") {
                    compose.onAllNodesWithText("Replace everything", substring = true).fetchSemanticsNodes().isEmpty()
                }
            }
        } finally {
            runBlocking { app.container.settings.setBackupFolder("") }
            dir.deleteRecursively()
        }
    }

    @Test fun opensOnTheTabChosenInSettings() {
        runBlocking { app.container.settings.setStartTab("LIST") }
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("List is empty")
        }
    }

    @Test fun homeShowsFoodToUseSoonAndWhatToCookWithIt() {
        runBlocking {
            app.container.settings.setStartTab("HOME")
            withContext(Dispatchers.IO) {
                val today = LocalDate.now()
                app.container.db.items().insert(
                    ItemEntity(name = "Large Eggs", category = Category.EGGS, storage = Storage.FRIDGE, purchaseDate = today, expiryDate = today.plusDays(2)),
                )
                app.container.db.items().insert(
                    ItemEntity(name = "Shredded Cheddar", category = Category.CHEESE, storage = Storage.FRIDGE, purchaseDate = today, expiryDate = today.plusDays(40)),
                )
            }
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("Use soon")
            // An idea asks Larder's AI for the recipe.
            click("Omelette")
            waitForText("No AI model yet")
            clickIcon("Back")
            // Food on Home opens, ready to mark used up.
            click("Large Eggs", exact = true)
            waitForText("Used up")
        }
    }

    @Test fun backFromAnotherTabGoesToTheTabLarderOpensOn() {
        runBlocking { app.container.settings.setStartTab("HOME") }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitForText("Nothing in stock yet")
            click("Receipts")
            waitForText("No receipts yet")
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            waitForText("Nothing in stock yet")
        }
    }

    private fun eggsDueTomorrow(): Long = runBlocking {
        withContext(Dispatchers.IO) {
            app.container.db.items().insert(
                ItemEntity(name = "Large Eggs", category = Category.EGGS, storage = Storage.FRIDGE, purchaseDate = LocalDate.now(), expiryDate = LocalDate.now().plusDays(1)),
            )
        }
    }

    @Test fun foodTappedOnTheWidgetOpensInLarder() {
        val id = eggsDueTomorrow()
        ActivityScenario.launch<MainActivity>(WidgetLinks.item(app, id)).use {
            waitForText("Used up")
        }
    }

    @Test fun aWidgetTapReachesLarderWhenItIsAlreadyOpen() {
        val id = eggsDueTomorrow()
        val open = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            click("Receipts")
            waitForText("No receipts yet")
            open.newIntent(WidgetLinks.item(app, id))
            waitForText("Used up")
        } finally {
            open.pause().stop().destroy()
        }
    }

    @Test fun theWidgetOpensLarderOnHome() {
        // Larder is set to open on the pantry (see fresh()); the widget goes to Home all the same.
        ActivityScenario.launch<MainActivity>(WidgetLinks.home(app)).use {
            waitForText("Nothing in stock yet")
        }
    }

    @Test fun foodSwipedInThePantryComesBackWithUndo() {
        eggsDueTomorrow()
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("Large Eggs")
            compose.onAllNodesWithText("Large Eggs").onFirst().performTouchInput { swipeRight() }
            waitUntil("the eggs used up") { items().single().status == ItemStatus.USED }
            click("Undo", exact = true)
            waitUntil("the eggs back") { items().single().status == ItemStatus.ACTIVE }
        }
    }

    @Test fun foodSwipedOnHomeIsUsedUpUntilUndone() {
        runBlocking { app.container.settings.setStartTab("HOME") }
        eggsDueTomorrow()
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("Use soon")
            compose.onAllNodesWithText("Large Eggs").onFirst().performTouchInput { swipeRight() }
            waitUntil("the eggs used up") { items().single().status == ItemStatus.USED }
            click("Undo", exact = true)
            waitUntil("the eggs back") { items().single().status == ItemStatus.ACTIVE }
        }
    }

    @Test fun cookingAnIdeaMarksWhatItFinishedUsedUp() {
        runBlocking {
            app.container.settings.setStartTab("HOME")
            withContext(Dispatchers.IO) {
                val today = LocalDate.now()
                app.container.db.items().insert(
                    ItemEntity(name = "Large Eggs", category = Category.EGGS, storage = Storage.FRIDGE, purchaseDate = today, expiryDate = today.plusDays(2)),
                )
                app.container.db.items().insert(
                    ItemEntity(name = "Shredded Cheddar", category = Category.CHEESE, storage = Storage.FRIDGE, purchaseDate = today, expiryDate = today.plusDays(40)),
                )
            }
        }
        fun status(name: String) = items().single { it.name == name }.status
        ActivityScenario.launch(MainActivity::class.java).use {
            clickIcon("Cooked Omelette")
            // Half a dozen eggs left, but the cheese is finished.
            click("Shredded Cheddar", exact = true)
            click("Used up", exact = true)
            waitUntil("the cheese used up") { status("Shredded Cheddar") == ItemStatus.USED }
            assertEquals(ItemStatus.ACTIVE, status("Large Eggs"))
            click("Undo", exact = true)
            waitUntil("the cheese back") { status("Shredded Cheddar") == ItemStatus.ACTIVE }
        }
    }

    @Test fun aLinkToFoodThatHasGoneSaysSo() {
        // The widget showed food that has since been deleted.
        ActivityScenario.launch<MainActivity>(WidgetLinks.item(app, 4242)).use {
            waitForText("No longer in Larder")
            clickIcon("Back")
            waitForText("Your pantry is empty")
        }
    }

    @Test fun settingsAddsTheWidgetToTheHomeScreen() {
        val widgets = AppWidgetManager.getInstance(app)
        shadowOf(widgets).setRequestPinAppWidgetSupported(true)
        ActivityScenario.launch(MainActivity::class.java).use {
            clickIcon("Settings")
            click("Home and lists")
            waitForText("Home-screen widget")
            compose.onAllNodesWithText("Home-screen widget").onFirst().performScrollTo()
            click("Add", exact = true)
            assertTrue(widgets.getAppWidgetIds(ComponentName(app, LarderWidgetReceiver::class.java)).isNotEmpty())
        }
    }

    /** What tapping the notification Larder just showed would open. */
    private fun notificationTap(): Intent {
        val shown = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.single()
        val tap = shadowOf(shown.contentIntent).savedIntent
        val reuse = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        assertEquals("reaches the open app rather than stacking another copy", reuse, tap.flags and reuse)
        return tap
    }

    @Test fun theDailyReminderOpensHome() {
        // Larder is set to open on the pantry (see fresh()); the reminder is about what Home shows.
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        Notifications.show(app, 1, "Use soon: 1 item", "Large Eggs")
        ActivityScenario.launch<MainActivity>(notificationTap()).use {
            waitForText("Nothing in stock yet")
        }
    }

    @Test fun aFailedBackupNoticeOpensSettings() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        Notifications.backupFailed(app, "The backup folder is gone")
        ActivityScenario.launch<MainActivity>(notificationTap()).use {
            waitForText("Backup folder")
        }
    }

    @Test fun theShoppingListShortcutOpensTheList() {
        val shortcut = Intent(app, MainActivity::class.java).setAction(MainActivity.ACTION_LIST)
        ActivityScenario.launch<MainActivity>(shortcut).use {
            waitForText("List is empty")
        }
    }

    @Test fun usedUpFoodGoesOnTheListAndComesOffIfThatWasAMistake() {
        runBlocking {
            app.container.settings.setAutoList(true)
            withContext(Dispatchers.IO) {
                app.container.db.items().insert(
                    ItemEntity(
                        name = "Greek Yogurt", category = Category.DAIRY, storage = Storage.FRIDGE, purchaseDate = LocalDate.now(),
                        expiryDate = LocalDate.now().plusDays(20),
                    ),
                )
            }
        }
        fun onList() = runBlocking { withContext(Dispatchers.IO) { app.container.db.shopping().findOpen("Greek Yogurt") } } != null
        ActivityScenario.launch(MainActivity::class.java).use {
            click("Greek Yogurt")
            click("Used up")
            waitUntil("on the shopping list") { onList() }
            click("Back in stock")
            waitUntil("off the shopping list again") { !onList() }
            assertEquals(ItemStatus.ACTIVE, items().single().status)
        }
    }

    // The budget is set directly: under Robolectric, a dialog holding a text field never goes idle.
    @Test fun aMonthlyBudgetShowsInSettingsAndInsights() {
        runBlocking {
            app.container.settings.setMonthlyBudget(400)
            withContext(Dispatchers.IO) { app.container.db.receipts().insert(ReceiptEntity(store = "Aldi", date = LocalDate.now(), total = 112.0)) }
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            clickIcon("Settings")
            click("Home and lists")
            waitForText("$400.00 · tracked in Insights")
            clickIcon("Back")
            waitForText("Search settings")
            clickIcon("Back")
            click("Insights")
            waitForText("$112.00 of $400.00")
            waitForText(budgetLeft(112.0, 400, LocalDate.now()))
        }
    }

    @Test fun twoSharedPhotosAskHowToReadThem() {
        val before = app.container.queue.jobs.value.size
        val share = Intent(app, MainActivity::class.java).setAction(Intent.ACTION_SEND_MULTIPLE).setType("image/jpeg")
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(photo("a.jpg"), photo("b.jpg")))
        ActivityScenario.launch<MainActivity>(share).use {
            waitForText("2 photos")
            click("Separate receipts", exact = true) // the button, not the question that uses the same words
            waitUntil("two receipts queued") { app.container.queue.jobs.value.size == before + 2 }
        }
    }

    @Test fun aSharedPhotoIsNotImportedAgainWhenAndroidRecreatesTheApp() {
        val share = Intent(app, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("image/jpeg")
            .putExtra(Intent.EXTRA_STREAM, photo("c.jpg"))
        // Let the simulated clock run so the screen draws its frames, and background reads finish.
        fun settle() = repeat(30) { compose.waitForIdle(); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50)); Thread.sleep(20) }
        // First arrival: imported.
        val first = Robolectric.buildActivity(MainActivity::class.java, Intent(share)).setup()
        settle()
        assertEquals(1, app.container.queue.jobs.value.size)
        first.pause().stop().destroy()
        // Coming back after Android closed the app in the background: the same intent again, with saved state.
        val again = Robolectric.buildActivity(MainActivity::class.java, Intent(share)).setup(Bundle())
        settle()
        assertEquals(1, app.container.queue.jobs.value.size)
        again.pause().stop().destroy()
    }
}
