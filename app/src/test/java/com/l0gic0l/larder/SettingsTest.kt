package com.l0gic0l.larder

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.l0gic0l.larder.data.AccentColor
import com.l0gic0l.larder.data.AppSettings
import com.l0gic0l.larder.data.Corners
import com.l0gic0l.larder.data.PaletteStyle
import com.l0gic0l.larder.data.ThemeMode
import com.l0gic0l.larder.data.UiPrefs
import com.l0gic0l.larder.ui.MainViewModel
import com.l0gic0l.larder.ui.adaptive.Fold
import com.l0gic0l.larder.ui.adaptive.LocalFold
import com.l0gic0l.larder.ui.settings.LarderSettings
import com.l0gic0l.larder.ui.theme.LarderTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Settings with its real store. With -Proborazzi.test.record=true it leaves pictures in build/outputs/roborazzi. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h797dp-port-420dpi")
class SettingsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val app: LarderApp get() = ApplicationProvider.getApplicationContext()
    private val saved: AppSettings get() = runBlocking { app.container.settings.current() }

    /** A reset plans the daily reminder anew; nothing should actually run it. */
    @Before fun quietWork() { runCatching { WorkManager.initialize(app, Configuration.Builder().setExecutor { }.build()) } }

    // The settings outlive a test.
    @After fun tidy(): Unit = runBlocking { app.container.settings.reset() }

    private fun until(done: () -> Boolean) {
        compose.waitUntil(20_000) { shadowOf(android.os.Looper.getMainLooper()).idle(); done() }
        compose.waitForIdle()
    }

    private fun open(prefs: UiPrefs = LIGHT, fold: Fold = Fold(), page: String? = null) {
        runBlocking { app.container.settings.reset(); app.container.settings.changeLook { prefs } }
        val vm = MainViewModel(app)
        compose.setContent {
            val s by vm.settings.collectAsStateWithLifecycle()
            CompositionLocalProvider(LocalFold provides fold) { LarderTheme(s?.look ?: prefs) { Box { s?.let { LarderSettings(vm, it, page) {} } } } }
        }
        until { compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun tap(text: String) { compose.onAllNodesWithText(text).onFirst().performClick(); compose.waitForIdle() }
    private fun picture(name: String) = captureScreenRoboImage("build/outputs/roborazzi/settings-$name.png")

    @Test fun changesTheLookAndKeepsIt() {
        open(); tap("Look")
        compose.onNodeWithText("Dark").performScrollTo().performClick()
        until { saved.look.theme == ThemeMode.DARK }
        compose.onNodeWithText("Sharp").performScrollTo().performClick()
        until { saved.look.corners == Corners.SHARP }
        assertEquals(LIGHT.copy(theme = ThemeMode.DARK, corners = Corners.SHARP), saved.look)
    }

    @Test fun accentsWaitForDynamicColorToGoOff() {
        open(UiPrefs(theme = ThemeMode.LIGHT), page = "look")
        compose.onNodeWithContentDescription("Teal").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Dynamic color").performScrollTo().performClick()
        until { !saved.look.dynamicColor }
        compose.onNodeWithContentDescription("Teal").performScrollTo().performClick()
        until { saved.look.accent == AccentColor.TEAL }
    }

    @Test fun theSearchFindsASettingAndChangesIt() {
        open(); tap("Search settings")
        compose.onNode(hasSetTextAction()).performTextInput("unknown bar")
        compose.onNodeWithText("Look up unknown barcodes online").performClick()
        until { saved.onlineBarcodes }
        picture("search")
    }

    @Test fun resetAsksFirstAndKeepsTheBackupFolder() {
        open(ANOTHER)
        runBlocking { app.container.settings.setAutoList(true); app.container.settings.setBackupFolder("file:///backups") }
        tap("About and reset"); tap("Reset settings")
        assertTrue(saved.autoList)
        compose.onNodeWithText("Reset").performClick()
        until { saved.look == UiPrefs() }
        assertEquals(false, saved.autoList)
        assertEquals("file:///backups", saved.backupFolder)
        runBlocking { app.container.settings.setBackupFolder("") }
    }

    @Test fun backGoesFromAPageToTheList() {
        open(); tap("Motion")
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText("Search settings").assertIsDisplayed()
    }

    @Test fun anotherLook() { open(ANOTHER, page = "look"); picture("another") }

    @Test
    @Config(qualifiers = "w701dp-h841dp-xhdpi")
    fun keepsClearOfAHingeAcross() {
        // 841 dp at two pixels each, with a hinge of 20 pixels.
        val hinge = Rect(0f, 831f, 1402f, 851f)
        open(fold = Fold(tabletop = true, hinge = hinge), page = "look")
        val rows = compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().maxOf { it.boundsInWindow.top }
        assertTrue("$rows", rows >= hinge.bottom)
        picture("tabletop")
    }

    private companion object {
        val LIGHT = UiPrefs(theme = ThemeMode.LIGHT, dynamicColor = false)
        val ANOTHER = UiPrefs(theme = ThemeMode.DARK, dynamicColor = false, pureBlack = true, accent = AccentColor.RED, palette = PaletteStyle.PLAYFUL, corners = Corners.SHARP)
    }
}
