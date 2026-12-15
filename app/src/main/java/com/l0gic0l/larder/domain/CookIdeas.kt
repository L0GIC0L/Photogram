package com.l0gic0l.larder.domain

import com.l0gic0l.larder.domain.Category.ALCOHOL
import com.l0gic0l.larder.domain.Category.BABY_FOOD
import com.l0gic0l.larder.domain.Category.BAKERY
import com.l0gic0l.larder.domain.Category.BAKING
import com.l0gic0l.larder.domain.Category.BEVERAGES
import com.l0gic0l.larder.domain.Category.BREAKFAST
import com.l0gic0l.larder.domain.Category.CANNED
import com.l0gic0l.larder.domain.Category.CHEESE
import com.l0gic0l.larder.domain.Category.COFFEE_TEA
import com.l0gic0l.larder.domain.Category.CONDIMENTS
import com.l0gic0l.larder.domain.Category.DAIRY
import com.l0gic0l.larder.domain.Category.DELI
import com.l0gic0l.larder.domain.Category.EGGS
import com.l0gic0l.larder.domain.Category.FROZEN
import com.l0gic0l.larder.domain.Category.FRUIT
import com.l0gic0l.larder.domain.Category.GRAINS
import com.l0gic0l.larder.domain.Category.MEAT
import com.l0gic0l.larder.domain.Category.PET_FOOD
import com.l0gic0l.larder.domain.Category.POULTRY
import com.l0gic0l.larder.domain.Category.PRODUCE
import com.l0gic0l.larder.domain.Category.SEAFOOD
import com.l0gic0l.larder.domain.Category.SNACKS
import com.l0gic0l.larder.domain.Category.SPICES
import java.text.Normalizer
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** A food item in stock, as far as cooking ideas care. */
data class Ingredient(val id: Long, val name: String, val category: Category, val expires: LocalDate?)

/** An everyday meal that can be made from what's in stock, and the items it would use. */
data class CookIdea(val name: String, val emoji: String, val uses: List<Ingredient>)

/**
 * Everyday meals matched against what's in stock: built in, so the ideas are instant and need no AI.
 * An idea needs all of its main ingredients, and some need at least one extra too (plain eggs aren't
 * an omelette). Food past its date is never used, and of two like items the one that expires first
 * is. Ideas that use up food expiring soonest come first.
 */
object CookIdeas {
    fun suggest(food: List<Ingredient>, today: LocalDate, limit: Int = 3): List<CookIdea> {
        val usable = food.filter { it.expires == null || !it.expires.isBefore(today) }
            .sortedWith(compareBy(nullsLast()) { it.expires })
        if (usable.isEmpty()) return emptyList()
        val names = usable.associateWith { whatItIs(it.name) }
        val found = HashMap<Slot, List<Ingredient>>()
        fun candidates(s: Slot) = found.getOrPut(s) { usable.filter { s.matches(it, names.getValue(it)) } }

        return IDEAS.mapNotNull { idea ->
            val used = LinkedHashSet<Ingredient>()
            for (s in idea.needs) used += candidates(s).firstOrNull { it !in used } ?: return@mapNotNull null
            var extras = 0
            for (s in idea.extras) candidates(s).firstOrNull { it !in used }?.let { used += it; extras++ }
            if (extras < idea.minExtras) null
            else CookIdea(idea.name, idea.emoji, used.toList()) to used.sumOf { weight(it, today) }
        }
            .sortedWith(compareByDescending<Pair<CookIdea, Double>> { it.second }.thenBy { it.first.name })
            .take(limit)
            .map { it.first }
    }

    /** What to ask Larder's AI for one idea: "Give me a quick omelette recipe that uses my Large Eggs and Cheddar. Keep it short." */
    fun recipePrompt(idea: CookIdea): String {
        val meal = if (idea.name.getOrNull(1)?.isUpperCase() == true) idea.name else idea.name.replaceFirstChar { it.lowercase() }
        val names = idea.uses.map { it.name }
        val food = if (names.size < 2) names.joinToString() else names.dropLast(1).joinToString(", ") + " and " + names.last()
        return "Give me a quick $meal recipe that uses my $food. Keep it short."
    }

    /** What to ask Larder's AI for more ideas than the built-in ones. */
    const val MORE_IDEAS_PROMPT = "Suggest 3 quick recipes that use the food expiring soonest. List which of my items each one uses."

    /** Food about to go off counts for far more than food that keeps; every item used counts a little. */
    private fun weight(i: Ingredient, today: LocalDate): Double {
        val days = i.expires?.let { ChronoUnit.DAYS.between(today, it) }
        val urgency = when {
            days == null -> 0.3
            days <= 1 -> 10.0
            days <= 3 -> 6.0
            days <= 7 -> 3.0
            days <= 14 -> 1.0
            else -> 0.3
        }
        return urgency + 0.5
    }

