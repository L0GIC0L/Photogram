package com.l0gic0l.larder.domain

import java.util.Locale

/** How long a store takes most things back. null [mostDays] means no general time limit (Costco, Sam's Club). */
data class ReturnPolicy(
    val mostDays: Int?,
    val electronicsDays: Int? = null,
    /** The store's own brands, if it gives them longer (Target: a year). */
    val ownBrandDays: Int? = null,
)

/** A store chain: how to recognise its receipts, the house brands it prints as initials, and its catalogue. */
data class StoreInfo(
    val key: String,
    val name: String,
    /** Text that identifies the chain anywhere on a receipt (whole words, any case, apostrophes ignored). */
    val signs: List<String>,
    /** Weaker signs that only count near the top of the receipt ("GIANT" could be a product name). */
    val headSigns: List<String> = emptyList(),
    /** House brands as printed at the start of a receipt line: abbreviation -> brand. */
    val brands: Map<String, String> = emptyMap(),
    /** Bundled catalogue (assets), built from Open Food Facts. */
    val catalog: String? = null,
    /** Receipts print near-full product names, so catalogue matches can be trusted more. */
    val readableNames: Boolean = false,
    val returns: ReturnPolicy? = null,
) {
    /** Return window for an item of [category] (and [brand]) bought here; null when there is no deadline to track. */
    fun returnDays(category: Category, brand: String = ""): Int? {
        val base = category.returnDays ?: return null
        val p = returns ?: return base
        val electronics = category == Category.ELECTRONICS || category == Category.APPLIANCES
        if (p.ownBrandDays != null && brand.isNotBlank() && brands.values.any { it.equals(brand, ignoreCase = true) }) return p.ownBrandDays
        return if (electronics) p.electronicsDays ?: p.mostDays else p.mostDays
    }
}

object Stores {
    private val krogerBrands = mapOf(
        "KRO" to "Kroger", "KROG" to "Kroger", "KROGER" to "Kroger", "PS" to "Private Selection", "PRIV" to "Private Selection",
        "ST" to "Simple Truth", "STO" to "Simple Truth Organic", "SIMPLE" to "Simple Truth", "HF" to "Heritage Farm", "BIGK" to "Big K",
    )

