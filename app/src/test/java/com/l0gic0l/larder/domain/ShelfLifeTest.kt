package com.l0gic0l.larder.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShelfLifeTest {
    private fun fridge(name: String, c: Category) = ShelfLife.days(name, c, Storage.FRIDGE)

    @Test fun greekYogurtLastsWeeksNotDays() {
        // Bought Dec 6; the cup says Jan 17 (42 days). The estimate should land close.
        assertEquals(40, fridge("Protein Greek Yogurt 4 Pack", Category.DAIRY))
        assertEquals(12, fridge("Whole Milk 1 gal", Category.DAIRY))
        assertEquals(30, fridge("Organic Hummus", Category.DELI))
    }

    @Test fun produceGetsItsOwnLifeAndPlace() {
        assertEquals(6, fridge("Flat Leaf Spinach", Category.PRODUCE))
        assertEquals(21, fridge("Peeled Garlic", Category.PRODUCE))
        assertEquals(Storage.PANTRY, ShelfLife.preferredStorage("Yellow Onions", Category.PRODUCE))
        assertEquals(Storage.PANTRY, ShelfLife.preferredStorage("Russet Potatoes 5lb", Category.PRODUCE))
        assertNull(ShelfLife.preferredStorage("Peeled Garlic", Category.PRODUCE))
    }

    @Test fun wordsInOtherCategoriesDoNotBorrowProduceRules() {
        // Garlic bread is bread, frozen onion rings stay frozen, applesauce is shelf-stable.
        assertEquals(Category.BAKERY.shelfLifeDays(Storage.PANTRY), ShelfLife.days("Garlic Bread", Category.BAKERY, Storage.PANTRY))
        assertNull(ShelfLife.preferredStorage("Onion Rings", Category.FROZEN))
        assertEquals(Category.CANNED.shelfLifeDays(Storage.PANTRY), ShelfLife.days("Applesauce Cups", Category.CANNED, Storage.PANTRY))
        assertEquals(21, ShelfLife.days("Corn Tortillas", Category.BAKERY, Storage.PANTRY))
    }

    @Test fun cheeseAndFruitCategoriesUseTheTable() {
        assertEquals(21, ShelfLife.days("Fresh Mozzarella Ball", Category.CHEESE, Storage.FRIDGE))
        assertEquals(Storage.PANTRY, ShelfLife.preferredStorage("Avocados 4ct", Category.FRUIT))
        assertEquals(90, ShelfLife.days("Kimchi 14 oz", Category.DELI, Storage.FRIDGE))
        assertEquals(4, ShelfLife.days("Butter Croissants 6pk", Category.BAKERY, Storage.PANTRY))
        // Unknown fresh items have no entry: that is the cue to ask the AI.
        assertNull(ShelfLife.lookup("Dragon Fruit", Category.FRUIT))
    }
}