    private class Idea(val name: String, val emoji: String, val needs: List<Slot>, val extras: List<Slot> = emptyList(), val minExtras: Int = 0)

    /** One ingredient a meal calls for: an item that fits any of the rules. */
    private class Slot(val rules: List<Rule>) {
        fun matches(i: Ingredient, name: String) = rules.any { it.matches(i, name) }
        infix fun or(other: Slot) = Slot(rules + other.rules)
    }

    /** An item in one of [cats] whose name has one of [yes] (any name when there are none) and none of [no]. */
    private class Rule(val cats: Set<Category>, val yes: List<Regex>, val no: List<Regex>) {
        fun matches(i: Ingredient, name: String) =
            i.category in cats && (yes.isEmpty() || yes.any { it.containsMatchIn(name) }) && no.none { it.containsMatchIn(name) }
    }

    /** Any food a meal could use: not pet food, baby food or drinks. */
    private val ANY_FOOD = Category.entries.filter { it.kind == Kind.FOOD }.toSet() - setOf(PET_FOOD, BABY_FOOD, ALCOHOL, BEVERAGES, COFFEE_TEA)

    /** No categories: any food. */
    private fun slot(vararg cats: Category, words: List<String> = emptyList(), not: List<String> = emptyList()) =
        Slot(listOf(Rule(if (cats.isEmpty()) ANY_FOOD else cats.toSet(), words.map(::word), not.map(::word))))

    /**
     * The part of a name that says what an item is, normalised: "Diced Tomatoes with Jalapeños" is tomatoes, not peppers, and
     * "Lemon Flavored Pancake Mix" is pancake mix, not lemons. A flavour named last ("Salsa, Restaurant Style") leaves the rest.
     */
    private fun whatItIs(name: String): String {
        val n = norm(name)
        val flavour = FLAVOUR.find(n)
        val main = when {
            flavour == null -> n
            n.substring(flavour.range.last).isBlank() -> n.substring(0, flavour.range.first + 1)
            else -> n.substring(flavour.range.last)
        }
        return WITH.find(main)?.let { main.substring(0, it.range.first + 1) } ?: main
    }

    private val FLAVOUR = Regex(" (?:flavou?r|flavou?red|seasoned|style) ")
    private val WITH = Regex(" (?:with|w) ")

    /** " large eggs 12ct ": lower case without accents, words separated by single spaces, a space at each end. */
    private fun norm(s: String) =
        " " + Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(MARKS, "").replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim() + " "

    private val MARKS = Regex("\\p{M}+")

    /** Whole words, and the last one's plural too: egg/eggs, tomato/tomatoes, berry/berries. */
    private fun word(w: String): Regex {
        val parts = norm(w).trim().split(' ')
        val last = parts.last()
        val lastPattern = if (last.length > 2 && last.endsWith("y")) Regex.escape(last.dropLast(1)) + "(?:y|ies)"
        else Regex.escape(last) + "(?:s|es)?"
        return Regex(" " + (parts.dropLast(1).map(Regex::escape) + lastPattern).joinToString(" ") + " ")
    }

    // ---- ingredients

    /** Ready meals, snacks and sweets: "Chicken Pot Pie" and "Peanut Butter Cups" name an ingredient but aren't one. */
    private val MADE = listOf(
        "bowl", "kit", "meal", "skillet", "dinner", "entree", "pie", "casserole", "enchilada", "burrito", "quesadilla", "tostada", "taquito",
        "empanada", "wonton", "dumpling", "potsticker", "gyoza", "egg roll", "spring roll", "croissant", "biscuit", "bagel", "frittata",
        "lunchable", "combo", "poke", "sushi", "sashimi", "bite", "snack", "cookie", "cake", "cupcake", "candy", "chocolate", "ice cream",
        "dessert", "sorbet", "stuffed", "mashed", "meatloaf", "nugget", "popcorn", "scampi", "stroganoff", "soup", "stew", "bisque", "gratin",
        "puff", "crisps", "fries", "tot", "trail mix", "gummy", "bar", "pizza", "sandwich", "wrap", "flatbread", "salad", "sub", "pierogi",
        "spekulatius",
    )
    private val NOT_CHEESE = MADE - "pizza" + listOf(
        "cream cheese", "cottage", "cheesecake", "macaroni", "mac", "ravioli", "tortellini", "pasta", "dip", "spread", "cracker", "alfredo",
        "salami", "pepperoni", "ham", "turkey", "string", "stick", "tortelloni",
    )
    private val NOT_LEGUME = MADE + listOf(
        "pasta", "penne", "rotini", "spaghetti", "elbow", "casarecce", "noodle", "rice", "flour", "chip", "hummus", "dip", "burger", "frank", "no bean",
    )