    val all: List<StoreInfo> = listOf(
        StoreInfo(
            "aldi", "Aldi", listOf("ALDI", "ALDI.US", "ALDI US"),
            brands = mapOf(
                "SN" to "Simply Nature", "SS" to "Specially Selected", "FF" to "Friendly Farms", "HF" to "Happy Farms",
                "LF" to "L'oven Fresh", "LOF" to "L'oven Fresh", "MC" to "Mama Cozzi's", "PSD" to "Park Street Deli",
                "AF" to "Appleton Farms", "KW" to "Kirkwood", "KIRK" to "Kirkwood", "NA" to "Never Any!", "CC" to "Chef's Cupboard",
                "BC" to "Baker's Corner", "SG" to "Southern Grove", "SC" to "Season's Choice", "MV" to "Millville",
                "CLAN" to "Clancy's", "BAR" to "Barissimo", "EG" to "Earthly Grains", "FA" to "Fit & Active",
            ),
            catalog = "catalog_aldi_us.json", readableNames = true,
        ),
        // Before Walmart: Sam's Club receipts can mention Walmart.
        StoreInfo(
            "samsclub", "Sam's Club", listOf("SAMS CLUB", "SAMSCLUB", "SAMSCLUB.COM"),
            brands = mapOf("MM" to "Member's Mark", "MMARK" to "Member's Mark"),
            catalog = "catalog_samsclub.json", returns = ReturnPolicy(mostDays = null, electronicsDays = 90),
        ),
        StoreInfo(
            "walmart", "Walmart",
            listOf("WALMART", "WAL-MART", "WAL MART", "WAL*MART", "WALMART.COM", "SAVE MONEY. LIVE BETTER", "SAVE MONEY LIVE BETTER"),
            brands = mapOf(
                "GV" to "Great Value", "EQ" to "Equate", "MS" to "Mainstays", "MKTSD" to "Marketside", "MKTSIDE" to "Marketside",
                "MRKTSD" to "Marketside", "MARKETSIDE" to "Marketside", "FG" to "Freshness Guaranteed", "PC" to "Parent's Choice",
                "ONN" to "onn.",
            ),
            catalog = "catalog_walmart.json", returns = ReturnPolicy(mostDays = 90, electronicsDays = 30),
        ),
        StoreInfo(
            "costco", "Costco", listOf("COSTCO", "COSTCO WHOLESALE", "COSTCO.COM"),
            brands = mapOf("KS" to "Kirkland Signature", "KIRK" to "Kirkland Signature", "KIRKLAND" to "Kirkland Signature"),
            catalog = "catalog_costco.json", returns = ReturnPolicy(mostDays = null, electronicsDays = 90),
        ),
        StoreInfo(
            "target", "Target",
            listOf("TARGET", "TARGET.COM", "EXPECT MORE. PAY LESS", "EXPECT MORE PAY LESS", "TARGET CIRCLE", "REDCARD"),
            brands = mapOf(
                "GG" to "Good & Gather", "MP" to "Market Pantry", "MKT" to "Market Pantry", "FD" to "Favorite Day",
                "UP" to "up&up", "UP&UP" to "up&up", "AF" to "Archer Farms", "THRESHOLD" to "Threshold",
            ),
            catalog = "catalog_target.json",
            returns = ReturnPolicy(mostDays = 90, electronicsDays = 30, ownBrandDays = 365),
        ),
        StoreInfo(
            "harristeeter", "Harris Teeter", listOf("HARRIS TEETER", "HARRISTEETER.COM"),
            brands = krogerBrands + ("HT" to "Harris Teeter"), catalog = "catalog_kroger.json",
        ),
        StoreInfo(
            "kroger", "Kroger",
            listOf(
                "KROGER", "KROGER.COM", "RALPHS", "FRED MEYER", "KING SOOPERS", "FRYS FOOD", "QFC", "DILLONS", "MARIANOS",
                "PICK N SAVE", "CITY MARKET", "GERBES", "JAY C", "FOOD 4 LESS", "FOODS CO", "METRO MARKET", "SMITHS FOOD",
            ),
            brands = krogerBrands, catalog = "catalog_kroger.json",
        ),
        StoreInfo(
            "wholefoods", "Whole Foods", listOf("WHOLE FOODS", "WHOLE FOODS MARKET", "WHOLEFOODSMARKET.COM", "WFM"),
            brands = mapOf("365" to "365 by Whole Foods Market", "WFM" to "Whole Foods Market"),
            catalog = "catalog_wholefoods.json", readableNames = true,
        ),
        StoreInfo(
            "traderjoes", "Trader Joe's", listOf("TRADER JOES", "TRADERJOES.COM", "TRADER JOE"),
            brands = mapOf("TJ" to "Trader Joe's", "TJS" to "Trader Joe's"),
            catalog = "catalog_traderjoes.json", readableNames = true,
        ),
        StoreInfo("lidl", "Lidl", listOf("LIDL", "LIDL.COM", "LIDL US"), catalog = "catalog_lidl.json", readableNames = true),
        StoreInfo(
            "publix", "Publix", listOf("PUBLIX", "PUBLIX.COM", "WHERE SHOPPING IS A PLEASURE"),
            brands = mapOf("PUB" to "Publix", "PBLX" to "Publix", "GW" to "GreenWise", "GRNWS" to "GreenWise"),
            catalog = "catalog_publix.json",
        ),
        StoreInfo(
            "foodlion", "Food Lion", listOf("FOOD LION", "FOODLION.COM"),
            brands = mapOf("FL" to "Food Lion", "NP" to "Nature's Promise", "TOI" to "Taste of Inspirations"),
            catalog = "catalog_ahold.json",
        ),
        StoreInfo(
            "ahold", "Stop & Shop", listOf("STOP & SHOP", "STOP AND SHOP", "STOPANDSHOP.COM", "HANNAFORD", "GIANT FOOD", "GIANTFOOD.COM", "THE GIANT COMPANY"),
            brands = mapOf("NP" to "Nature's Promise", "TOI" to "Taste of Inspirations"), catalog = "catalog_ahold.json",
        ),
        StoreInfo("gianteagle", "Giant Eagle", listOf("GIANT EAGLE", "GIANTEAGLE.COM")),
        StoreInfo(
            "heb", "H-E-B", listOf("H-E-B", "HEB.COM", "H E B"), headSigns = listOf("HEB"),
            brands = mapOf("HEB" to "H-E-B", "HCF" to "Hill Country Fare", "CM" to "Central Market"), catalog = "catalog_heb.json",
        ),
        StoreInfo(
            "meijer", "Meijer", listOf("MEIJER", "MEIJER.COM", "MPERKS"),
            brands = mapOf("MEIJER" to "Meijer", "MJR" to "Meijer", "TG" to "True Goodness"), catalog = "catalog_meijer.json",
        ),
        StoreInfo(
            "wegmans", "Wegmans", listOf("WEGMANS", "WEGMANS.COM"),
            brands = mapOf("WEG" to "Wegmans", "WEGMANS" to "Wegmans"), catalog = "catalog_wegmans.json", readableNames = true,
        ),
        StoreInfo(
            "albertsons", "Safeway",
            listOf(
                "SAFEWAY", "ALBERTSONS", "VONS", "PAVILIONS", "JEWEL-OSCO", "JEWEL OSCO", "SHAWS", "STAR MARKET", "RANDALLS",
                "TOM THUMB", "ACME MARKETS", "UNITED SUPERMARKETS",
            ),
            headSigns = listOf("ACME", "JEWEL", "CARRS"),
            brands = mapOf("SIG" to "Signature Select", "OO" to "O Organics", "LUC" to "Lucerne"),
            catalog = "catalog_albertsons.json",
        ),
        StoreInfo(
            "dollargeneral", "Dollar General", listOf("DOLLAR GENERAL", "DOLLARGENERAL.COM"), headSigns = listOf("DG"),
            brands = mapOf("CV" to "Clover Valley", "DG" to "DG"), catalog = "catalog_dollargeneral.json",
        ),
        StoreInfo("dollartree", "Dollar Tree", listOf("DOLLAR TREE", "DOLLARTREE.COM")),
        StoreInfo("familydollar", "Family Dollar", listOf("FAMILY DOLLAR", "FAMILYDOLLAR.COM")),
        StoreInfo("cvs", "CVS", listOf("CVS", "CVS/PHARMACY", "CVS PHARMACY", "CVS.COM", "EXTRACARE"), brands = mapOf("CVS" to "CVS Health")),
        StoreInfo("walgreens", "Walgreens", listOf("WALGREENS", "WALGREENS.COM", "MYWALGREENS"), brands = mapOf("WAG" to "Walgreens", "WALG" to "Walgreens")),
        StoreInfo("riteaid", "Rite Aid", listOf("RITE AID", "RITEAID.COM")),
        StoreInfo(
            "homedepot", "Home Depot", listOf("HOME DEPOT", "THE HOME DEPOT", "HOMEDEPOT.COM"),
            brands = mapOf("HDX" to "HDX", "HUSKY" to "Husky", "RYOBI" to "Ryobi", "GLACIER" to "Glacier Bay", "HDC" to "Home Decorators Collection"),
            returns = ReturnPolicy(mostDays = 90),
        ),
        StoreInfo(
            "lowes", "Lowe's", listOf("LOWES", "LOWES.COM", "LOWES HOME IMPROVEMENT"),
            brands = mapOf("KOBALT" to "Kobalt"),
            returns = ReturnPolicy(mostDays = 90),
        ),
        StoreInfo("menards", "Menards", listOf("MENARDS", "MENARDS.COM")),
        StoreInfo("acehardware", "Ace Hardware", listOf("ACE HARDWARE", "ACEHARDWARE.COM")),
        StoreInfo("harborfreight", "Harbor Freight", listOf("HARBOR FREIGHT", "HARBORFREIGHT.COM")),
        StoreInfo("tractorsupply", "Tractor Supply", listOf("TRACTOR SUPPLY", "TRACTORSUPPLY.COM")),
        StoreInfo(
            "bestbuy", "Best Buy", listOf("BEST BUY", "BESTBUY.COM"),
            brands = mapOf("INSIGNIA" to "Insignia", "INS" to "Insignia", "DYNEX" to "Dynex", "RKT" to "Rocketfish"),
            returns = ReturnPolicy(mostDays = 15),
        ),
        StoreInfo("bjs", "BJ's", listOf("BJS WHOLESALE", "BJS.COM"), headSigns = listOf("BJS"), brands = mapOf("WF" to "Wellsley Farms", "BJ" to "Berkley Jensen")),
        // "Brussels sprouts" is a product, so the bare word only counts at the top.
        StoreInfo("sprouts", "Sprouts", listOf("SPROUTS FARMERS MARKET", "SPROUTS.COM"), headSigns = listOf("SPROUTS")),
        StoreInfo("hyvee", "Hy-Vee", listOf("HY-VEE", "HYVEE", "HY VEE")),
        StoreInfo("winco", "WinCo", listOf("WINCO", "WINCO FOODS")),
        StoreInfo("shoprite", "ShopRite", listOf("SHOPRITE", "SHOP RITE", "SHOPRITE.COM")),
        StoreInfo("ingles", "Ingles", listOf("INGLES", "INGLES MARKETS")),
        StoreInfo("weis", "Weis", listOf("WEIS MARKETS"), headSigns = listOf("WEIS")),
        StoreInfo("marketbasket", "Market Basket", listOf("MARKET BASKET")),
        StoreInfo("savealot", "Save A Lot", listOf("SAVE A LOT", "SAVE-A-LOT", "SAVEALOT")),
        StoreInfo("piggly", "Piggly Wiggly", listOf("PIGGLY WIGGLY")),
        StoreInfo("freshmarket", "The Fresh Market", listOf("THE FRESH MARKET", "THEFRESHMARKET.COM")),
        StoreInfo("amazon", "Amazon", listOf("AMAZON.COM", "AMAZON FRESH"), headSigns = listOf("AMAZON")),
        StoreInfo("ikea", "IKEA", listOf("IKEA", "IKEA.COM")),
        StoreInfo("staples", "Staples", listOf("STAPLES.COM"), headSigns = listOf("STAPLES")),
        StoreInfo("petsmart", "PetSmart", listOf("PETSMART", "PETSMART.COM")),
        StoreInfo("petco", "Petco", listOf("PETCO", "PETCO.COM")),
        StoreInfo("dicks", "Dick's", listOf("DICKS SPORTING GOODS", "DICKS.COM")),
        StoreInfo("kohls", "Kohl's", listOf("KOHLS", "KOHLS.COM")),
        StoreInfo("tjmaxx", "TJ Maxx", listOf("TJ MAXX", "TJMAXX", "T.J.MAXX", "TJMAXX.COM")),
        StoreInfo("marshalls", "Marshalls", listOf("MARSHALLS.COM"), headSigns = listOf("MARSHALLS")),
        StoreInfo("ross", "Ross", listOf("ROSS DRESS FOR LESS")),
        StoreInfo("microcenter", "Micro Center", listOf("MICRO CENTER", "MICROCENTER.COM")),
        StoreInfo("michaels", "Michaels", listOf("MICHAELS.COM", "MICHAELS STORES"), headSigns = listOf("MICHAELS")),
        StoreInfo("hobbylobby", "Hobby Lobby", listOf("HOBBY LOBBY")),
    )

