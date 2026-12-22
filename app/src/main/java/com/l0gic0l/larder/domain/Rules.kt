package com.l0gic0l.larder.domain

/**
 * Offline knowledge used before (or instead of) the language model:
 *  - common receipt abbreviations -> words
 *  - keyword -> category rules
 *
 * Kept deliberately plain: a lookup table is predictable and instant.
 */
object Abbreviations {
    private val map: Map<String, String> = mapOf(
        // dairy / eggs
        "MLK" to "milk", "MILK" to "milk", "WHL" to "whole", "WHOLE" to "whole", "SKM" to "skim", "2PCT" to "2%",
        "CHS" to "cheese", "CHSE" to "cheese", "CHEES" to "cheese", "SHRD" to "shredded", "SHRED" to "shredded",
        "MOZZ" to "mozzarella", "MOZZAR" to "mozzarella", "CHED" to "cheddar", "CHDR" to "cheddar", "PARM" to "parmesan",
        "AMER" to "american", "SWS" to "swiss", "PROV" to "provolone", "CRM" to "cream", "SR" to "sour",
        "YOG" to "yogurt", "YOGRT" to "yogurt", "YGRT" to "yogurt", "GRK" to "greek", "BTR" to "butter", "BUTR" to "butter",
        "MARG" to "margarine", "EGG" to "eggs", "EGGS" to "eggs", "LG" to "large", "XL" to "extra large", "DZ" to "dozen",
        "HALF&HALF" to "half and half", "HNH" to "half and half", "CRMR" to "creamer", "CTG" to "cottage",
        // meat / seafood
        "CHKN" to "chicken", "CHIX" to "chicken", "CKN" to "chicken", "CHK" to "chicken", "BRST" to "breast", "BNLS" to "boneless",
        "SKNLS" to "skinless", "THGH" to "thigh", "THGHS" to "thighs", "DRMSTK" to "drumstick", "WNG" to "wings",
        "GRND" to "ground", "GRD" to "ground", "GR" to "ground", "BF" to "beef", "BEEF" to "beef", "STK" to "steak",
        "PRK" to "pork", "CHP" to "chop", "BCN" to "bacon", "SSG" to "sausage", "SAUS" to "sausage",
        "TRKY" to "turkey", "TKY" to "turkey", "HM" to "ham", "SLCD" to "sliced", "SLC" to "sliced", "SAL" to "salmon",
        "SLMN" to "salmon", "SHRMP" to "shrimp", "TLPA" to "tilapia", "TUNA" to "tuna", "HOTDOG" to "hot dogs",
        "FRANKS" to "hot dogs", "PEPP" to "pepperoni", "PPRONI" to "pepperoni", "DELI" to "deli",
        // produce
        "BAN" to "bananas", "BANANA" to "bananas", "BANANAS" to "bananas", "APPL" to "apples", "APL" to "apples",
        "STRWB" to "strawberries", "STRAWB" to "strawberries", "BLUEB" to "blueberries", "BLBRY" to "blueberries",
        "RASPB" to "raspberries", "GRP" to "grapes", "GRAPE" to "grapes", "AVO" to "avocado", "AVOC" to "avocado",
        "TOM" to "tomatoes", "TOMS" to "tomatoes", "TMTO" to "tomatoes", "ONN" to "onion", "ONI" to "onion", "ONIONS" to "onion",
        "POT" to "potatoes", "POTS" to "potatoes", "POTATO" to "potatoes", "RSST" to "russet", "SWT" to "sweet",
        "LETT" to "lettuce", "LTTC" to "lettuce", "ROM" to "romaine", "ROMN" to "romaine", "SPIN" to "spinach",
        "SPNCH" to "spinach", "BROC" to "broccoli", "BRCLI" to "broccoli", "CARR" to "carrots", "CRRT" to "carrots",
        "CUC" to "cucumber", "CUKE" to "cucumber", "PEPR" to "pepper", "PPR" to "pepper", "BELL" to "bell",
        "CELRY" to "celery", "CEL" to "celery", "GRLC" to "garlic", "GARL" to "garlic", "LMN" to "lemon", "LIM" to "lime",
        "ORG" to "organic", "ORGNC" to "organic", "OG" to "organic", "PROD" to "produce", "MUSH" to "mushrooms",
        "MSHRM" to "mushrooms", "ZUC" to "zucchini", "CLMNT" to "clementines", "ORNG" to "oranges", "PCH" to "peaches",
        "SALAD" to "salad", "SLD" to "salad", "KIT" to "kit",
        // bakery / grains
        "BRD" to "bread", "BRED" to "bread", "WHT" to "wheat", "WW" to "whole wheat", "BUNS" to "buns", "BGL" to "bagels",
        "BAGL" to "bagels", "TORT" to "tortillas", "TRTLA" to "tortillas", "TORTL" to "tortillas", "MUFF" to "muffins",
        "ENG" to "english", "CRSNT" to "croissants", "RCE" to "rice", "RICE" to "rice", "PSTA" to "pasta", "SPAG" to "spaghetti",
        "SPGHT" to "spaghetti", "MAC" to "macaroni", "NOODL" to "noodles", "OATS" to "oats", "OATML" to "oatmeal",
        "CRL" to "cereal", "CER" to "cereal", "GRNL" to "granola", "FLR" to "flour", "FLOUR" to "flour", "SGR" to "sugar",
        "SUGR" to "sugar", "BRN" to "brown", "PWDR" to "powder", "BKG" to "baking",
        // pantry
        "SCE" to "sauce", "SAU" to "sauce", "SAUC" to "sauce", "MAYO" to "mayonnaise", "KETCH" to "ketchup", "KTCHP" to "ketchup",
        "MUST" to "mustard", "MSTRD" to "mustard", "DRSG" to "dressing", "DRSNG" to "dressing", "RANCH" to "ranch",
        "PB" to "peanut butter", "PNT" to "peanut", "JLY" to "jelly", "JAM" to "jam", "HNY" to "honey", "SYRP" to "syrup",
        "GF" to "gluten free", "SYR" to "syrup", "SLSA" to "salsa", "BNS" to "beans", "BEAN" to "beans", "SOUP" to "soup", "SP" to "soup",
        "BRTH" to "broth", "STCK" to "stock", "CND" to "canned", "VEG" to "vegetables", "VEGG" to "vegetables",
        "OIL" to "oil", "OLV" to "olive", "EVOO" to "extra virgin olive oil", "VNGR" to "vinegar", "VIN" to "vinegar",
        "SLT" to "salt", "PEPPR" to "pepper", "SEAS" to "seasoning", "SSNG" to "seasoning", "CINN" to "cinnamon",
        // snacks / drinks
        "CHPS" to "chips", "CHIP" to "chips", "TORTCHP" to "tortilla chips", "PRTZL" to "pretzels", "CRKR" to "crackers",
        "CRKRS" to "crackers", "COOK" to "cookies", "CKIE" to "cookies", "CKIES" to "cookies", "CHOC" to "chocolate",
        "CNDY" to "candy", "POPCRN" to "popcorn", "NUTS" to "nuts", "ALMND" to "almonds", "BAR" to "bars", "BARS" to "bars",
        "ICE" to "ice", "ICECRM" to "ice cream", "NUGG" to "nuggets", "NUGGETS" to "nuggets", "NUG" to "nuggets", "IC" to "ice cream", "FRZ" to "frozen", "FRZN" to "frozen", "PIZ" to "pizza",
        "PZA" to "pizza", "WFL" to "waffles", "JCE" to "juice", "JC" to "juice", "OJ" to "orange juice", "LMNDE" to "lemonade",
        "SDA" to "soda", "WTR" to "water", "SPRKL" to "sparkling", "SELTZ" to "seltzer", "CFE" to "coffee", "COFF" to "coffee",
        "K-CUP" to "coffee pods", "KCUP" to "coffee pods", "TEA" to "tea", "BEER" to "beer", "WINE" to "wine",
        // household
        "TP" to "toilet paper", "BATH" to "bath", "TISS" to "tissue", "TWL" to "towels",
        "TOWL" to "towels", "NAPK" to "napkins", "DETRG" to "detergent", "DTRGNT" to "detergent", "LNDRY" to "laundry",
        "DISH" to "dish", "SOAP" to "soap", "BLCH" to "bleach", "CLNR" to "cleaner", "WIPES" to "wipes", "SPNG" to "sponge",
        "TRASH" to "trash", "BAGS" to "bags", "FOIL" to "foil", "ZIPLK" to "zipper bags", "SHMP" to "shampoo",
        "COND" to "conditioner", "TPST" to "toothpaste", "TTHPST" to "toothpaste", "DEOD" to "deodorant",
        "LOTN" to "lotion", "RAZR" to "razor", "DIAP" to "diapers", "DIAPR" to "diapers", "BATT" to "batteries",
        "BTRY" to "batteries", "BLB" to "bulb", "LED" to "led",
    )