    /** Fruit drinks, snacks, spreads and sweets. */
    private val NOT_FRUIT = MADE + listOf(
        "juice", "drink", "punch", "lemonade", "enhancer", "tube", "pouch", "squeezable", "puree", "applesauce", "sauce", "jam", "jelly",
        "preserve", "spread", "butter", "filling", "dried", "chip", "melt", "leather", "strip", "twist", "smile", "caramel", "cashew", "nut",
        "peanut", "almond", "cereal", "oatmeal", "oats", "yogurt", "pepper", "olive", "imitation", "cheesecake", "syrup", "topping", "glaze",
        "muffin", "turnover", "sausage", "cobbler", "crumble", "maraschino", "marmalade", "sweetener", "macaron",
    )

    private val eggs = slot(
        EGGS,
        not = MADE + listOf("nog", "eggnog", "hard boiled", "hard cooked", "boiled", "deviled", "pickled", "noodle", "lettuce", "greens", "bake"),
    )
    private val boiledEggs = slot(EGGS, words = listOf("hard boiled", "hard cooked", "boiled"), not = MADE)
    private val cheese = slot(CHEESE, not = NOT_CHEESE) or slot(
        DAIRY, DELI,
        words = listOf("cheese", "cheddar", "mozzarella", "parmesan", "feta", "swiss", "provolone", "colby", "monterey jack", "pepper jack", "gouda", "havarti", "muenster"),
        not = NOT_CHEESE,
    )
    private val mozzarella = slot(CHEESE, DAIRY, DELI, words = listOf("mozzarella", "pizza blend", "italian blend"), not = NOT_CHEESE)
    private val parmesan = slot(CHEESE, DAIRY, DELI, words = listOf("parmesan", "parmigiano", "romano", "asiago"), not = NOT_CHEESE + listOf("tzatziki", "butter", "crisp", "artichoke"))
    private val milk = slot(
        DAIRY, BEVERAGES,
        words = listOf("milk"),
        not = MADE + listOf(
            "condensed", "evaporated", "coconut", "formula", "infant", "thistle", "extract", "powder", "powdered", "dry", "shake", "tea", "bread",
            "half half", "creamer",
        ),
    )
    private val yogurt = slot(DAIRY, words = listOf("yogurt", "yoghurt", "skyr"), not = MADE + listOf("drink", "drinkable", "tube", "pouch", "smoothie", "covered", "raisin", "dip", "tzatziki"))
    private val butter = slot(DAIRY, words = listOf("butter"), not = MADE + listOf("peanut", "almond", "cashew", "apple", "pumpkin", "pecan", "icing", "frosting"))
    private val sourCream = slot(DAIRY, words = listOf("sour cream"), not = MADE + listOf("dip"))

