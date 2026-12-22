"""Harvest US store-brand products from Open Food Facts (ODbL) into one raw JSON file per store."""
import json, time, urllib.request, urllib.parse, sys, os
UA = "LarderApp/0.2 (personal pantry app)"
FIELDS = "code,product_name,brands,categories_tags,categories,quantity"
STORES = {
    "walmart": ["store:walmart", "great-value", "marketside", "freshness-guaranteed", "sam-s-choice", "bettergoods", "parent-s-choice", "clear-american"],
    "target": ["store:target", "good-gather", "market-pantry", "favorite-day", "archer-farms", "up-up", "simply-balanced"],
    "kroger": ["store:kroger", "kroger", "simple-truth", "simple-truth-organic", "private-selection", "heritage-farm", "harris-teeter"],
    "costco": ["store:costco", "kirkland-signature"],
    "samsclub": ["store:sam-s-club", "member-s-mark"],
    "traderjoes": ["trader-joe-s", "store:trader-joe-s"],
    "wholefoods": ["365-everyday-value", "365-whole-foods-market", "365-by-whole-foods-market", "whole-foods-market", "store:whole-foods"],
    "lidl": ["lidl", "store:lidl"],
    "publix": ["publix", "greenwise", "store:publix"],
    "ahold": ["food-lion", "nature-s-promise", "taste-of-inspirations", "store:food-lion"],
    "heb": ["h-e-b", "hill-country-fare", "central-market"],
    "meijer": ["meijer", "true-goodness"],
    "wegmans": ["wegmans"],
    "albertsons": ["signature-select", "o-organics", "lucerne", "open-nature", "signature-farms", "signature-kitchens"],
    "dollargeneral": ["clover-valley"],
}
def get(q, page):
    params = {"q": q, "page": page, "page_size": 100, "fields": FIELDS}
    url = "https://search.openfoodfacts.org/search?" + urllib.parse.urlencode(params)
    for attempt in range(5):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": UA})
            with urllib.request.urlopen(req, timeout=60) as r:
                return json.load(r)
        except Exception as e:
            print("retry", q, page, e, file=sys.stderr, flush=True); time.sleep(10 * (attempt + 1))
    return {"hits": []}
def harvest(out, term):
    q = (f'stores:"{term[6:]}"' if term.startswith("store:") else f'brands:"xx:{term}"') + ' AND countries:"en:united-states"'
    page = 1
    while True:
        d = get(q, page)
        hs = d.get("hits", [])
        for p in hs:
            if p.get("code") and p.get("product_name"): out[p["code"]] = p
        if page == 1: print(term, d.get("count"), flush=True)
        time.sleep(1.2)
        if len(hs) < 100 or page >= 40: break
        page += 1
os.makedirs("off", exist_ok=True)
for key, terms in STORES.items():
    path = f"off/{key}.json"
    if os.path.exists(path): print("skip", key); continue
    out = {}
    for t in terms: harvest(out, t)
    json.dump(list(out.values()), open(path, "w"))
    print("DONE", key, len(out), flush=True)
print("ALL DONE", flush=True)
