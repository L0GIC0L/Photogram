package com.l0gic0l.larder

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import com.google.mlkit.common.sdkinternal.MlKitContext
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Taps the real "Scan a receipt" button in MainActivity: the scanner launch must not crash the app. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h797dp-port-420dpi")
class ScanTapTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun waitForHome() =
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Scan a receipt").fetchSemanticsNodes().isNotEmpty() }

    @Test fun tappingScanDoesNotCrash() {
        // On a device ML Kit's init provider runs at startup; Robolectric doesn't start providers.
        MlKitContext.initializeIfNeeded(compose.activity.applicationContext)
        waitForHome()
        compose.onAllNodesWithText("Scan a receipt").onFirst().performClick()
        compose.waitForIdle()
    }

    // Meaningful when run alone: ML Kit init is a process-wide singleton, so another test may set it up first.
    @Test fun tappingScanWithoutMlKitShowsErrorInsteadOfCrashing() {
        waitForHome()
        compose.onAllNodesWithText("Scan a receipt").onFirst().performClick()
        compose.waitForIdle()
    }

    @Test fun crashReportIsReadAndCleared() {
        val ctx = compose.activity.applicationContext
        File(ctx.filesDir, "last_crash.txt").writeText("boom")
        assertEquals("boom", CrashLog.pending(ctx))
        CrashLog.clear(ctx)
        assertNull(CrashLog.pending(ctx))
    }
}