    private val chicken = slot(
        POULTRY, MEAT, FROZEN, DELI,
        words = listOf("chicken"),
        not = MADE + listOf(
            "broth", "stock", "bouillon", "base", "sausage", "frank", "hot dog", "breaded", "battered", "fried", "crispy", "patty", "alfredo",
            "parmesan", "parm", "marsala", "piccata", "florentine", "cordon bleu", "kiev", "tikka", "masala", "curry", "orange", "noodle",
            "rice", "pasta", "dip", "seasoning", "gravy",
        ),
    )
    private val ground = slot(MEAT, POULTRY, words = listOf("ground", "hamburger", "burger", "mince"), not = MADE + listOf("sausage", "seasoning", "bun"))
    private val steak = slot(
        MEAT,
        words = listOf("steak", "ribeye", "rib eye", "sirloin", "strip", "filet", "flank", "skirt", "t bone", "tri tip"),
        not = MADE + listOf(
            "ground", "jerky", "tuna", "salmon", "fish", "chicken", "turkey", "ham", "pork", "burger", "sausage", "bacon", "salisbury", "sauce",
            "seasoning", "fries",
        ),
    )
    private val pork = slot(
        MEAT,
        words = listOf("pork", "chop", "tenderloin"),
        not = MADE + listOf(
            "ground", "sausage", "bacon", "ham", "rind", "skin", "pulled", "carnitas", "neck", "hock", "feet", "jowl", "fatback", "lard", "beef",
            "chicken", "turkey", "lamb", "veal", "bao", "bun", "chicharron", "seasoning", "gravy", "and bean",
        ),
    )
    private val sausage = slot(
        MEAT, DELI, POULTRY, FROZEN,
        words = listOf("sausage", "bratwurst", "brat", "kielbasa", "chorizo", "andouille"),
        not = MADE + listOf("summer", "stick", "pancake", "gravy", "vienna", "roll", "seasoning"),
    )
    private val bacon = slot(
        MEAT, DELI,
        words = listOf("bacon"),
        not = MADE + listOf("bit", "piece", "crumble", "topping", "loin", "filet", "fillet", "sprout", "wrapped", "jerky", "ranch", "dip", "jam", "seasoning"),
    )
    private val ham = slot(MEAT, DELI, words = listOf("ham"), not = MADE + listOf("hock", "glaze", "seasoning", "bone"))
    private val deliMeat = slot(
        DELI, MEAT,
        words = listOf("turkey", "ham", "salami", "roast beef", "bologna", "pastrami", "lunch meat", "lunchmeat", "sliced chicken", "capicola", "prosciutto", "mortadella"),
        not = MADE + listOf(
            "ground", "bacon", "whole", "sausage", "link", "kielbasa", "bratwurst", "hot dog", "frank", "pepperoni", "cracker", "potato", "bake",
            "steak", "jerky", "stick", "burger", "chili", "leg", "wing", "neck", "drumstick", "thigh", "gravy",
        ),
    )
    private val pepperoni = slot(DELI, MEAT, words = listOf("pepperoni", "salami"), not = MADE + listOf("bake", "roll", "stick", "cracker"))
    private val fish = slot(
        SEAFOOD, FROZEN,
        words = listOf("salmon", "tilapia", "cod", "fish", "trout", "pollock", "haddock", "mahi", "swai", "catfish", "halibut", "flounder"),
        not = MADE + listOf("stick", "smoked", "breaded", "battered", "fried", "sauce", "oil", "imitation", "burger", "dip", "jerky", "tartar", "tuna", "crab", "fry"),
    )
    private val shrimp = slot(
        SEAFOOD, FROZEN,
        words = listOf("shrimp", "prawn"),
        not = MADE + listOf("ring", "cocktail", "breaded", "battered", "popcorn", "wrapped", "tso", "tempura", "coconut", "fried", "sauce", "chip", "cracker"),
    )
    private val tuna = slot(CANNED, SEAFOOD, words = listOf("tuna"), not = MADE + listOf("steak", "ahi", "cracker", "helper"))
    private val tofu = slot(words = listOf("tofu", "tempeh"), not = MADE)
    private val beans = slot(
        CANNED, GRAINS,
        words = listOf("bean", "chickpea", "garbanzo", "lentil", "refried"),
        not = NOT_LEGUME + listOf("green", "coffee", "jelly", "vanilla", "espresso", "baked"),
    )
    private val chickpeas = slot(CANNED, GRAINS, words = listOf("chickpea", "garbanzo"), not = NOT_LEGUME)

