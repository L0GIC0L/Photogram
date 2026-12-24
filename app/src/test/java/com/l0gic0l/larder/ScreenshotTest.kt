package com.l0gic0l.larder

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.l0gic0l.larder.data.DraftItem
import com.l0gic0l.larder.data.ItemEntity
import com.l0gic0l.larder.data.MatchSource
import com.l0gic0l.larder.data.ReceiptEntity
import com.l0gic0l.larder.data.ShoppingEntity
import com.l0gic0l.larder.domain.Category
import com.l0gic0l.larder.domain.ItemStatus
import com.l0gic0l.larder.domain.Storage
import com.l0gic0l.larder.ui.LarderRoot
import com.l0gic0l.larder.ui.MainViewModel
import com.l0gic0l.larder.ui.ScanState
import com.l0gic0l.larder.ui.ScanViewModel
import com.l0gic0l.larder.ui.scan.ReviewScreen
import com.l0gic0l.larder.ui.theme.LarderTheme
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.test.performScrollToNode
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.provideContent
import com.l0gic0l.larder.data.UiPrefs
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * Renders the real app (real database, real view models) at both Pixel Fold screen sizes.
 * Doubles as a crash smoke test: any exception while composing fails the build.
 * Images land in app/build/outputs/roborazzi.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class ScreensBase {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    protected val app: LarderApp get() = ApplicationProvider.getApplicationContext()
    abstract val prefix: String

    @Before fun seed() = runBlocking {
        val c = app.container
        c.settings.setOnboarded()
        c.settings.changeLook { UiPrefs(dynamicColor = false) }
        c.settings.setMonthlyBudget(300)
        val repo = c.repo
        if (repo.items.everything().isNotEmpty()) return@runBlocking
        val today = LocalDate.now()
        val r1 = repo.receipts.insert(ReceiptEntity(store = "Aldi", date = today.minusDays(3), subtotal = 41.20, tax = 0.62, total = 41.82))
        val r2 = repo.receipts.insert(ReceiptEntity(store = "Home Depot", date = today.minusDays(12), total = 187.44))
        repo.receipts.insert(ReceiptEntity(store = "Walmart", date = today.minusDays(40), total = 96.10))
        fun food(name: String, brand: String, cat: Category, st: Storage, days: Long, price: Double, raw: String, estimated: Boolean = true) = ItemEntity(
            receiptId = r1, name = name, brand = brand, rawName = raw, category = cat, storage = st, price = price, store = "Aldi",
            purchaseDate = today.minusDays(3), expiryDate = today.plusDays(days), expiryEstimated = estimated, source = MatchSource.CATALOG,
        )
        repo.items.insertAll(listOf(
            food("Organic Hummus", "Simply Nature", Category.DELI, Storage.FRIDGE, -1, 3.49, "SN ORG HUMMUS"),
            food("Whole Milk 1 gal", "Friendly Farms", Category.DAIRY, Storage.FRIDGE, 1, 2.89, "FF WHL MILK 1G"),
            food("Bananas", "", Category.FRUIT, Storage.PANTRY, 3, 0.50, "BANANAS"),
            food("Boneless Chicken Breast", "Kirkwood", Category.POULTRY, Storage.FRIDGE, 2, 9.87, "CHKN BRST BNLS"),
            food("Shredded Mozzarella", "Happy Farms", Category.CHEESE, Storage.FRIDGE, 21, 2.79, "HF SHRD MOZZ", estimated = false),
            food("Brioche Buns", "L'oven Fresh", Category.BAKERY, Storage.PANTRY, 6, 3.29, "LOF BRIOCHE BUNS"),
            food("Frozen Peas", "Season's Choice", Category.FROZEN, Storage.FREEZER, 230, 1.15, "SC PEAS"),
            food("Basmati Rice 2 lb", "Earthly Grains", Category.GRAINS, Storage.PANTRY, 520, 3.99, "EG BASMATI"),
            food("Salmon Fillet", "Specially Selected", Category.SEAFOOD, Storage.FREEZER, 170, 8.99, "SS SALMON FLT"),
        ))
        repo.items.insertAll(listOf(
            ItemEntity(receiptId = r2, name = "18V Cordless Drill", brand = "Ryobi", category = Category.TOOLS, storage = Storage.NONE, price = 99.00,
                store = "Home Depot", purchaseDate = today.minusDays(12), returnBy = today.plusDays(78), warrantyUntil = today.plusDays(353),
                location = "Garage shelf", rawName = "RYOBI 18V DRILL", source = MatchSource.AI),
            ItemEntity(receiptId = r2, name = "LED A19 60W 4pk", category = Category.ELECTRONICS, storage = Storage.NONE, price = 9.97,
                store = "Home Depot", purchaseDate = today.minusDays(12), returnBy = today.plusDays(18), rawName = "LED A19 60W 4PK", source = MatchSource.RULES),
            ItemEntity(receiptId = r2, name = "Trash Bags 50ct", brand = "HDX", category = Category.PAPER, storage = Storage.NONE, price = 12.98,
                store = "Home Depot", purchaseDate = today.minusDays(12), source = MatchSource.AI),
            ItemEntity(name = "Pods 42ct", brand = "Tide", category = Category.CLEANING, storage = Storage.NONE, price = 13.97,
                store = "Walmart", purchaseDate = today.minusDays(40), source = MatchSource.AI),
            ItemEntity(name = "Greek Yogurt", category = Category.DAIRY, storage = Storage.FRIDGE, price = 4.49, store = "Walmart",
                purchaseDate = today.minusDays(40), status = ItemStatus.USED, statusDate = today.minusDays(5)),
            ItemEntity(name = "Spinach", category = Category.PRODUCE, storage = Storage.FRIDGE, price = 2.49, store = "Walmart",
                purchaseDate = today.minusDays(40), status = ItemStatus.WASTED, statusDate = today.minusDays(30)),
        ))
        // Earlier purchases, for price history and store comparisons.
        fun past(name: String, store: String, daysAgo: Long, price: Double, cat: Category, qty: Double = 1.0) = ItemEntity(
            name = name, category = cat, storage = Storage.FRIDGE, price = price, quantity = qty, store = store,
            purchaseDate = today.minusDays(daysAgo), status = ItemStatus.USED, statusDate = today.minusDays(daysAgo - 7),
        )
        repo.items.insertAll(listOf(
            past("Whole Milk 1 gal", "Walmart", 40, 3.18, Category.DAIRY),
            past("Whole Milk 1 gal", "Aldi", 24, 2.59, Category.DAIRY),
            past("Eggs 12ct", "Walmart", 33, 2.62, Category.EGGS),
            past("Eggs 12ct", "Aldi", 17, 2.12, Category.EGGS),
            past("Brioche Buns", "Aldi", 31, 2.99, Category.BAKERY),
        ))
        repo.shopping.insert(ShoppingEntity(name = "Eggs", category = Category.EGGS))
        repo.shopping.insert(ShoppingEntity(name = "Coffee", category = Category.COFFEE_TEA))
        repo.shopping.insert(ShoppingEntity(name = "Dish soap", category = Category.CLEANING, done = true))
    }

    private fun show() {
        val main = MainViewModel(app)
        val scan = ScanViewModel(app)
        compose.setContent {
            val s = main.settings.collectAsStateWithLifecycle().value ?: return@setContent
            LarderTheme(s.look) { LarderRoot(main, scan, s, mutableStateOf(emptyList())) }
        }
        compose.waitForIdle()
        Thread.sleep(400); compose.waitForIdle()
    }

    private fun shot(name: String) = compose.onRoot().captureRoboImage("build/outputs/roborazzi/$prefix-$name.png")
    private fun tap(text: String) { compose.onAllNodesWithText(text).onFirst().performClick(); compose.waitForIdle(); Thread.sleep(300); compose.waitForIdle() }

    @Test fun home() { show(); shot("0-home") }
    @Test fun cooked() {
        show(); tap("Cooked")
        // The dialog is a window of its own: capture the whole screen.
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/outputs/roborazzi/$prefix-0b-cooked.png")
    }
    @Test fun pantry() { show(); tap("Pantry"); shot("1-pantry"); tap("Boneless Chicken Breast"); shot("2-pantry-item") }
    @Test fun things() { show(); tap("Things"); shot("3-things"); tap("18V Cordless Drill"); shot("4-things-item") }
    @Test fun receipts() { show(); tap("Receipts"); shot("5-receipts"); tap("Aldi"); shot("6-receipt-detail") }
    @Test fun listAndInsights() {
        show(); tap("List"); shot("7-list"); tap("Insights"); shot("8-insights")
        compose.onNodeWithText("Price changes · last 2 months").performScrollTo(); compose.waitForIdle()
        shot("8b-insights-prices")
    }
    @Test fun priceHistory() {
        show(); tap("Whole Milk 1 gal")
        compose.onNodeWithText("Cheapest lately", substring = true).performScrollTo(); compose.waitForIdle()
        shot("10-price-history")
    }
    @Test fun settings() {
        show(); compose.onAllNodesWithContentDescriptionFirst("Settings"); shot("9-settings")
        for ((i, page) in listOf("Look", "Motion", "On-device AI", "Home and lists", "Reminders", "Backups and data").withIndex()) {
            tap(page); shot("9${'a' + i}-settings-${page.substringBefore(' ').lowercase()}")
            compose.onAllNodesWithContentDescriptionFirst("Back")
        }
    }

    @Test fun review() {
        val scan = ScanViewModel(app)
        val d = LocalDate.now()
        fun draft(k: Long, raw: String, name: String, brand: String, cat: Category, st: Storage, price: Double, src: MatchSource, include: Boolean = true) = DraftItem(
            key = k, raw = raw, name = name, brand = brand, category = cat, storage = st, quantity = 1.0, price = price,
            expiry = com.l0gic0l.larder.data.estimateExpiry(cat, st, d), returnBy = cat.returnDays?.let { d.plusDays(it.toLong()) },
            warrantyUntil = null, source = src, include = include,
        )
        scan.showForPreview(ScanState(
            store = "Walmart", date = d, total = 37.47, tax = 1.02, jobId = "w",
            duplicateOf = "Walmart · ${d.format(java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy"))} · $37.47, already saved",
            rows = listOf("WALMART", "GV WHL MLK 1G 3.48 N", "TIDE PODS 42CT 13.97 X", "TOTAL 37.47"),
            drafts = listOf(
                draft(1, "GV WHL MLK 1G", "Whole Milk 1 gal", "Great Value", Category.DAIRY, Storage.FRIDGE, 3.48, MatchSource.RULES),
                draft(2, "GV EGGS LG 18CT", "Eggs Large 18ct", "Great Value", Category.EGGS, Storage.FRIDGE, 3.12, MatchSource.RULES),
                draft(3, "BANQ CHKN NUGG", "Chicken Nuggets", "Banquet", Category.FROZEN, Storage.FREEZER, 4.98, MatchSource.AI),
                draft(4, "TIDE PODS 42CT", "Pods 42 Count", "Tide", Category.CLEANING, Storage.NONE, 13.97, MatchSource.AI),
                draft(5, "HDMI CBL 6FT", "HDMI Cable 6 ft", "", Category.ELECTRONICS, Storage.NONE, 7.88, MatchSource.AI),
                draft(6, "BAG FEE", "Bag Fee", "", Category.FEE, Storage.NONE, 0.10, MatchSource.RULES, include = false),
            ),
        ))
        compose.setContent { LarderTheme(UiPrefs(dynamicColor = false)) { ReviewScreen(scan, onClose = {}, onSaved = {}, onScanAnother = {}) } }
        compose.waitForIdle()
        shot("0-review")
        compose.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction()).onFirst().performScrollToNode(androidx.compose.ui.test.hasText("Show transcript"))
        compose.onAllNodesWithText("Show transcript").onFirst().performClick()
        compose.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction()).onFirst().performScrollToNode(androidx.compose.ui.test.hasText("Scanned text", substring = true))
        compose.waitForIdle()
        shot("0-review-transcript")
    }

    @Test fun readingAndQueue() {
        val scan = ScanViewModel(app)
        scan.showForPreview(ScanState(jobId = "x", busy = true, step = "Asking the on-device AI", aiProgress = 3 to 10, ahead = 1, store = "Aldi"))
        val now = System.currentTimeMillis()
        val jobs = listOf(
            com.l0gic0l.larder.data.ScanJob("a", now - 120_000, emptyList(), com.l0gic0l.larder.data.ScanJob.Status.READY, store = "Aldi",
                drafts = List(28) { DraftItem(it.toLong(), "", "x", "", Category.OTHER, Storage.NONE, 1.0, 1.0, null, null, null, MatchSource.RULES) }),
            com.l0gic0l.larder.data.ScanJob("b", now - 60_000, emptyList(), com.l0gic0l.larder.data.ScanJob.Status.WORKING, store = "Walmart", aiDone = 3, aiTotal = 10),
            com.l0gic0l.larder.data.ScanJob("c", now, emptyList(), com.l0gic0l.larder.data.ScanJob.Status.QUEUED),
        )
        compose.setContent {
            LarderTheme(UiPrefs(dynamicColor = false)) {
                androidx.compose.foundation.layout.Column {
                    com.l0gic0l.larder.ui.scan.QueueBar(jobs) {}
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.weight(1f)) {
                        ReviewScreen(scan, onClose = {}, onSaved = {}, onScanAnother = {})
                    }
                }
            }
        }
        compose.waitForIdle()
        shot("0-reading-queue")
    }

    private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.onAllNodesWithContentDescriptionFirst(desc: String) {
        onAllNodes(androidx.compose.ui.test.hasContentDescription(desc)).onFirst().performClick()
        waitForIdle(); Thread.sleep(300); waitForIdle()
    }
}