    /** Uppercase, split on non-alphanumerics, expand known abbreviations. */
    private val phrases = listOf(
        Regex("\\bP(?:A)?PE?R\\s*TO?WE?LS?\\b") to "PAPER TOWELS",
        Regex("\\bBATH\\s*TISS\\w*") to "TOILET PAPER",
        Regex("\\bTOIL\\w*\\s*PA?PE?R\\b") to "TOILET PAPER",
        Regex("\\bHALF\\s*&\\s*HALF\\b") to "HNH",
        Regex("\\bTORT\\w*\\s*CHI?PS?\\b") to "TORTILLA CHIPS",
    )

    fun expand(raw: String): String {
        var text = raw.uppercase()
        for ((re, rep) in phrases) text = re.replace(text, rep)
        val tokens = tokenize(text)
        return tokens.joinToString(" ") { map[it] ?: it.lowercase() }
    }

    /** Every token is a known abbreviation, a size/number, or a common full word: the expansion can be trusted. */
    fun fullyKnown(raw: String): Boolean {
        var text = raw.uppercase()
        for ((re, rep) in phrases) text = re.replace(text, rep)
        val toks = tokenize(text)
        fun plain(w: String) = w in plainWords || w.removeSuffix("s") in plainWords || w.removeSuffix("es") in plainWords
        return toks.isNotEmpty() && toks.all { t -> t in map || t.any(Char::isDigit) || plain(t.lowercase()) }
    }