    private val pasta = slot(
        GRAINS, DELI,
        words = listOf(
            "pasta", "spaghetti", "penne", "rotini", "fusilli", "linguine", "fettuccine", "macaroni", "elbow", "rigatoni", "farfalle",
            "bow tie", "ziti", "shell", "angel hair", "capellini", "tortellini", "ravioli", "gnocchi", "orzo", "bucatini", "cavatappi",
        ),
        not = MADE + listOf("sauce", "taco", "mac cheese", "macaroni cheese", "mac and cheese", "macaroni and cheese", "mac n cheese", "helper", "roni"),
    )
    private val noodles = slot(
        GRAINS, DELI, FROZEN,
        words = listOf("noodle", "ramen", "udon", "lo mein", "soba", "yakisoba", "vermicelli"),
        not = MADE + listOf("cup", "chicken", "beef", "shrimp", "pork", "helper"),
    )
    private val rice = slot(
        GRAINS, FROZEN,
        words = listOf("rice", "jasmine", "basmati"),
        not = MADE + listOf(
            "cake", "krispies", "noodle", "vinegar", "cereal", "roni", "crispy", "crisp", "chex", "pudding", "milk", "flour", "paper", "wine",
            "sauce", "shrimp", "chicken", "beef", "pork", "patty", "burger", "roll", "tuna",
        ),
    )
    private val bread = slot(
        BAKERY,
        words = listOf("bread", "loaf", "sourdough", "rye", "brioche", "texas toast", "toast", "ciabatta", "baguette", "multigrain", "wheat", "white", "italian", "french"),
        not = MADE - "sandwich" - "sub" + listOf(
            "bun", "roll", "muffin", "tortilla", "donut", "doughnut", "crumb", "naan", "pita", "stick", "crisp", "crispbread", "mix", "banana",
            "pumpkin", "zucchini", "corn", "cornbread", "monkey", "ginger", "gingerbread", "garlic", "stuffing", "crouton", "bruschetta",
            "pudding", "cracker", "danish", "pastry", "scone", "brownie", "tart", "chicken",
        ),
    )
    private val buns = slot(
        BAKERY,
        words = listOf("bun", "roll", "slider", "kaiser", "hoagie"),
        not = listOf(
            "cinnamon", "honey bun", "egg roll", "spring roll", "pizza", "snack", "jelly roll", "swiss roll", "cake", "pastry", "cream", "fruit",
            "cookie", "crescent", "sticky", "pumpkin", "california", "sushi", "crab", "tuna", "salmon", "avocado",
        ),
    )
    private val tortillas = slot(BAKERY, GRAINS, words = listOf("tortilla", "wrap", "taco shell", "flatbread", "lavash"), not = MADE - "wrap" - "flatbread" + listOf("chip", "strip"))
    private val chips = slot(SNACKS, words = listOf("tortilla chip", "nacho", "tostitos", "scoops"))
    private val potatoes = slot(
        PRODUCE,
        words = listOf("potato", "russet", "yukon", "fingerling", "baby gold"),
        not = MADE + listOf("sweet", "chip", "skin", "fried", "wedge", "flake", "instant", "starch", "pancake", "bread", "roll", "scalloped", "hash brown", "o brien"),
    )
    private val hashBrowns = slot(PRODUCE, FROZEN, words = listOf("hash brown", "o brien", "diced potato", "shredded potato"), not = MADE + listOf("sweet"))
    private val sweetPotatoes = slot(PRODUCE, words = listOf("sweet potato", "yam"), not = MADE + listOf("chip", "vermicelli", "noodle"))
    private val oats = slot(
        BREAKFAST, GRAINS,
        words = listOf("oats", "oatmeal", "rolled oat", "steel cut"),
        not = MADE + listOf("milk", "iced", "granola", "cluster", "cereal", "toasted", "square", "flour", "crisp", "crunch"),
    )
    private val flour = slot(
        BAKING,
        words = listOf("flour"),
        not = listOf("masa", "corn", "cassava", "cauliflower", "almond", "coconut", "chickpea", "rice", "tapioca", "potato", "arrowroot", "starch", "tortilla"),
    )
    private val pancakeMix = slot(BAKING, BREAKFAST, words = listOf("pancake mix", "waffle mix", "baking mix", "bisquick"), not = MADE)
    private val granola = slot(BREAKFAST, SNACKS, words = listOf("granola", "muesli"), not = listOf("bar", "bite"))
    private val pizzaBase = slot(BAKERY, BAKING, FROZEN, DELI, words = listOf("pizza dough", "pizza crust", "pizza base", "pizza shell")) or
        slot(BAKERY, words = listOf("naan", "flatbread", "pita"), not = listOf("chip", "cracker", "pizza", "sandwich", "pocket"))
    private val crackers = slot(
        SNACKS, BAKERY,
        words = listOf("cracker", "pita chip", "pita", "pretzel", "triscuit", "wheat thin"),
        not = listOf("graham", "crust", "pie", "roll", "filled", "sandwich", "cinnamon", "chocolate", "pocket"),
    )

