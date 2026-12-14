package com.l0gic0l.larder.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ResolveTest {
    private fun ai(name: String?, brand: String?, cat: String?, st: String?) = AiPrompts.AiItem(name, brand, cat, st)

    @Test fun rulesCategoryWinsWhenRulesKnow() {
        val rules = Resolve.fromRules("RSST POT 5LB")
        val m = Resolve.mergeAi(rules, ai("Pot 5lb", "", "KITCHENWARE", "PANTRY"), "RSST POT 5LB")
        assertEquals(Category.PRODUCE, m.category)
    }

    @Test fun aiCategoryFillsGap() {
        val rules = Resolve.fromRules("TIDE PODS 42CT")
        assertEquals(Category.OTHER, rules.category)
        val m = Resolve.mergeAi(rules, ai("Tide Pods 42ct", "Tide", "CLEANING", "NONE"), "TIDE PODS 42CT")
        assertEquals(Category.CLEANING, m.category)
        assertEquals(Storage.NONE, m.storage)
        assertEquals("Tide", m.brand)
    }

    @Test fun echoedNameFallsBackToRulesExpansion() {
        val rules = Resolve.fromRules("CHKN BRST BNLS")
        val m = Resolve.mergeAi(rules, ai("CHKN BRST BNLS", "None", "MEAT", "FRIDGE"), "CHKN BRST BNLS")
        assertEquals("Chicken Breast Boneless", m.name)
        assertEquals("", m.brand)
        assertEquals(Category.POULTRY, m.category)
    }

    @Test fun aiFreezerHintIsKept() {
        val rules = Resolve.fromRules("BANQ CHKN NUGG")
        val m = Resolve.mergeAi(rules, ai("Chicken Nuggets", "Banquet", "POULTRY", "FREEZER"), "BANQ CHKN NUGG")
        assertEquals(Storage.FREEZER, m.storage)
        assertEquals("Banquet", m.brand)
    }

    @Test fun tortillaChipsAreSnacks() {
        assertEquals(Category.SNACKS, Resolve.fromRules("CLAN TORT CHIP").category)
    }
}

class ResolveGuardsTest {
    private fun ai(name: String?, brand: String?, cat: String?, st: String?) = AiPrompts.AiItem(name, brand, cat, st)

    @Test fun inventedStoreBrandIsRejected() {
        val raw = "GRK 2-1/2 SCRW 1LB"
        val m = Resolve.mergeAi(Resolve.fromRules(raw), ai("Great Value Screws 2-1/2 Inch 1 Pound", "Great Value", "TOOLS", "NONE"), raw)
        assertEquals("", m.brand)
        assertEquals("Screws 2-1/2 Inch 1 Pound", m.name)
        assertEquals(Category.TOOLS, m.category)
    }

    @Test fun trustedDictionaryNameBeatsGarbledAiName() {
        val raw = "RSST POT 5LB"
        val m = Resolve.mergeAi(Resolve.fromRules(raw), ai("Ross Pot 5 lb", "Ross", "PRODUCE", "PANTRY"), raw)
        assertEquals("Russet Potatoes 5lb", m.name)
    }

    @Test fun wrongBrandStrippedFromName() {
        val raw = "BANQ CHKN NUGG"
        val m = Resolve.mergeAi(Resolve.fromRules(raw), ai("Happy Farms Chicken Nuggets", "Banquet", "POULTRY", "FRIDGE"), raw)
        assertEquals("Banquet", m.brand)
        assertEquals(Category.FROZEN, m.category)
        assertEquals(Storage.FREEZER, m.storage)
    }

    @Test fun hummusGoesInTheFridge() {
        assertEquals(Storage.FRIDGE, Resolve.fromRules("SN ORG HUMMUS").storage)
    }
}

class ResolveFormattingTest {
    @Test fun keepsDecimalsAndAcronyms() {
        assertEquals("Toothpaste 4.1oz", Resolve.fromRules("CRST TPST 4.1OZ").name)
        assertEquals("LED A19 60w 4pk", Resolve.fromRules("LED A19 60W 4PK").name)
    }

    @Test fun brandMustBeOnTheLine() {
        val raw = "RSST POT 5LB"
        val m = Resolve.mergeAi(Resolve.fromRules(raw), AiPrompts.AiItem("Russet Potatoes", "Ross", "PRODUCE", "PANTRY"), raw)
        assertEquals("", m.brand)
        val raw2 = "TIDE PODS 42CT"
        assertEquals("Tide", Resolve.mergeAi(Resolve.fromRules(raw2), AiPrompts.AiItem("Tide Pods", "Tide", "CLEANING", "NONE"), raw2).brand)
    }
}
