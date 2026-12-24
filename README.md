# Larder

An Android receipt scanner and pantry tracker. It reads grocery receipts on the phone, keeps track of what you own and when food expires, and suggests what to cook with the food that's about to go off. Material 3, laid out for the Pixel Fold folded and unfolded. Android 10 or newer.

## What it does

- **Reads receipts on the phone.** Google ML Kit's document scanner and text recognition; no receipt leaves the phone. Scan several back to back: they wait in a queue and are read in the background. Photos and PDFs can be imported or shared to Larder.
- **Works out what each line is.** Store-brand catalogues for Aldi, Walmart, Target, Kroger, Costco and 11 more chains, built from Open Food Facts. An optional on-device AI model (Gemma 4 E2B on LiteRT-LM, downloaded in the app or imported from a file) decodes shorthand such as `GV 2% MLK GAL` and sorts items into categories.
- **Pantry and Things.** Food gets a use-by estimate from where it's kept (fridge, freezer or pantry), and Larder learns from the dates you correct. You can also scan the date on the package. Things that aren't food keep their return windows and warranties.
- **Home and a home-screen widget.** Shows food to use soon and what to cook with it (39 built-in meals, plus ideas from the AI), along with return windows, the shopping list and this month's spending. Swipe food to mark it used up or thrown out, with Undo.
- **Shopping list.** Used-up food can go on it automatically.
- **Price history.** Compare prices between stores and set a monthly budget.
- **Reminders.** A daily list of food to use soon, plus warnings before return windows close.
- **Backups.** A weekly backup goes to a folder you choose; one that Syncthing syncs works well. You can restore from that folder or from a single file, and export everything as CSV.
- **Look and motion.** Colors come from the wallpaper (Material You), or from Larder's own bottle green, ten other accents or any hue. Theme, pure black, four palettes, contrast, corners and springy motion can be set too, and Settings has a search.

## Privacy

Receipts, photos and the pantry stay on the phone. Larder uses the internet in only two cases:

- downloading the AI model from Hugging Face;
- if you switch it on, looking up unknown barcodes on Open Food Facts. Only the barcode number is sent.

## Install

Download `larder-(version).apk` from the [latest release](../../releases/latest) and open it on the phone. Allow your browser or file manager to install unknown apps. Android installs an update over an existing copy only if both are signed with the same key. That key is not in this repository.

## Build

You need JDK 17 (the build's toolchain) and the Android SDK with API 37.

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/
./gradlew testDebugUnitTest    # unit and Robolectric tests
./gradlew recordRoborazziDebug --tests '*Screens*' --tests '*SettingsTest*'   # screenshots: folded, unfolded, dark and settings
```

A release build is signed with the debug key, unless a `keystore.properties` file sits in the project root, with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`. That file and every keystore are git-ignored. Releases from GitHub do not use it.

The tests cover:

- the receipt reader, against real receipt layouts;
- the main journeys, driven through the real screens;
- backups and restores;
- the widget;
- the settings, and readable text in every accent, palette and contrast.

`tools/fetch_stores.py` and `tools/build_catalog.py` rebuild the store catalogues from Open Food Facts.

### Releasing

Raise `versionCode` and `versionName` in `app/build.gradle.kts` and write what is new to
`fastlane/metadata/android/en-US/changelogs/(versionCode).txt`. Once that is merged into `main`, the workflow Release
tests, builds, signs and publishes it. Changes that leave the version alone release nothing. The secret `RELEASE_KEY`
holds the signing key in Base64. Without it, or with another key than the latest release has, nothing is published.

## Licence

The code is under the MIT License (see `LICENSE`). The catalogue data in `app/src/main/assets/catalog_*.json` is derived from [Open Food Facts](https://world.openfoodfacts.org) and is available under the [Open Database License](https://opendatacommons.org/licenses/odbl/1-0/), © Open Food Facts contributors.