    private val leafy = slot(
        PRODUCE,
        words = listOf("lettuce", "romaine", "spring mix", "greens", "arugula", "salad", "iceberg", "spinach", "kale", "mesclun"),
        not = listOf(
            "dressing", "potato salad", "pasta salad", "egg salad", "chicken salad", "tuna salad", "fruit salad", "macaroni salad", "ham salad",
            "lobster", "seafood", "crab", "shrimp", "topper", "topping", "crouton", "slaw", "pizza", "sandwich", "wrap", "bowl", "chip", "dip",
            "collard", "mustard", "turnip",
        ),
    )
    private val lettuce = slot(
        PRODUCE,
        words = listOf("lettuce", "romaine", "iceberg", "spring mix", "greens", "arugula"),
        not = listOf("collard", "mustard", "turnip", "dressing", "kit", "slaw", "bowl", "wrap"),
    )
    private val spinach = slot(PRODUCE, FROZEN, words = listOf("spinach", "kale"), not = MADE + listOf("dip", "artichoke", "souffle", "creamed", "pasta", "tortilla", "chip"))
    private val tomato = slot(
        PRODUCE,
        words = listOf("tomato", "roma", "heirloom"),
        not = MADE + listOf(
            "sauce", "paste", "dried", "diced", "crushed", "canned", "peeled", "stewed", "puree", "chili", "chile", "juice", "basil", "salsa", "ketchup",
        ),
    )
    private val tomatoCan = slot(
        CANNED, CONDIMENTS,
        words = listOf("tomato", "rotel"),
        not = MADE + listOf("ketchup", "juice", "paste", "spread", "dried", "alfredo", "pesto", "vodka", "olive", "mussel", "sardine", "clam", "bean"),
    ) or slot(
        PRODUCE,
        words = listOf("diced tomato", "crushed tomato", "canned tomato", "peeled tomato", "stewed tomato", "tomato sauce", "tomato puree", "fire roasted tomato"),
        not = MADE,
    )
    private val pastaSauce = slot(
        CANNED, CONDIMENTS, DELI,
        words = listOf("marinara", "pasta sauce", "spaghetti sauce", "tomato sauce", "alfredo", "pesto", "vodka sauce", "arrabbiata", "bolognese", "tomato basil"),
        not = listOf("mix", "soup", "skillet", "dinner", "kit", "meal", "bowl", "pizza", "ring", "seasoning", "dip", "chip", "cracker", "bean", "mussel", "sardine", "clam"),
    )
    private val pizzaSauce = slot(
        CANNED, CONDIMENTS,
        words = listOf("pizza sauce", "marinara", "tomato sauce", "pasta sauce"),
        not = listOf("mix", "soup", "alfredo", "pumpkin", "squash", "bean", "seasoning", "ring", "mussel", "sardine", "clam"),
    )
    private val salsa = slot(CONDIMENTS, CANNED, DELI, PRODUCE, words = listOf("salsa", "pico de gallo"), not = MADE + listOf("con queso", "chip", "seasoning", "mix"))
    private val onion = slot(
        PRODUCE, FROZEN,
        words = listOf("onion", "shallot", "scallion", "leek"),
        not = MADE + listOf("ring", "powder", "dip", "fried", "crispy", "toast", "salt", "flake", "jam", "sauce"),
    )
    private val peppers = slot(
        PRODUCE, FROZEN,
        words = listOf("bell pepper", "pepper", "jalapeno", "poblano"),
        not = MADE + listOf(
            "black pepper", "peppercorn", "flake", "cracked", "salt", "lemon pepper", "garlic pepper", "ground pepper", "chip", "popper", "potato",
            "rice", "chicken", "salami", "tomato", "jelly", "sauce", "steak", "jack", "seasoning", "ring", "pickled", "dip",
        ),
    )
    private val broccoli = slot(PRODUCE, FROZEN, words = listOf("broccoli"), not = MADE + listOf("rice", "slaw"))
    private val carrots = slot(PRODUCE, FROZEN, words = listOf("carrot"), not = MADE + listOf("juice", "dip"))
    private val celery = slot(PRODUCE, words = listOf("celery"), not = MADE + listOf("salt", "seed"))
    private val mushrooms = slot(PRODUCE, FROZEN, words = listOf("mushroom", "portobello", "bella", "shiitake", "cremini"), not = MADE + listOf("risotto", "sauce", "gravy"))
    private val zucchini = slot(PRODUCE, FROZEN, words = listOf("zucchini", "yellow squash", "summer squash", "courgette"), not = MADE + listOf("bread"))
    private val cucumber = slot(PRODUCE, words = listOf("cucumber"), not = MADE + listOf("pickle"))
    private val avocado = slot(PRODUCE, FRUIT, DELI, words = listOf("avocado", "guacamole"), not = MADE + listOf("oil", "chip", "mix", "ranch", "dressing", "mayo"))
    private val garlic = slot(
        PRODUCE, SPICES, CONDIMENTS,
        words = listOf("garlic"),
        not = MADE + listOf(
            "powder", "salt", "bread", "sauce", "vinaigrette", "dressing", "salsa", "marinade", "aioli", "mustard", "mayo", "hummus", "potato",
            "steak", "spread", "butter", "oil", "pickle", "olive", "seasoning", "pepper", "herb", "parmesan",
        ),
    )
    private val basil = slot(PRODUCE, SPICES, words = listOf("basil"), not = MADE + listOf("tomato", "chicken", "ravioli", "cheese", "marinade", "pesto", "sauce", "mozzarella"))
    private val lemon = slot(PRODUCE, FRUIT, words = listOf("lemon", "lime"), not = NOT_FRUIT + listOf("potato", "peel", "curd"))
    private val stirFryVeg = slot(
        PRODUCE, FROZEN,
        words = listOf(
            "broccoli", "bell pepper", "pepper", "carrot", "snap pea", "snow pea", "cabbage", "bok choy", "mushroom", "zucchini",
            "green bean", "edamame", "stir fry", "asian vegetable", "baby corn", "water chestnut",
        ),
        not = MADE + listOf(
            "black pepper", "cracked", "chip", "salt", "lettuce", "iceberg", "burger", "rice", "noodle", "dip", "jelly", "sauce", "potato", "popper",
            "jack", "seasoning", "ring", "pickled", "juice", "slaw",
        ),
    )
    private val roastVeg = slot(
        PRODUCE, FROZEN,
        words = listOf(
            "potato", "carrot", "broccoli", "brussels sprout", "brussel sprout", "cauliflower", "bell pepper", "zucchini", "squash", "asparagus",
            "green bean", "parsnip", "beet",
        ),
        not = MADE + listOf("chip", "fried", "riced", "dip", "juice", "pickled", "hash brown", "wedge", "skin", "slaw", "noodle"),
    )
    private val soupVeg = slot(
        PRODUCE, FROZEN,
        words = listOf("carrot", "celery", "onion", "potato", "mixed vegetable", "peas"),
        not = MADE + listOf("chip", "ring", "fried", "crispy", "wedge", "burger", "hash brown", "juice", "dip", "skin", "powder"),
    )
    private val fruit = slot(FRUIT, not = NOT_FRUIT + listOf("lemon", "lime", "avocado", "guacamole", "tomato"))
    private val berries = slot(FRUIT, FROZEN, PRODUCE, words = listOf("strawberry", "blueberry", "raspberry", "blackberry", "berry"), not = NOT_FRUIT)
    private val smoothieFruit = berries or slot(
        FRUIT, FROZEN, PRODUCE,
        words = listOf("banana", "mango", "peach", "pineapple", "cherry", "mixed fruit"),
        not = NOT_FRUIT + listOf("tomato"),
    )
    private val banana = slot(FRUIT, PRODUCE, words = listOf("banana"), not = NOT_FRUIT + listOf("bread"))
    private val apples = slot(
        FRUIT, PRODUCE,
        words = listOf("apple", "honeycrisp", "gala", "fuji", "granny smith"),
        not = NOT_FRUIT + listOf("cider", "tray", "blend", "unsweetened", "multi fruit"),
    )

