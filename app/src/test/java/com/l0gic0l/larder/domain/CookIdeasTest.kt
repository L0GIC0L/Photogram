package com.l0gic0l.larder.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CookIdeasTest {
    private val today = LocalDate.of(2026, 12, 15)
    private var id = 0L
    private fun food(name: String, cat: Category, days: Long? = 10) = Ingredient(++id, name, cat, days?.let { today.plusDays(it) })

    private fun ideas(vararg items: Ingredient) = CookIdeas.suggest(items.toList(), today)
    private fun List<CookIdea>.named(name: String) = singleOrNull { it.name == name }

    @Test fun eggsAndSomethingToGoWithThemMakeAnOmelette() {
        assertEquals(null, ideas(food("Large Eggs 12ct", Category.EGGS)).named("Omelette"))
        val omelette = ideas(food("Large Eggs 12ct", Category.EGGS), food("Shredded Cheddar", Category.CHEESE)).named("Omelette")
        assertEquals(listOf("Large Eggs 12ct", "Shredded Cheddar"), omelette?.uses?.map { it.name })
    }

    @Test fun everyMainIngredientIsNeeded() {
        assertEquals(emptyList<CookIdea>(), ideas(food("Flour Tortillas", Category.BAKERY)))
        val q = ideas(food("Flour Tortillas", Category.BAKERY), food("Shredded Mexican Blend", Category.CHEESE)).named("Quesadillas")
        assertEquals(listOf("Flour Tortillas", "Shredded Mexican Blend"), q?.uses?.map { it.name })
    }

    @Test fun eggNoodlesAndEggplantAreNotEggs() {
        val omelette = ideas(
            food("Wide Egg Noodles", Category.GRAINS, days = 2),
            food("Eggplant", Category.PRODUCE, days = 2),
            food("Large Eggs 12ct", Category.EGGS, days = 20),
            food("Shredded Cheddar", Category.CHEESE),
        ).named("Omelette")
        assertEquals(listOf("Large Eggs 12ct", "Shredded Cheddar"), omelette?.uses?.map { it.name })
    }

    @Test fun foodPastItsDateIsLeftOut() {
        val omelette = ideas(
            food("Eggs 18ct", Category.EGGS, days = -1),
            food("Baby Spinach", Category.PRODUCE, days = -2),
            food("Large Eggs 12ct", Category.EGGS, days = 10),
            food("Shredded Cheddar", Category.CHEESE),
        ).named("Omelette")
        assertEquals(listOf("Large Eggs 12ct", "Shredded Cheddar"), omelette?.uses?.map { it.name })
    }

    @Test fun ofTwoLikeItemsTheOneThatExpiresFirstIsUsed() {
        val omelette = ideas(
            food("Large Eggs 12ct", Category.EGGS, days = 20),
            food("Brown Eggs 6ct", Category.EGGS, days = 3),
            food("Shredded Cheddar", Category.CHEESE),
        ).named("Omelette")
        assertEquals("Brown Eggs 6ct", omelette?.uses?.first()?.name)
    }

    @Test fun ideasThatUseFoodExpiringSoonComeFirst() {
        val all = ideas(
            food("Large Eggs 12ct", Category.EGGS, days = 20),
            food("Shredded Cheddar", Category.CHEESE, days = 30),
            food("Flour Tortillas", Category.BAKERY, days = 20),
            food("Penne Rigate", Category.GRAINS, days = 300),
            food("Marinara Sauce", Category.CANNED, days = 300),
            food("Baby Spinach", Category.PRODUCE, days = 1),
        )
        assertTrue(all.toString(), all.isNotEmpty())
        assertTrue(all.toString(), all.first().uses.any { it.name == "Baby Spinach" })
    }

    @Test fun pluralsAndLongerNamesStillMatch() {
        val parfait = ideas(food("Plain Greek Yogurt", Category.DAIRY), food("Strawberries 1 lb", Category.FRUIT)).named("Yogurt parfait")
        assertEquals(listOf("Plain Greek Yogurt", "Strawberries 1 lb"), parfait?.uses?.map { it.name })
    }

    @Test fun readyMealsAreNotIngredients() {
        assertEquals(null, ideas(food("Flour Tortillas", Category.BAKERY), food("Chicken Pot Pie", Category.FROZEN)).named("Tacos"))
        val tacos = ideas(food("Flour Tortillas", Category.BAKERY), food("Boneless Chicken Breast", Category.POULTRY)).named("Tacos")
        assertEquals(listOf("Flour Tortillas", "Boneless Chicken Breast"), tacos?.uses?.map { it.name })
    }

    @Test fun whatAnItemComesWithIsNotWhatItIs() {
        val all = ideas(food("Italian Sausage", Category.MEAT), food("Roasted Potatoes With Onion", Category.PRODUCE))
        assertEquals(null, all.named("Sausage and peppers"))
    }

    @Test fun aFlavourIsNotAnIngredient() {
        val all = ideas(food("Italian Sausage", Category.MEAT), food("Sour Cream & Onion Flavored Potato Chips", Category.PRODUCE))
        assertEquals(null, all.named("Sausage and peppers"))
    }

    @Test fun aFlavourDoesNotChangeWhatTheFoodIs() {
        val stirFry = ideas(
            food("Boneless Chicken Breast", Category.POULTRY), food("Broccoli Florets", Category.PRODUCE),
            food("Chicken Flavored Ramen Noodles", Category.GRAINS),
        ).named("Stir-fry")
        assertEquals(listOf("Boneless Chicken Breast", "Broccoli Florets", "Chicken Flavored Ramen Noodles"), stirFry?.uses?.map { it.name })
    }

    @Test fun snacksMadeWithPeanutButterAreNotPeanutButter() {
        assertEquals(null, ideas(food("Old Fashioned Oats", Category.BREAKFAST), food("Peanut Butter Cups", Category.CONDIMENTS)).named("Oatmeal"))
        val oatmeal = ideas(food("Old Fashioned Oats", Category.BREAKFAST), food("Creamy Peanut Butter", Category.CONDIMENTS)).named("Oatmeal")
        assertEquals(listOf("Old Fashioned Oats", "Creamy Peanut Butter"), oatmeal?.uses?.map { it.name })
    }

    @Test fun petFoodIsNeverUsed() {
        assertEquals(null, ideas(food("Old Fashioned Oats", Category.BREAKFAST), food("Peanut Butter Dog Treats", Category.PET_FOOD)).named("Oatmeal"))
    }

    @Test fun hardBoiledEggsMakeEggSaladButNotAnOmelette() {
        val boiled = food("Hard Boiled Eggs", Category.EGGS)
        assertEquals(null, ideas(boiled, food("Shredded Cheddar", Category.CHEESE)).named("Omelette"))
        val salad = ideas(boiled, food("Mayonnaise", Category.CONDIMENTS), food("White Bread", Category.BAKERY)).named("Egg salad sandwiches")
        assertEquals(listOf("Hard Boiled Eggs", "Mayonnaise", "White Bread"), salad?.uses?.map { it.name })
    }

    @Test fun realProductsThatOnlySoundLikeIngredients() {
        assertEquals(null, ideas(food("Lean Ground Beef", Category.MEAT), food("Crab Stick California Roll", Category.BAKERY)).named("Burgers"))
        assertEquals(null, ideas(food("Family Size Migas Egg Bake", Category.EGGS), food("Shredded Cheddar", Category.CHEESE)).named("Omelette"))
        assertEquals(null, ideas(food("Old Fashioned Oats", Category.BREAKFAST), food("Peanut Butter Morsels", Category.CONDIMENTS)).named("Oatmeal"))
    }

    @Test fun accentsDoNotHideAWord() {
        assertEquals(null, ideas(food("Mango Purée", Category.FRUIT), food("Plain Greek Yogurt", Category.DAIRY)).named("Smoothie"))
    }

    @Test fun askingForARecipeNamesTheMealAndTheFood() {
        val omelette = CookIdea("Omelette", "🍳", listOf(food("Large Eggs 12ct", Category.EGGS), food("Shredded Cheddar", Category.CHEESE)))
        assertEquals(
            "Give me a quick omelette recipe that uses my Large Eggs 12ct and Shredded Cheddar. Keep it short.",
            CookIdeas.recipePrompt(omelette),
        )
        val blts = CookIdea("BLTs", "🥓", listOf(food("Bacon", Category.MEAT), food("Sourdough", Category.BAKERY), food("Romaine", Category.PRODUCE)))
        assertEquals("Give me a quick BLTs recipe that uses my Bacon, Sourdough and Romaine. Keep it short.", CookIdeas.recipePrompt(blts))
    }

    @Test fun atMostThreeDifferentIdeas() {
        val all = ideas(
            food("Large Eggs 12ct", Category.EGGS), food("Shredded Cheddar", Category.CHEESE), food("Flour Tortillas", Category.BAKERY),
            food("White Bread", Category.BAKERY), food("2% Milk", Category.DAIRY), food("Penne Rigate", Category.GRAINS),
            food("Marinara Sauce", Category.CANNED), food("Boneless Chicken Breast", Category.POULTRY), food("Broccoli Florets", Category.PRODUCE),
            food("Jasmine Rice", Category.GRAINS), food("Romaine Hearts", Category.PRODUCE), food("Roma Tomatoes", Category.PRODUCE),
        )
        assertEquals(3, all.size)
        assertEquals(3, all.map { it.name }.distinct().size)
    }
}