    /** True for a whole word (not an abbreviation) of 3+ letters, plurals included. */
    fun isPlainWord(w: String): Boolean {
        val l = w.lowercase()
        return listOf(l, l.removeSuffix("s"), l.removeSuffix("es")).any { it.length >= 3 && it in plainWords }
    }

    /** True for a known receipt abbreviation or a plain word (plural forms included). */
    fun isWord(w: String): Boolean {
        val l = w.lowercase()
        return w.uppercase() in map || l in plainWords || l.removeSuffix("s") in plainWords || l.removeSuffix("es") in plainWords
    }

    /** Full words that show up unabbreviated on receipts. */
    private val plainWords: Set<String> by lazy {
        map.values.flatMap { it.split(' ') }.toSet() + CategoryRules.vocabulary + setOf(
            "organic", "fresh", "large", "small", "family", "pack", "value", "original", "mini", "baby", "flat", "leaf",
            "peeled", "whole", "sliced", "shredded", "diced", "chopped", "assorted", "gourmet", "medley", "sweet", "red",
            "green", "yellow", "white", "golden", "plain", "classic", "natural", "seedless", "boneless", "skinless",
        )
    }

    fun tokenize(raw: String): List<String> =
        raw.uppercase().split(Regex("[^A-Z0-9%&.]+")).map { it.trim('.') }.filter { it.isNotBlank() }
}

object CategoryRules {
    /** Every word the rules below recognise: they're real words, not receipt abbreviations. */
    val vocabulary: Set<String> by lazy {
        rules.flatMap { (re, _) -> Regex("[a-z]{3,}").findAll(re.pattern.replace("(?:", " ")).map { it.value }.toList() }.toSet() - setOf("bes")
    }