    private val mayo = slot(CONDIMENTS, words = listOf("mayo", "mayonnaise", "miracle whip", "aioli"), not = listOf("mustard"))
    private val hummus = slot(words = listOf("hummus"), not = MADE)
    private val broth = slot(CANNED, CONDIMENTS, SPICES, words = listOf("broth", "stock", "bouillon"), not = MADE + listOf("noodle", "mix"))
    private val coconutMilk = slot(CANNED, words = listOf("coconut milk", "coconut cream"))
    private val curry = slot(CONDIMENTS, SPICES, CANNED, words = listOf("curry", "tikka", "masala", "korma"), not = MADE + listOf("noodle", "chicken", "rice"))
    private val soySauce = slot(CONDIMENTS, words = listOf("soy sauce", "teriyaki", "stir fry sauce", "hoisin", "tamari"), not = listOf("wing", "jerky", "chip"))
    private val peanutButter = slot(
        CONDIMENTS, BREAKFAST, BAKING, CANNED,
        words = listOf("peanut butter", "almond butter"),
        not = MADE + listOf(
            "cup", "granola", "wafer", "dipper", "cracker", "corn", "pretzel", "protein", "cereal", "filled", "fudge", "chip", "egg", "oatmeal",
            "morsel", "crunch",
        ),
    )

    // ---- meals: main ingredients, then extras

