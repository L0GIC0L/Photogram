package com.l0gic0l.larder.domain

/**
 * Open Food Facts category tags to Larder categories. The same rules build the bundled catalogues
 * (tools/build_catalog.py), so a product looked up online lands where the offline one would.
 */
object OffCategories {
    private fun word(p: String) = Regex("(?:^|-)(?:$p)(?=-|$)")

    /** Checked against every tag first: these decide storage whatever the food is. */
    private val first = listOf(
        "pet-foods?|dog-foods?|cat-foods?|pet-treats?" to Category.PET_FOOD,
        "baby-foods?|infant-[a-z-]+" to Category.BABY_FOOD,
        "(?<!non-)alcoholic-beverages?|wines?|beers?|spirits?" to Category.ALCOHOL,
        "frozen(?:-[a-z]+)*|ice-creams?|sorbets?|gelatos?|popsicles?" to Category.FROZEN,
        "canned(?:-[a-z]+)*|soups?|broths?" to Category.CANNED,
        "peanut-butters?|nut-butters?|almond-butters?|seed-butters?|apple-butters?" to Category.CONDIMENTS,
        "jerky|jerkies|dried-meats?|meat-snacks?" to Category.SNACKS,
    ).map { (p, c) -> word(p) to c }

    /** Then the head noun of the most specific tag decides: the last word wins ("butter-cookies" are cookies). */
    private val heads = listOf(
        "pizzas?" to Category.FROZEN,
        "cheeses?|cheese-spreads?|cream-cheese-spreads?" to Category.CHEESE,
        "eggs?" to Category.EGGS,
        "yogurts?|yoghurts?|milks?|buttermilks?|butters?|ghee|creams?|creamers?|dairies|dairy|kefirs?|cheesecakes?" to Category.DAIRY,
        "sausages?|bacons?|hams?|hot-dogs?|salamis?|pepperonis?|deli|prepared-meats?|cold-cuts?|lunch-meats?|andouilles?|bratwursts?" to Category.DELI,
        "pasta-salads?|potato-salads?|chicken-salads?|egg-salads?|tuna-salads?|macaroni-salads?|coleslaws?" to Category.DELI,
        "chickens?|turkeys?|poultry|poultries" to Category.POULTRY,
        "fish|fishes|seafoods?|shrimps?|salmons?|tunas?" to Category.SEAFOOD,
        "meats?|beefs?|porks?|steaks?|ground-beefs?" to Category.MEAT,
        "hummus|dips?|guacamoles?" to Category.DELI,
        "salsas?|spreads?|sauces?|condiments?|ketchups?|mustards?|mayonnaises?|dressings?|jams?|honeys?|syrups?" to Category.CONDIMENTS,
        "breads?|bakery|bakeries|tortillas?|bagels?|buns?|muffins?|pastry|pastries|cakes?|croissants?|donuts?|doughnuts?|rolls?|fritters?|danish|danishes|pies?|scones?" to Category.BAKERY,
        "pastas?|rices?|grains?|noodles?|quinoas?" to Category.GRAINS,
        "cereals?|breakfasts?|oats?|oatmeals?|granolas?|pancakes?|waffles?" to Category.BREAKFAST,
        "flours?|sugars?|baking|cocoas?" to Category.BAKING,
        "spices?|seasonings?|salts?|herbs?" to Category.SPICES,
        "oils?|vinegars?" to Category.OILS,
        "beans?|legumes?" to Category.CANNED,
        "coffees?|teas?" to Category.COFFEE_TEA,
        "beverages?|juices?|sodas?|waters?|drinks?" to Category.BEVERAGES,
        "chocolates?|candy|candies|confectionery|confectioneries|snacks?|chips?|crackers?|cookies?|biscuits?|nuts?|popcorns?|pretzels?|bars?|sweets?|truffles?" to Category.SNACKS,
        "fruits?|apples?|bananas?|berries|grapes?|oranges?" to Category.FRUIT,
        "vegetables?|salads?|produce|potatoes|potato|lettuces?|onions?|tomatoes|tomato" to Category.PRODUCE,
        "meals?|dishes|sandwiches|sandwich|lasagnas?|lasagne|burritos?|enchiladas?" to Category.DELI,
    ).map { (p, c) -> word(p) to c }
    private val poultry = word("chickens?|turkeys?|poultry|poultries")

    private fun slug(t: String) = t.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')

    /** [tags] as Open Food Facts gives them ("en:greek-style-yogurts"), least specific first. */
    fun categorize(tags: List<String>, name: String): Category? {
        val ts = tags.map { slug(it.substringAfter(':')) }
        val n = slug(name)
        // Tags when there are any; a product without them only has its name to go on.
        for ((r, c) in first) if (ts.any { r.containsMatchIn(it) } || (ts.isEmpty() && r.containsMatchIn(n))) return c
        for (t in ts.asReversed()) head(t)?.let { return it }
        return head(n)
    }

    private fun head(t: String): Category? {
        // "beef-sliced-in-oyster-sauce" is beef; "pasta-with-tomato-sauce" is pasta.
        for (sep in listOf("-in-", "-with-")) if (sep in t) head(t.substringBefore(sep))?.let { return it }
        var bestEnd = -1
        var best: Category? = null
        heads.forEach { (r, c) ->
            // The latest-ending word wins; on a tie, the earlier rule.
            r.findAll(t).forEach { m -> if (m.range.last + 1 > bestEnd) { bestEnd = m.range.last + 1; best = c } }
        }
        // "chicken-leg-meat" is poultry.
        return if (best == Category.MEAT && poultry.containsMatchIn(t)) Category.POULTRY else best
    }
}
