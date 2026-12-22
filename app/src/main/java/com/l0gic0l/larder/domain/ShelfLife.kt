package com.l0gic0l.larder.domain

/**
 * Typical shelf life by product, counted from the day of purchase for an unopened package.
 *
 * The figures are the date a US supermarket package usually shows on the day it is bought, not
 * the cautious "use within" advice of food-safety guides, which ran weeks short for cheese, cured
 * meat and dips. Category numbers alone are too coarse: "Dairy" covers milk (about 2 weeks) and
 * yogurt (about 6). They are estimates, and the app marks them with "~". A date the user sets or
 * scans from the package always wins, and is remembered for that product.
 *
 * Rules are checked in order, so specific phrases come before general ones.
 */
object ShelfLife {
    data class Life(val fridge: Int? = null, val freezer: Int? = null, val pantry: Int? = null, val prefer: Storage? = null)

    private val any = null
    private val dairy = setOf(Category.DAIRY, Category.CHEESE, Category.DELI, Category.OTHER)
    private val deli = setOf(Category.DELI, Category.MEAT, Category.POULTRY, Category.SEAFOOD, Category.DAIRY, Category.OTHER)
    private val meat = setOf(Category.MEAT, Category.POULTRY, Category.SEAFOOD, Category.DELI, Category.OTHER)
    private val produce = setOf(Category.PRODUCE, Category.FRUIT, Category.OTHER)
    private val bakery = setOf(Category.BAKERY, Category.OTHER)

    private class Rule(val re: Regex, val cats: Set<Category>?, val life: Life?)
    private fun section(cats: Set<Category>?, vararg rules: Pair<String, Life?>) =
        rules.map { (w, l) -> Rule(Regex("\\b(?:$w)(?:s|es)?\\b", RegexOption.IGNORE_CASE), cats, l) }