    private val IDEAS = listOf(
        Idea("Omelette", "🍳", listOf(eggs), listOf(cheese, spinach, peppers, onion, mushrooms, ham, tomato), minExtras = 1),
        Idea("Breakfast burritos", "🌯", listOf(eggs, tortillas), listOf(cheese, sausage or bacon, potatoes or hashBrowns, salsa, peppers)),
        Idea("Breakfast hash", "🥔", listOf(potatoes or hashBrowns, eggs), listOf(sausage or bacon, peppers, onion, cheese)),
        Idea("French toast", "🍞", listOf(bread, eggs, milk), listOf(berries, banana, butter)),
        Idea("Pancakes", "🥞", listOf(pancakeMix or flour, eggs), listOf(milk, berries, banana, butter)),
        Idea("Yogurt parfait", "🍓", listOf(yogurt), listOf(berries, granola, banana), minExtras = 1),
        Idea("Smoothie", "🥤", listOf(smoothieFruit, yogurt or milk), listOf(spinach, peanutButter, oats)),
        Idea("Oatmeal", "🥣", listOf(oats), listOf(banana, berries, apples, peanutButter, milk), minExtras = 1),
        Idea("Grilled cheese", "🧀", listOf(bread, cheese), listOf(tomato, ham, butter)),
        Idea("Sandwiches", "🥪", listOf(bread or buns, deliMeat), listOf(cheese, lettuce, tomato, mayo)),
        Idea("BLTs", "🥓", listOf(bacon, bread), listOf(lettuce, tomato, mayo), minExtras = 1),
        Idea("Quesadillas", "🫓", listOf(tortillas, cheese), listOf(chicken, beans, peppers, onion, salsa, sourCream)),
        Idea("Tacos", "🌮", listOf(tortillas, ground or chicken or fish or shrimp or beans), listOf(cheese, lettuce, tomato, salsa, sourCream, avocado, onion)),
        Idea("Nachos", "🧀", listOf(chips, cheese), listOf(beans, ground, salsa, sourCream, peppers, avocado)),
        Idea("Chili", "🌶️", listOf(ground or beans, tomatoCan), listOf(beans, onion, peppers, cheese, sourCream)),
        Idea("Burgers", "🍔", listOf(ground, buns), listOf(cheese, lettuce, tomato, onion)),
        Idea("Pasta with sauce", "🍝", listOf(pasta, pastaSauce), listOf(ground or sausage or chicken, spinach, mushrooms, zucchini, parmesan or mozzarella, onion, garlic)),
        Idea("Mac and cheese", "🧀", listOf(pasta, cheese, milk), listOf(bacon or ham, broccoli, butter)),
        Idea("Stir-fry", "🥢", listOf(chicken or steak or pork or shrimp or tofu, stirFryVeg), listOf(rice or noodles, soySauce, garlic, onion)),
        Idea("Fried rice", "🍚", listOf(rice, eggs), listOf(stirFryVeg, ham or chicken or shrimp, soySauce, onion), minExtras = 1),
        Idea("Rice bowls", "🍚", listOf(rice, chicken or steak or fish or tofu or beans or shrimp), listOf(avocado, broccoli, peppers, cucumber, salsa, soySauce)),
        Idea("Sheet-pan chicken and vegetables", "🍗", listOf(chicken, roastVeg), listOf(roastVeg, onion, garlic, lemon)),
        Idea("Baked fish", "🐟", listOf(fish), listOf(roastVeg, rice, lemon, garlic, butter), minExtras = 1),
        Idea("Shrimp pasta", "🍤", listOf(shrimp, pasta), listOf(garlic, butter, lemon, spinach, tomato, parmesan)),
        Idea("Soup", "🍲", listOf(broth, soupVeg), listOf(chicken or beans, pasta or noodles or rice, soupVeg, soupVeg)),
        Idea("Curry", "🍛", listOf(chicken or tofu or chickpeas or shrimp, coconutMilk or curry), listOf(rice, onion, peppers, spinach, potatoes)),
        Idea("Baked potatoes", "🥔", listOf(potatoes), listOf(cheese, sourCream, bacon, broccoli, butter), minExtras = 1),
        Idea("Loaded sweet potatoes", "🍠", listOf(sweetPotatoes), listOf(beans, cheese, sourCream, butter), minExtras = 1),
        Idea("Steak and potatoes", "🥩", listOf(steak), listOf(potatoes, roastVeg, butter, garlic), minExtras = 1),
        Idea("Pork and roast vegetables", "🍖", listOf(pork), listOf(roastVeg, apples, potatoes), minExtras = 1),
        Idea("Sausage and peppers", "🌭", listOf(sausage, peppers or onion), listOf(buns, onion, potatoes)),
        Idea("Big salad", "🥗", listOf(leafy), listOf(tomato, cucumber, carrots, peppers, cheese, chicken, avocado, onion), minExtras = 1),
        Idea("Pizza", "🍕", listOf(pizzaBase, mozzarella or cheese, pizzaSauce), listOf(pepperoni, sausage, peppers, mushrooms, onion, spinach)),
        Idea("Caprese salad", "🍅", listOf(mozzarella, tomato), listOf(basil, bread)),
        Idea("Hummus plate", "🥕", listOf(hummus), listOf(carrots, cucumber, peppers, celery, crackers), minExtras = 1),
        Idea("Tuna salad", "🐟", listOf(tuna, mayo), listOf(bread, celery, onion, cheese)),
        Idea("Egg salad sandwiches", "🥚", listOf(boiledEggs or eggs, mayo, bread)),
        Idea("Banana bread", "🍌", listOf(banana, flour, eggs), listOf(butter)),
        Idea("Fruit salad", "🍉", listOf(fruit, fruit), listOf(fruit, yogurt)),
    )
}
