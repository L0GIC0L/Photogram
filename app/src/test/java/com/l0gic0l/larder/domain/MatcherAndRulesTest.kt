package com.l0gic0l.larder.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MatcherAndRulesTest {

    private val matcher = ProductMatcher(
        listOf(
            CatalogProduct("4099100057904", "Organic Hummus Classic", "Simply Nature", Category.CONDIMENTS, "10 oz"),
            CatalogProduct("4099100000001", "Whole Milk", "Friendly Farms", Category.DAIRY, "1 gal"),
            CatalogProduct("4099100000002", "Boneless Skinless Chicken Breast", "Kirkwood", Category.POULTRY, ""),
            CatalogProduct("4099100000003", "Shredded Mozzarella Cheese", "Happy Farms", Category.CHEESE, ""),
        )
    )

    @Test fun expandsAbbreviations() {
        assertEquals("organic hummus", Abbreviations.expand("ORG HUMMUS"))
        assertEquals("whole milk 1g", Abbreviations.expand("WHL MLK 1G"))
        assertEquals("paper towels", Abbreviations.expand("PPR TWLS"))
    }

    @Test fun matchesAldiAbbreviations() {
        assertEquals("Organic Hummus Classic", matcher.match("SN ORG HUMMUS")?.product?.name)
        assertEquals("Whole Milk", matcher.match("FF WHL MILK 1G")?.product?.name)
        assertEquals("Boneless Skinless Chicken Breast", matcher.match("CHKN BRST BNLS SKNLS")?.product?.name)
        assertEquals("Shredded Mozzarella Cheese", matcher.match("HF SHRD MOZZ")?.product?.name)
    }

    @Test fun rejectsUnrelatedLines() {
        assertNull(matcher.match("AA BATTERIES 8PK"))
        assertNull(matcher.match("BAG FEE"))
    }

    @Test fun barcodeLookupToleratesLeadingZeros() {
        assertNotNull(matcher.byBarcode("04099100057904"))
    }

    @Test fun rulesCategorize() {
        assertEquals(Category.DAIRY, CategoryRules.categorize(Abbreviations.expand("GV WHL MLK 1G")))
        assertEquals(Category.EGGS, CategoryRules.categorize(Abbreviations.expand("GV EGGS LG 18CT")))
        assertEquals(Category.PAPER, CategoryRules.categorize(Abbreviations.expand("BOUNTY PPR TWL 6PK")))
        assertEquals(Category.BAKERY, CategoryRules.categorize("hamburger buns"))
        assertEquals(Category.FEE, CategoryRules.categorize("bag fee"))
        assertEquals(Category.ELECTRONICS, CategoryRules.categorize(Abbreviations.expand("AA BATT 8PK")))
        assertEquals(Category.FRUIT, CategoryRules.categorize("bananas"))
    }

    @Test fun shelfLifeFallsBack() {
        assertEquals(7, Category.PRODUCE.shelfLifeDays(Storage.FRIDGE))
        assertEquals(365, Category.FROZEN.shelfLifeDays(Storage.FREEZER))
        assertEquals(null, Category.TOOLS.shelfLifeDays(Storage.NONE))
    }
}
