package com.l0gic0l.larder

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.l0gic0l.larder.data.MatchSource
import com.l0gic0l.larder.data.aliasKey
import com.l0gic0l.larder.domain.ParsedLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** A date the user sets or scans from the package is remembered for that product next time. */
@RunWith(AndroidJUnit4::class)
class LearnedShelfLifeTest {
    private val app = ApplicationProvider.getApplicationContext<LarderApp>()
    private val c get() = app.container
    private val line = ParsedLine("GREEK YOGURT 4.29", "GREEK YOGURT", 4.29)
    private val bought = LocalDate.of(2026, 12, 6)
    private val printed = LocalDate.of(2027, 1, 17) // 42 days

    @Before @After fun clean(): Unit = runBlocking { withContext(Dispatchers.IO) { c.db.clearAllTables() } }

    private suspend fun <T> io(block: suspend () -> T) = withContext(Dispatchers.IO) { block() }

    @Test fun aDateSetWhileReviewingIsUsedNextTime(): Unit = runBlocking {
        val first = c.enricher.enrich("Aldi", listOf(line), bought).single()
        // The user reads the cup and sets its date before saving.
        val fixed = first.copy(expiry = printed, expiryManual = true, edited = true)
        io { c.repo.saveScan("Aldi", bought, null, null, null, emptyList(), "", listOf(fixed)) }
        val saved = io { c.db.items().everything().single() }
        assertFalse("a date from the package isn't an estimate", saved.expiryEstimated)
        assertEquals(printed, saved.expiryDate)

        val later = LocalDate.of(2027, 2, 1)
        val next = c.enricher.enrich("Aldi", listOf(line), later).single()
        assertEquals(MatchSource.LEARNED, next.source)
        assertEquals(later.plusDays(42), next.expiry)
        assertFalse("learned dates are still estimates for the new cup", next.expiryManual)
    }

    @Test fun correctingASavedItemTeachesIt(): Unit = runBlocking {
        val draft = c.enricher.enrich("Aldi", listOf(line), bought).single()
        io { c.repo.saveScan("Aldi", bought, null, null, null, emptyList(), "", listOf(draft)) }
        val item = io { c.db.items().everything().single() }
        io { c.repo.updateItem(item.copy(expiryDate = printed, expiryEstimated = false)) }
        assertEquals(42, io { c.db.aliases().get(aliasKey("GREEK YOGURT")) }?.shelfDays)
    }

    @Test fun scanningTheDateOnThePackageTeachesIt(): Unit = runBlocking {
        val draft = c.enricher.enrich("Aldi", listOf(line), bought).single()
        io { c.repo.saveScan("Aldi", bought, null, null, null, emptyList(), "", listOf(draft)) }
        val item = io { c.db.items().everything().single() }
        io { c.repo.setExpiry(item, printed) }
        assertEquals(42, io { c.db.aliases().get(aliasKey("GREEK YOGURT")) }?.shelfDays)
        assertFalse(io { c.db.items().everything().single() }.expiryEstimated)
    }

    @Test fun anOpenedItemsDateTeachesNothing(): Unit = runBlocking {
        val draft = c.enricher.enrich("Aldi", listOf(line), bought).single()
        io { c.repo.saveScan("Aldi", bought, null, null, null, emptyList(), "", listOf(draft)) }
        val item = io { c.db.items().everything().single() }
        // Opened on Dec 20 and good for a week after that: says nothing about the sealed cup.
        io { c.repo.updateItem(item.copy(openedDate = LocalDate.of(2026, 12, 20), expiryDate = LocalDate.of(2026, 12, 27), expiryEstimated = false)) }
        assertEquals(null, io { c.db.aliases().get(aliasKey("GREEK YOGURT")) }?.shelfDays)
    }

    @Test fun renamingKeepsWhatWasLearned(): Unit = runBlocking {
        val first = c.enricher.enrich("Aldi", listOf(line), bought).single()
        io { c.repo.saveScan("Aldi", bought, null, null, null, emptyList(), "", listOf(first.copy(expiry = printed, expiryManual = true, edited = true))) }
        // Next trip the user only fixes the name: the shelf life stays learned.
        val next = c.enricher.enrich("Aldi", listOf(line), bought.plusDays(30)).single()
        io { c.repo.saveScan("Aldi", bought.plusDays(30), null, null, null, emptyList(), "", listOf(next.copy(name = "Plain Greek Yogurt", edited = true))) }
        val a = io { c.db.aliases().get(aliasKey("GREEK YOGURT")) }!!
        assertEquals("Plain Greek Yogurt", a.name)
        assertEquals(42, a.shelfDays)
        assertTrue(io { c.db.items().everything() }.size == 2)
    }
}