    /** Ordered: first matching rule wins, so specific phrases come before generic words. */
    private val rules: List<Pair<Regex, Category>> = listOf(
        "bag fee|bottle deposit|deposit|crv|bag charge|coupon|discount|savings" to Category.FEE,
        "dog food|cat food|kibble|cat litter|litter" to Category.PET_FOOD,
        "dog|cat|pet|chew|treats for" to Category.PET_SUPPLIES,
        "baby food|puree|formula" to Category.BABY_FOOD,
        "diaper|baby wipes|pacifier" to Category.BABY,
        "ice cream|frozen|pizza|waffles|fries|nuggets|popsicle" to Category.FROZEN,
        "hummus|guacamole|dip|fresh salsa|tzatziki" to Category.DELI,
        "peanut butter|almond butter|jam|jelly|honey|syrup|ketchup|mustard|mayonnaise|dressing|salsa|sauce|ranch|pesto|hummus|dip" to Category.CONDIMENTS,
        "cheese|mozzarella|cheddar|parmesan|provolone|swiss|feta|brie" to Category.CHEESE,
        "eggs|egg" to Category.EGGS,
        "milk|yogurt|butter|cream|creamer|half and half|cottage|kefir|margarine" to Category.DAIRY,
        "chicken|turkey|poultry|wings|drumstick|thigh" to Category.POULTRY,
        "salmon|shrimp|tilapia|tuna steak|cod|fish|seafood|crab" to Category.SEAFOOD,
        "beef|steak|pork|bacon|sausage|ham|lamb|ground|chop|ribs|brisket|hot dogs|bratwurst" to Category.MEAT,
        "deli|pepperoni|salami|lunch meat|rotisserie|sandwich|prepared|sushi" to Category.DELI,
        "bananas|apples|strawberries|blueberries|raspberries|grapes|oranges|clementines|lemon|lime|peaches|pears|mango|pineapple|melon|watermelon|berries|cherries|kiwi|avocado" to Category.FRUIT,
        "lettuce|romaine|spinach|broccoli|carrots|cucumber|pepper|celery|onion|garlic|potatoes|tomatoes|mushrooms|zucchini|salad|kale|cabbage|produce|vegetables|corn on|herbs|cilantro|green beans" to Category.PRODUCE,
        "tortilla chips|potato chips|pita chips|chips and" to Category.SNACKS,
        "bread|buns|bagels|tortillas|muffins|croissants|rolls|english|cake|donut|pie" to Category.BAKERY,
        "rice|pasta|spaghetti|macaroni|noodles|quinoa|couscous|lentils" to Category.GRAINS,
        "cereal|oats|oatmeal|granola|pancake|breakfast" to Category.BREAKFAST,
        "flour|sugar|baking|yeast|vanilla|cocoa|chocolate chips|frosting" to Category.BAKING,
        "salt|seasoning|cinnamon|paprika|cumin|spice|oregano|basil" to Category.SPICES,
        "oil|vinegar|cooking spray" to Category.OILS,
        "beans|soup|broth|stock|canned|tomato paste|diced tomatoes|tuna|chili|applesauce|apple sauce|fruit cups|mandarin oranges" to Category.CANNED,
        "coffee|tea|espresso|coffee pods" to Category.COFFEE_TEA,
        "beer|wine|vodka|whiskey|seltzer hard|cider hard" to Category.ALCOHOL,
        "juice|soda|water|sparkling|seltzer|lemonade|drink|gatorade|kombucha" to Category.BEVERAGES,
        "chips|pretzels|crackers|cookies|chocolate|candy|popcorn|popz|nuts|almonds|bars|snack|gummies|trail mix|oreo" to Category.SNACKS,
        "toilet paper|paper towels|napkins|tissue|foil|plastic wrap|parchment|zipper bags|trash|bags|plates|cups|qt gal bag|quart gallon bag|gallon bag|quart bag|storage bag|freezer bag|sandwich bag|zipper bag" to Category.PAPER,
        "detergent|laundry|dish|bleach|cleaner|wipes|sponge|dryer sheets|fabric softener|disinfect" to Category.CLEANING,
        "shampoo|conditioner|toothpaste|toothbrush|deodorant|lotion|razor|soap|body wash|floss|sunscreen|cosmetic|makeup" to Category.PERSONAL_CARE,
        "vitamin|ibuprofen|acetaminophen|tylenol|advil|allergy|bandage|cough|medicine|antacid|first aid" to Category.HEALTH,
        "batteries|charger|cable|usb|hdmi|headphones|earbuds|speaker|phone|tablet|laptop|tv|monitor|keyboard|mouse|led|bulb" to Category.ELECTRONICS,
        "blender|toaster|microwave|air fryer|vacuum|kettle|coffee maker|heater|fan|mixer" to Category.APPLIANCES,
        "pan|pot|skillet|knife|spatula|cutting board|bakeware|utensil|mug|glass|bowl|storage container" to Category.KITCHENWARE,
        "drill|screw|nail|hammer|wrench|tape|saw|plier|glue|paint|tool|bit set" to Category.TOOLS,
        "plant|seed|soil|mulch|hose|garden|planter|fertilizer" to Category.GARDEN,
        "motor oil|wiper|antifreeze|car|tire" to Category.AUTOMOTIVE,
        "shirt|pants|socks|shoes|jacket|hoodie|leggings|underwear|hat|gloves" to Category.CLOTHING,
        "toy|lego|puzzle|game|doll|plush" to Category.TOYS,
        "pen|pencil|notebook|paper ream|stapler|marker|binder" to Category.OFFICE,
        "pillow|blanket|towel|rug|curtain|candle|frame|lamp|sheet set|duvet|basket" to Category.HOME,
        "dumbbell|yoga|ball|bike|fitness" to Category.SPORTS,
    ).map { (pattern, cat) -> Regex("\\b(?:$pattern)(?:s|es)?\\b") to cat }

    fun categorize(expandedText: String): Category? {
        val t = " " + expandedText.lowercase() + " "
        return rules.firstOrNull { it.first.containsMatchIn(t) }?.second
    }
}
