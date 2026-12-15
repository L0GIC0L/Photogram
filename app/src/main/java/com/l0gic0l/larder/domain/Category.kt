package com.l0gic0l.larder.domain

/** Where an item physically lives. NONE = not a consumable that needs storing cold/dry. */
enum class Storage(val label: String, val emoji: String) {
    FRIDGE("Fridge", "🧊"),
    FREEZER("Freezer", "❄️"),
    PANTRY("Pantry", "🥫"),
    NONE("—", "📦");
}

/** Top-level split between food (Pantry view) and everything else (Belongings view). */
enum class Kind { FOOD, CONSUMABLE, DURABLE, FEE }

enum class ItemStatus(val label: String) {
    ACTIVE("In stock"),
    USED("Used up"),
    WASTED("Thrown out"),
    RETURNED("Returned"),
    GONE("Sold / given away");
}

/**
 * Fixed category list. The LLM and the rules engine must pick from these keys,
 * which keeps the database clean and the views predictable.
 *
 * shelfLife = days from purchase to the date a sealed package typically shows, per storage place
 * (null = not applicable).
 * returnDays / warrantyDays apply to durable goods (typical US retail defaults).
 */
enum class Category(
    val label: String,
    val emoji: String,
    val kind: Kind,
    val defaultStorage: Storage,
    val fridgeDays: Int? = null,
    val freezerDays: Int? = null,
    val pantryDays: Int? = null,
    val returnDays: Int? = null,
    val warrantyDays: Int? = null,
) {
    PRODUCE("Produce", "🥬", Kind.FOOD, Storage.FRIDGE, fridgeDays = 7, freezerDays = 240, pantryDays = 5),
    FRUIT("Fruit", "🍎", Kind.FOOD, Storage.PANTRY, fridgeDays = 14, freezerDays = 240, pantryDays = 6),
    DAIRY("Dairy", "🥛", Kind.FOOD, Storage.FRIDGE, fridgeDays = 21, freezerDays = 90),
    CHEESE("Cheese", "🧀", Kind.FOOD, Storage.FRIDGE, fridgeDays = 45, freezerDays = 180),
    EGGS("Eggs", "🥚", Kind.FOOD, Storage.FRIDGE, fridgeDays = 35),
    MEAT("Meat", "🥩", Kind.FOOD, Storage.FRIDGE, fridgeDays = 5, freezerDays = 180),
    POULTRY("Poultry", "🍗", Kind.FOOD, Storage.FRIDGE, fridgeDays = 4, freezerDays = 270),
    SEAFOOD("Seafood", "🐟", Kind.FOOD, Storage.FRIDGE, fridgeDays = 3, freezerDays = 180),
    DELI("Deli & prepared", "🥪", Kind.FOOD, Storage.FRIDGE, fridgeDays = 7, freezerDays = 60),
    BAKERY("Bread & bakery", "🍞", Kind.FOOD, Storage.PANTRY, fridgeDays = 14, freezerDays = 90, pantryDays = 7),
    FROZEN("Frozen food", "🧇", Kind.FOOD, Storage.FREEZER, fridgeDays = 3, freezerDays = 365),
    GRAINS("Rice, pasta & grains", "🍝", Kind.FOOD, Storage.PANTRY, pantryDays = 540),
    CANNED("Canned & jarred", "🥫", Kind.FOOD, Storage.PANTRY, pantryDays = 730),
    BAKING("Baking", "🧁", Kind.FOOD, Storage.PANTRY, pantryDays = 365),
    BREAKFAST("Cereal & breakfast", "🥣", Kind.FOOD, Storage.PANTRY, pantryDays = 240),
    SNACKS("Snacks & sweets", "🍪", Kind.FOOD, Storage.PANTRY, pantryDays = 120),
    CONDIMENTS("Sauces & condiments", "🧂", Kind.FOOD, Storage.PANTRY, fridgeDays = 180, pantryDays = 365),
    SPICES("Spices & seasoning", "🌶️", Kind.FOOD, Storage.PANTRY, pantryDays = 730),
    OILS("Oils & vinegar", "🫒", Kind.FOOD, Storage.PANTRY, pantryDays = 540),
    BEVERAGES("Drinks", "🧃", Kind.FOOD, Storage.PANTRY, fridgeDays = 30, pantryDays = 270),
    COFFEE_TEA("Coffee & tea", "☕", Kind.FOOD, Storage.PANTRY, pantryDays = 365),
    ALCOHOL("Beer & wine", "🍷", Kind.FOOD, Storage.PANTRY, pantryDays = 365),
    BABY_FOOD("Baby food", "🍼", Kind.FOOD, Storage.PANTRY, pantryDays = 365),
    PET_FOOD("Pet food", "🐾", Kind.FOOD, Storage.PANTRY, pantryDays = 365),

    CLEANING("Cleaning & laundry", "🧽", Kind.CONSUMABLE, Storage.NONE),
    PAPER("Paper & plastic", "🧻", Kind.CONSUMABLE, Storage.NONE),
    PERSONAL_CARE("Personal care", "🧴", Kind.CONSUMABLE, Storage.NONE),
    HEALTH("Health & medicine", "💊", Kind.CONSUMABLE, Storage.NONE, pantryDays = 730),
    BABY("Baby supplies", "👶", Kind.CONSUMABLE, Storage.NONE),
    PET_SUPPLIES("Pet supplies", "🦴", Kind.CONSUMABLE, Storage.NONE),

    KITCHENWARE("Kitchenware", "🍳", Kind.DURABLE, Storage.NONE, returnDays = 90, warrantyDays = 365),
    HOME("Home & decor", "🛋️", Kind.DURABLE, Storage.NONE, returnDays = 90),
    ELECTRONICS("Electronics", "🔌", Kind.DURABLE, Storage.NONE, returnDays = 30, warrantyDays = 365),
    APPLIANCES("Appliances", "🔥", Kind.DURABLE, Storage.NONE, returnDays = 30, warrantyDays = 365),
    TOOLS("Tools & hardware", "🛠️", Kind.DURABLE, Storage.NONE, returnDays = 90, warrantyDays = 365),
    GARDEN("Garden & outdoor", "🌱", Kind.DURABLE, Storage.NONE, returnDays = 90),
    AUTOMOTIVE("Automotive", "🚗", Kind.DURABLE, Storage.NONE, returnDays = 90),
    CLOTHING("Clothing & shoes", "👕", Kind.DURABLE, Storage.NONE, returnDays = 90),
    TOYS("Toys & games", "🧸", Kind.DURABLE, Storage.NONE, returnDays = 90),
    OFFICE("Office & school", "✏️", Kind.DURABLE, Storage.NONE, returnDays = 90),
    SPORTS("Sports & fitness", "🏋️", Kind.DURABLE, Storage.NONE, returnDays = 90),
    OTHER("Other", "🏷️", Kind.DURABLE, Storage.NONE, returnDays = 30),

    FEE("Fee / deposit", "🧾", Kind.FEE, Storage.NONE);

    /** Days this category lasts in a given storage spot, falling back sensibly. */
    fun shelfLifeDays(storage: Storage): Int? = when (storage) {
        Storage.FRIDGE -> fridgeDays ?: pantryDays
        Storage.FREEZER -> freezerDays ?: fridgeDays?.times(10)
        Storage.PANTRY -> pantryDays ?: fridgeDays
        Storage.NONE -> pantryDays
    }

    val isFood get() = kind == Kind.FOOD

    companion object {
        fun fromKey(key: String?): Category? {
            if (key.isNullOrBlank()) return null
            val k = key.trim().uppercase().replace(' ', '_').replace('-', '_').replace("&", "")
            return entries.firstOrNull { it.name == k }
                ?: entries.firstOrNull { it.label.equals(key.trim(), ignoreCase = true) }
        }

        val food get() = entries.filter { it.kind == Kind.FOOD }
        val nonFood get() = entries.filter { it.kind == Kind.CONSUMABLE || it.kind == Kind.DURABLE }
    }
}