    /** Brands printed as initials that no store owns. */
    private val national = mapOf("BNTY" to "Bounty", "CRST" to "Crest", "BANQ" to "Banquet")

    /**
     * For a receipt from an unknown store: Aldi's initials plus the best-known national store brands.
     * Not every chain's: "PS" or "ST" mean something only at the store that prints them.
     */
    private val anyStoreBrands: Map<String, String> by lazy {
        all.first { it.key == "aldi" }.brands + mapOf(
            "GV" to "Great Value", "EQ" to "Equate", "MS" to "Mainstays", "KS" to "Kirkland Signature",
            "KIRKLAND" to "Kirkland Signature", "MM" to "Member's Mark", "UP" to "up&up", "GG" to "Good & Gather",
            "MKT" to "Market Pantry", "365" to "365 by Whole Foods Market",
        )
    }

    /** Grocery store brands, for spotting one the AI invented ("Great Value" on a line that doesn't say GV). */
    val houseBrandNames: Set<String> by lazy { all.filter { it.catalog != null }.flatMap { it.brands.values }.toSet() }

    /** Return window in days for something bought at [store] (a saved store name); null when there is none to track. */
    fun returnDays(store: String?, category: Category, brand: String = ""): Int? {
        val chain = find(store) ?: return category.returnDays
        return chain.returnDays(category, brand)
    }