/** Pixel Fold outer screen: 1080 × 2092 px at 420 dpi. */
@Config(qualifiers = "w411dp-h797dp-port-420dpi")
class FoldedScreens : ScreensBase() { override val prefix = "folded" }

/** The same in the dark theme. */
@Config(qualifiers = "w411dp-h797dp-port-night-420dpi")
class DarkScreens : ScreensBase() { override val prefix = "dark" }

/** Pixel Fold inner screen, landscape: 2208 × 1840 px at 420 dpi. */
@Config(qualifiers = "w841dp-h701dp-land-420dpi")
class UnfoldedScreens : ScreensBase() { override val prefix = "unfolded" }

/**
 * The home-screen widget, drawn the way a launcher draws it (Glance's RemoteViews applied to real views),
 * at a few common sizes and in light and dark.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h797dp-port-420dpi")
class WidgetScreens {
    private val context: android.content.Context get() = ApplicationProvider.getApplicationContext()

    private fun widget(overview: com.l0gic0l.larder.data.Overview, today: LocalDate, empty: Boolean = false) =
        object : androidx.glance.appwidget.GlanceAppWidget() {
            override suspend fun provideGlance(context: android.content.Context, id: androidx.glance.GlanceId) = provideContent {
                androidx.glance.GlanceTheme { com.l0gic0l.larder.widget.WidgetContent(overview, today, empty) }
            }
        }

    private fun draw(w: androidx.glance.appwidget.GlanceAppWidget, name: String, width: Int, height: Int) = runBlocking {
        val size = androidx.compose.ui.unit.DpSize(androidx.compose.ui.unit.Dp(width.toFloat()), androidx.compose.ui.unit.Dp(height.toFloat()))
        val views = w.compose(context, size = size)
        val density = context.resources.displayMetrics.density
        val px = (width * density).toInt() to (height * density).toInt()
        val frame = android.widget.FrameLayout(context).apply { setBackgroundColor(0xFF5B6B7A.toInt()) }
        frame.addView(views.apply(context, frame), android.widget.FrameLayout.LayoutParams(px.first, px.second))
        val spec = { v: Int -> android.view.View.MeasureSpec.makeMeasureSpec(v, android.view.View.MeasureSpec.EXACTLY) }
        frame.measure(spec(px.first), spec(px.second))
        frame.layout(0, 0, px.first, px.second)
        val bitmap = android.graphics.Bitmap.createBitmap(px.first, px.second, android.graphics.Bitmap.Config.ARGB_8888)
        frame.draw(android.graphics.Canvas(bitmap))
        bitmap.captureRoboImage("build/outputs/roborazzi/widget-$name.png")
    }

    private val today = LocalDate.now()
    private fun food(id: Long, name: String, cat: Category, days: Long, estimated: Boolean = true) = ItemEntity(
        id = id, name = name, category = cat, storage = Storage.FRIDGE, purchaseDate = today, expiryDate = today.plusDays(days), expiryEstimated = estimated,
    )
    private val stock = listOf(
        food(1, "Whole Milk 1 gal", Category.DAIRY, 0),
        food(2, "Boneless Chicken Breast", Category.POULTRY, 2),
        food(3, "Bananas", Category.FRUIT, 3, estimated = false),
        food(4, "Organic Hummus", Category.DELI, -1),
        food(5, "Basmati Rice 2 lb", Category.GRAINS, 500),
        food(6, "Shredded Mozzarella", Category.CHEESE, 21, estimated = false),
    )

    @Test fun sizes() {
        val w = widget(com.l0gic0l.larder.data.Overview.of(stock, today), today)
        draw(w, "3x2", 300, 200)
        draw(w, "2x2", 190, 190)
        draw(w, "4x3", 390, 300)
        draw(w, "4x1", 390, 110)
    }

    @Test @Config(qualifiers = "w411dp-h797dp-port-night-420dpi") fun dark() {
        draw(widget(com.l0gic0l.larder.data.Overview.of(stock, today), today), "3x2-dark", 300, 200)
    }

    @Test fun empty() {
        draw(widget(com.l0gic0l.larder.data.Overview.of(emptyList(), today), today, empty = true), "empty", 300, 200)
    }
}
