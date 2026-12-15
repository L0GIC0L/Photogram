package com.l0gic0l.larder

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.l0gic0l.larder.data.AliasEntity
import com.l0gic0l.larder.data.ItemEntity
import com.l0gic0l.larder.data.MatchSource
import com.l0gic0l.larder.domain.Category
import com.l0gic0l.larder.domain.Stores
import com.l0gic0l.larder.domain.Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** Catalogue names in capitals show in title case, in new scans and in what was saved before. */
@RunWith(AndroidJUnit4::class)
class TidyNamesTest {
    private val app = ApplicationProvider.getApplicationContext<LarderApp>()
    private val c get() = app.container

    @After fun tearDown(): Unit = runBlocking { withContext(Dispatchers.IO) { c.db.clearAllTables() } }

    @Test fun theCatalogueGivesTitleCase(): Unit = runBlocking {
        val names = c.catalog.matcher(Stores.find("Aldi"))!!.products.map { it.name }
        assertEquals(0, names.count { com.l0gic0l.larder.domain.NameCase.isShouting(it) })
    }

    @Test fun savedNamesAreTidiedOnceButTypedOnesStay(): Unit = runBlocking {
        // The app runs this once at start; let that finish first so the count below is ours.
        val ranAtStart = java.io.File(app.filesDir, "names_v1")
        withTimeout(20_000) { while (!ranAtStart.exists()) delay(50) }
        val day = LocalDate.of(2026, 12, 1)
        withContext(Dispatchers.IO) {
            c.db.items().insert(ItemEntity(name = "VITAMIN D WHOLE MILK", brand = "FRIENDLY FARMS", category = Category.DAIRY, storage = Storage.FRIDGE, purchaseDate = day, source = MatchSource.CATALOG))
            c.db.items().insert(ItemEntity(name = "MY SOUP", category = Category.CANNED, storage = Storage.PANTRY, purchaseDate = day, source = MatchSource.MANUAL))
            c.db.aliases().upsert(AliasEntity(key = "ff whl milk", name = "WHOLE MILK", brand = "", category = Category.DAIRY, storage = Storage.FRIDGE))
        }
        assertEquals(1, c.repo.tidyNames())
        val items = withContext(Dispatchers.IO) { c.db.items().everything() }.associate { it.source to (it.name to it.brand) }
        assertEquals("Vitamin D Whole Milk" to "Friendly Farms", items[MatchSource.CATALOG])
        assertEquals("MY SOUP" to "", items[MatchSource.MANUAL])
        assertEquals("Whole Milk", c.db.aliases().get("ff whl milk")!!.name)
        assertEquals(0, c.repo.tidyNames())
    }
}
