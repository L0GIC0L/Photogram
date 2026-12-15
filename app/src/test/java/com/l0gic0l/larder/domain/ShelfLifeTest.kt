package com.l0gic0l.larder.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShelfLifeTest {
    private fun fridge(name: String, c: Category) = ShelfLife.days(name, c, Storage.FRIDGE)

    /** Within the range US supermarket packages typically print, counted from the day they're bought. */
    private fun printed(name: String, c: Category, range: IntRange, storage: Storage = Storage.FRIDGE) {
        val d = ShelfLife.days(name, c, storage)
        assertTrue("$name: $d days, expected $range", d != null && d in range)
    }

    @Test fun greekYogurtLastsWeeksNotDays() {
        // Bought Dec 6; the cup says Jan 17 (42 days). The estimate should land close.
        printed("Protein Greek Yogurt 4 Pack", Category.DAIRY, 38..45)
        printed("Whole Milk 1 gal", Category.DAIRY, 12..17)
        printed("Organic Hummus", Category.DELI, 35..50)
    }

    @Test fun estimatesFollowThePrintedDateNotTheCautiousGuide() {
        printed("Organic Whole Milk Half Gallon", Category.DAIRY, 30..60)
        printed("Lactose Free 2% Milk", Category.DAIRY, 30..60)
        printed("Sour Cream 16 oz", Category.DAIRY, 24..35)
        printed("Small Curd Cottage Cheese", Category.DAIRY, 18..28)
        printed("Half & Half", Category.DAIRY, 28..45)
        printed("Original Cream Cheese", Category.CHEESE, 40..70)
        printed("Shredded Mozzarella", Category.CHEESE, 40..70)
        printed("Sharp Cheddar Block", Category.CHEESE, 55..120)
        printed("Salted Butter", Category.DAIRY, 100..180)
        printed("Large White Eggs 12ct", Category.EGGS, 28..45)
        printed("Boneless Skinless Chicken Breast", Category.POULTRY, 3..6)
        printed("Ground Beef 80/20", Category.MEAT, 2..5)
        printed("Ground Turkey 93/7", Category.POULTRY, 2..5)
        printed("Pork Chops", Category.MEAT, 4..7)
        printed("Thick Cut Bacon", Category.MEAT, 28..50)
        printed("Beef Hot Dogs", Category.MEAT, 35..60)
        printed("Smoked Sausage", Category.MEAT, 35..60)
        printed("Oven Roasted Turkey Breast Lunch Meat", Category.DELI, 28..50)
        printed("Honey Ham", Category.DELI, 28..50)
        printed("Smoked Salmon", Category.SEAFOOD, 21..45)
        printed("White Sandwich Bread", Category.BAKERY, 6..10, Storage.PANTRY)
        printed("Flour Tortillas", Category.BAKERY, 25..45, Storage.PANTRY)
        printed("Frozen Peas", Category.FROZEN, 300..540, Storage.FREEZER)
        printed("Orange Juice", Category.BEVERAGES, 21..45)
    }

    @Test fun produceGetsItsOwnLifeAndPlace() {
        printed("Flat Leaf Spinach", Category.PRODUCE, 5..8)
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
        printed("Corn Tortillas", Category.BAKERY, 25..45, Storage.PANTRY)
        // Ground coffee and ground cinnamon aren't ground meat.
        assertEquals(Category.COFFEE_TEA.shelfLifeDays(Storage.PANTRY), ShelfLife.days("Ground Coffee", Category.COFFEE_TEA, Storage.PANTRY))
        assertEquals(Category.SPICES.shelfLifeDays(Storage.PANTRY), ShelfLife.days("Ground Cinnamon", Category.SPICES, Storage.PANTRY))
        // A hamburger bun is bread, not ham.
        assertEquals(Category.BAKERY.shelfLifeDays(Storage.PANTRY), ShelfLife.days("Hamburger Buns", Category.BAKERY, Storage.PANTRY))
    }

    @Test fun cheeseAndFruitCategoriesUseTheTable() {
        printed("Fresh Mozzarella Ball", Category.CHEESE, 25..40)
        assertEquals(Storage.PANTRY, ShelfLife.preferredStorage("Avocados 4ct", Category.FRUIT))
        assertEquals(90, ShelfLife.days("Kimchi 14 oz", Category.DELI, Storage.FRIDGE))
        assertEquals(4, ShelfLife.days("Butter Croissants 6pk", Category.BAKERY, Storage.PANTRY))
        // Unknown fresh items have no entry: that is the cue to ask the AI.
        assertNull(ShelfLife.lookup("Dragon Fruit", Category.FRUIT))
    }
}