    private val table: List<Rule> = section(any,
        // Not perishable produce, even though the words overlap.
        "applesauce|apple sauce|apple juice|fruit cups|mandarin oranges|dried|canned" to null,
    ) + section(bakery,
        "tortilla|wrap|pita|naan" to Life(pantry = 30, fridge = 45, freezer = 180),
        "bagel|english muffin" to Life(pantry = 10, freezer = 90),
        "croissant|donut|doughnut|muffin|danish|pastr" to Life(pantry = 4, freezer = 60),
    ) + section(dairy,
        "greek yogurt|greek|skyr|icelandic" to Life(fridge = 40, freezer = 60),
        "yogurt|yoghurt|kefir" to Life(fridge = 30, freezer = 60),
        "almond|oat milk|soy milk|almondmilk|oatmilk|coconut milk" to Life(fridge = 45),
        "half and half|half & half|creamer|heavy cream|whipping cream" to Life(fridge = 35),
        "sour cream" to Life(fridge = 28),
        "cottage cheese|ricotta" to Life(fridge = 21),
        "cream cheese" to Life(fridge = 45),
        "fresh mozzarella|fresh mozz|burrata|mozzarella ball|feta|goat cheese" to Life(fridge = 30),
        "parmesan|romano|asiago" to Life(fridge = 90, freezer = 180),
        "shredded|shred|string cheese" to Life(fridge = 45, freezer = 90),
        "cheddar|swiss|colby|jack|provolone|gouda|havarti|mozzarella|mozz|cheese" to Life(fridge = 60, freezer = 120),
        "butter|margarine" to Life(fridge = 120, freezer = 270),
        "buttermilk" to Life(fridge = 21),
        // Ultra-pasteurized: most organic and lactose-free milk keeps for weeks sealed.
        "lactose free|lactaid|fairlife|ultra pasteurized|organic(?: \\S+){0,3} milk" to Life(fridge = 45, freezer = 90),
        "milk" to Life(fridge = 14, freezer = 90),
    ) + section(deli,
        "hummus" to Life(fridge = 40, freezer = 60),
        "guacamole|guac" to Life(fridge = 21),
        "fresh salsa|pico" to Life(fridge = 10),
        "tofu" to Life(fridge = 40, freezer = 150),
        "kimchi|sauerkraut|pickle" to Life(fridge = 90),
        "potato salad|macaroni salad|pasta salad|coleslaw|egg salad|chicken salad|tuna salad" to Life(fridge = 10),
        "rotisserie" to Life(fridge = 4, freezer = 90),
        // Sealed cured and cooked meats: weeks, not days.
        "salami|pepperoni|prosciutto|summer sausage" to Life(fridge = 60, freezer = 90),
        "lunch meat|lunchmeat|sliced turkey|sliced chicken|sliced ham|ham|bologna|lunchable" to Life(fridge = 35, freezer = 60),
        "bacon" to Life(fridge = 35, freezer = 120),
        "hot dog|franks|frank|wiener|smoked sausage|kielbasa|andouille|polska" to Life(fridge = 45, freezer = 60),
        "chicken sausage|turkey sausage" to Life(fridge = 30, freezer = 60),
        "smoked salmon|lox|imitation crab|surimi|crab meat" to Life(fridge = 30, freezer = 90),
        "deli" to Life(fridge = 7, freezer = 60),
        "pesto|refrigerated dough|biscuits|crescent|cookie dough|pizza dough|pie crust" to Life(fridge = 45, freezer = 90),
        "fresh pasta|ravioli|tortellini|gnocchi|pasta sauce" to Life(fridge = 30, freezer = 90),
    ) + section(meat,
        "sausage|brat|bratwurst|chorizo" to Life(fridge = 12, freezer = 90),
        "ground|hamburger|burger|patties|patty" to Life(fridge = 3, freezer = 120),
    ) + section(produce,
        "green onion|scallion" to Life(fridge = 10),
        "onion|shallot" to Life(pantry = 45, fridge = 60, prefer = Storage.PANTRY),
        "sweet potato|yam" to Life(pantry = 30, prefer = Storage.PANTRY),
        "potato" to Life(pantry = 35, prefer = Storage.PANTRY),
        "peeled garlic|minced garlic|garlic cloves" to Life(fridge = 21, freezer = 180),
        "garlic" to Life(pantry = 90, prefer = Storage.PANTRY),
        "banana|plantain" to Life(pantry = 6, prefer = Storage.PANTRY),
        "avocado" to Life(pantry = 4, fridge = 7, prefer = Storage.PANTRY),
        "spinach|lettuce|salad|spring mix|arugula|greens|kale|romaine|herbs|cilantro|parsley|basil" to Life(fridge = 7),
        "blueberr" to Life(fridge = 10, freezer = 240),
        "berries|strawberr|raspberr|blackberr" to Life(fridge = 5, freezer = 240),
        "mushroom" to Life(fridge = 7),
        "cucumber|zucchini|broccoli|cauliflower|asparagus|green beans|corn" to Life(fridge = 7, freezer = 240),
        "tomato" to Life(fridge = 10, pantry = 7),
        "pepper" to Life(fridge = 12),
        "celery" to Life(fridge = 21),
        "grapes" to Life(fridge = 14),
        "carrot|beet|radish|cabbage" to Life(fridge = 30),
        "apple|pear" to Life(fridge = 35, pantry = 14),
        "lemon|lime|orange|grapefruit|clementine|citrus" to Life(fridge = 21, pantry = 10),
        "watermelon|cantaloupe|honeydew|melon" to Life(pantry = 10, fridge = 14, prefer = Storage.PANTRY),
        "winter squash|butternut|acorn squash|spaghetti squash|pumpkin" to Life(pantry = 60, prefer = Storage.PANTRY),
    )

    /** The product-specific entry for [name] in [category], or null to fall back to the category. */
    fun lookup(name: String, category: Category): Life? =
        table.firstOrNull { r -> (r.cats == null || category in r.cats) && r.re.containsMatchIn(name) }?.life

    fun days(name: String, category: Category, storage: Storage): Int? {
        if (category.kind != Kind.FOOD) return category.shelfLifeDays(storage)
        return specificDays(name, category, storage) ?: category.shelfLifeDays(storage)
    }

    /** The product's own entry for this storage, or null where the category's default applies. */
    fun specificDays(name: String, category: Category, storage: Storage): Int? {
        if (category.kind != Kind.FOOD) return null
        val life = lookup(name, category) ?: return null
        return when (storage) {
            Storage.FRIDGE -> life.fridge
            Storage.FREEZER -> life.freezer
            Storage.PANTRY, Storage.NONE -> life.pantry
        }
    }

    /** Where this product usually lives, when it differs from its category's default (onions: pantry). */
    fun preferredStorage(name: String, category: Category): Storage? =
        if (category == Category.PRODUCE || category == Category.FRUIT) lookup(name, category)?.prefer else null
}
