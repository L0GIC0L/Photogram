package com.l0gic0l.larder.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/** Same cases the catalogue builder was checked with. */
class OffCategoriesTest {
    private fun cat(name: String, vararg tags: String) = OffCategories.categorize(tags.map { "en:$it" }, name)

    @Test fun headNounAndOverrides() {
        assertEquals(Category.CANNED, cat("Chicken noodle soup", "meals", "soups", "chicken-soups"))
        assertEquals(Category.CANNED, cat("Chunk light tuna", "seafood", "fishes", "tunas", "canned-tunas"))
        assertEquals(Category.SNACKS, cat("Butter cookies", "snacks", "biscuits", "butter-cookies"))
        assertEquals(Category.DAIRY, cat("Chocolate milk", "dairies", "milks", "chocolate-milks"))
        assertEquals(Category.CONDIMENTS, cat("Creamy peanut butter", "spreads", "nut-butters", "peanut-butters"))
        assertEquals(Category.MEAT, cat("Ribeye", "meats", "beef", "beef-steaks"))
        assertEquals(Category.FRUIT, cat("Watermelon", "plant-based-foods", "fruits", "watermelons"))
        assertEquals(Category.ALCOHOL, cat("Merlot", "beverages", "alcoholic-beverages", "wines"))
        assertEquals(Category.BEVERAGES, cat("Spring water", "beverages", "non-alcoholic-beverages", "waters"))
        assertEquals(Category.FROZEN, cat("Chicken nuggets", "frozen-foods", "meats", "chicken-nuggets"))
        assertEquals(Category.DAIRY, cat("Great Value Whole Milk"))
        assertEquals(Category.POULTRY, cat("Boneless skinless chicken leg meat"))
        assertEquals(Category.MEAT, cat("Beef sliced in oyster sauce"))
        assertEquals(Category.CONDIMENTS, cat("Nutella", "breakfasts", "spreads", "sweet-spreads", "chocolate-spreads", "hazelnut-spreads"))
        assertEquals(null, cat("Organic Thin Crisps - Original"))
    }
}