    fun brandAbbreviations(store: StoreInfo?): Map<String, String> = (store?.brands ?: anyStoreBrands) + national

    private fun normalize(s: String) = s.uppercase(Locale.US).replace("’", "").replace("'", "").replace(Regex("[ \\t]+"), " ")

    private fun signRegex(sign: String) = Regex("(?<![A-Z0-9])" + Regex.escape(normalize(sign)) + "(?![A-Z0-9])")
    private val compiled: List<Pair<StoreInfo, Pair<List<Regex>, List<Regex>>>> by lazy {
        all.map { it to (it.signs.map(::signRegex) to it.headSigns.map(::signRegex)) }
    }

    private val priceAtEnd = Regex("""\d[.,]\d{2}\s*-?\s*[A-Z*]{0,3}\s*$""")

    /**
     * The chain a receipt came from: the store named nearest the top of the receipt wins
     * (a "Sam's Choice" item further down doesn't turn a Walmart receipt into a Sam's Club one).
     * A weak sign ("SPROUTS", "WEIS") only counts at the start of a header row near the top,
     * so "BRUSSELS SPROUTS 2.99" isn't taken for the store.
     */
    fun detect(rows: List<String>): StoreInfo? {
        val norm = rows.map { normalize(it).trim() }
        fun firstHit(range: List<String>, withHead: Boolean): StoreInfo? {
            for (row in range) {
                val header = withHead && !priceAtEnd.containsMatchIn(row)
                compiled.mapNotNull { (store, re) ->
                    val pos = re.first.mapNotNull { it.find(row)?.range?.first }.minOrNull()
                        ?: if (header && re.second.any { it.find(row)?.range?.first == 0 }) 0 else null
                    pos?.let { store to it }
                }.minByOrNull { it.second }?.let { return it.first }
            }
            return null
        }
        return firstHit(norm.take(10), withHead = true) ?: firstHit(norm.drop(10), withHead = false)
    }

    /** The chain for a saved store name ("Walmart", "WALMART SUPERCENTER", "Harris Teeter"). */
    fun find(name: String?): StoreInfo? {
        if (name.isNullOrBlank()) return null
        val n = normalize(name).trim()
        all.firstOrNull { normalize(it.name) == n || it.key.uppercase(Locale.US) == n }?.let { return it }
        return compiled.firstOrNull { (_, re) -> re.first.any { it.containsMatchIn(n) } || re.second.any { it.matches(n) } }?.first
    }
}
