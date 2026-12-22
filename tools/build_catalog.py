import json, re, sys
src, dst = sys.argv[1], sys.argv[2]
d = json.load(open(src))
# OFF taxonomy keyword -> our category (checked from most specific tag to least)
# Checked against every tag first: these decide storage whatever the food is.
FIRST = [
 ("pet-foods?|dog-foods?|cat-foods?|pet-treats?", "PET_FOOD"), ("baby-foods?|infant-[a-z-]+", "BABY_FOOD"),
 ("(?<!non-)alcoholic-beverages?|wines?|beers?|spirits?", "ALCOHOL"),
 ("frozen(?:-[a-z]+)*|ice-creams?|sorbets?|gelatos?|popsicles?", "FROZEN"),
 ("canned(?:-[a-z]+)*|soups?|broths?", "CANNED"),
 ("peanut-butters?|nut-butters?|almond-butters?|seed-butters?|apple-butters?", "CONDIMENTS"),
 ("jerky|jerkies|dried-meats?|meat-snacks?", "SNACKS"),
]
# Then the head noun of the most specific tag decides: the last word wins ("butter-cookies" are cookies,
# "chocolate-milks" are milk). Words match whole, plurals included.
M = [
 ("pizzas?", "FROZEN"),
 ("cheeses?|cheese-spreads?|cream-cheese-spreads?", "CHEESE"), ("eggs?", "EGGS"),
 ("yogurts?|yoghurts?|milks?|buttermilks?|butters?|ghee|creams?|creamers?|dairies|dairy|kefirs?|cheesecakes?", "DAIRY"),
 ("sausages?|bacons?|hams?|hot-dogs?|salamis?|pepperonis?|deli|prepared-meats?|cold-cuts?|lunch-meats?|andouilles?|bratwursts?", "DELI"),
 ("pasta-salads?|potato-salads?|chicken-salads?|egg-salads?|tuna-salads?|macaroni-salads?|coleslaws?", "DELI"),
 ("chickens?|turkeys?|poultry|poultries", "POULTRY"), ("fish|fishes|seafoods?|shrimps?|salmons?|tunas?", "SEAFOOD"),
 ("meats?|beefs?|porks?|steaks?|ground-beefs?", "MEAT"),
 ("hummus|dips?|guacamoles?", "DELI"),
 ("salsas?|spreads?|sauces?|condiments?|ketchups?|mustards?|mayonnaises?|dressings?|jams?|honeys?|syrups?", "CONDIMENTS"),
 ("breads?|bakery|bakeries|tortillas?|bagels?|buns?|muffins?|pastry|pastries|cakes?|croissants?|donuts?|doughnuts?|rolls?|fritters?|danish|danishes|pies?|scones?", "BAKERY"),
 ("pastas?|rices?|grains?|noodles?|quinoas?", "GRAINS"),
 ("cereals?|breakfasts?|oats?|oatmeals?|granolas?|pancakes?|waffles?", "BREAKFAST"),
 ("flours?|sugars?|baking|cocoas?", "BAKING"),
 ("spices?|seasonings?|salts?|herbs?", "SPICES"),
 ("oils?|vinegars?", "OILS"),
 ("beans?|legumes?", "CANNED"),
 ("coffees?|teas?", "COFFEE_TEA"),
 ("beverages?|juices?|sodas?|waters?|drinks?", "BEVERAGES"),
 ("chocolates?|candy|candies|confectionery|confectioneries|snacks?|chips?|crackers?|cookies?|biscuits?|nuts?|popcorns?|pretzels?|bars?|sweets?|truffles?", "SNACKS"),
 ("fruits?|apples?|bananas?|berries|grapes?|oranges?", "FRUIT"),
 ("vegetables?|salads?|produce|potatoes|potato|lettuces?|onions?|tomatoes|tomato", "PRODUCE"),
 ("meals?|dishes|sandwiches|sandwich|lasagnas?|lasagne|burritos?|enchiladas?", "DELI"),
]
def word(p): return re.compile(r"(?:^|-)(?:" + p + r")(?=-|$)")
FIRST_RE = [(word(p), c) for p, c in FIRST]
M_RE = [(word(p), c) for p, c in M]
def slug(t): return re.sub(r"[^a-z0-9]+", "-", t.lower()).strip("-")
POULTRY_RE = word("chickens?|turkeys?|poultry|poultries")
def head(t):
    # "beef-sliced-in-oyster-sauce" is beef; "pasta-with-tomato-sauce" is pasta.
    for sep in ("-in-", "-with-"):
        if sep in t:
            c = head(t.split(sep, 1)[0])
            if c: return c
    c = head_noun(t)
    # "chicken-leg-meat" is poultry.
    if c == "MEAT" and POULTRY_RE.search(t): return "POULTRY"
    return c
def head_noun(t):
    best = None
    for i, (r, c) in enumerate(M_RE):
        for m in r.finditer(t):
            key = (m.end(), -i)
            if best is None or key > best[0]: best = (key, c)
    return best[1] if best else None
def cat_of(p):
    tags = [slug(t.split(":", 1)[-1]) for t in (p.get("categories") or [])]
    name = slug(p.get("product_name") or "")
    # Tags when there are any; a product without them only has its name to go on.
    for r, c in FIRST_RE:
        if any(r.search(t) for t in tags) or (not tags and r.search(name)): return c
    for t in reversed(tags):
        c = head(t)
        if c: return c
    return head(name) or ""
nice = {"aldi":"", "clancy-s":"Clancy's","l-oven-fresh":"L'oven Fresh","mama-cozzi-s":"Mama Cozzi's","benton-s":"Benton's",
        "burman-s":"Burman's","baker-s-corner":"Baker's Corner","chef-s-cupboard":"Chef's Cupboard","season-s-choice":"Season's Choice",
        "nature-s-nectar":"Nature's Nectar","dakota-s-pride":"Dakota's Pride","never-any":"Never Any!","fit-active":"Fit & Active"}
nice.update({"h-e-b":"H-E-B", "good-gather":"Good & Gather", "up-up":"up&up", "kirkland":"Kirkland Signature",
    "kirkland-signature":"Kirkland Signature", "365-whole-foods-market":"365 by Whole Foods Market",
    "365-everyday-value":"365 by Whole Foods Market", "365-by-whole-foods-market":"365 by Whole Foods Market",
    "o-organics":"O Organics", "bettergoods":"bettergoods", "frederik-s":"Frederik's by Meijer",
    "frederik-s-by-meijer":"Frederik's by Meijer", "wegman":"Wegmans", "h-e-butt-grocery-company":"H-E-B",
    "simple-truth-organic":"Simple Truth Organic", "greenwise":"GreenWise", "food-lion":"Food Lion"})
def brand(p):
    b = (p.get("brands") or [""])[0].split(":",1)[-1]
    slug = re.sub(r"[^a-z0-9]+","-", b.lower()).strip("-")
    if slug in nice: return nice[slug]
    if any(ch.isupper() for ch in b): return b
    words = re.sub(r"-s(-|$)", r"'s\1", slug).split("-")
    return " ".join(w[:1].upper() + w[1:] for w in words if w)
out = []
seen = set()
for p in d:
    name = (p.get("product_name") or "").strip()
    if not name or len(name) < 3: continue
    key = (name.lower(), brand(p).lower())
    if key in seen: continue
    seen.add(key)
    out.append([p.get("code",""), name, brand(p), cat_of(p), (p.get("quantity") or "")[:24]])
json.dump(out, open(dst,"w"), ensure_ascii=False, separators=(",",":"))
import collections
print(len(out), collections.Counter(o[3] for o in out).most_common())
