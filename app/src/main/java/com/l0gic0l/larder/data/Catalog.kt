package com.l0gic0l.larder.data

import android.content.Context
import com.l0gic0l.larder.domain.Barcodes
import com.l0gic0l.larder.domain.CatalogProduct
import com.l0gic0l.larder.domain.Category
import com.l0gic0l.larder.domain.NameCase
import com.l0gic0l.larder.domain.ProductMatcher
import com.l0gic0l.larder.domain.StoreInfo
import com.l0gic0l.larder.domain.Stores
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.ConcurrentHashMap

/**
 * Bundled product catalogues, one per store chain (store brands and products seen there,
 * from Open Food Facts, ODbL). Each is loaded in the background the first time it's needed.
 */
class Catalog(private val context: Context, private val scope: CoroutineScope) {
    private val byFile = ConcurrentHashMap<String, Deferred<ProductMatcher>>()
    private val everything: Deferred<ProductMatcher> by lazy {
        scope.async(Dispatchers.Default) {
            val files = Stores.all.mapNotNull { it.catalog }.distinct()
            ProductMatcher(files.flatMap { load(it).products }.distinctBy { it.code.ifBlank { it.name } })
        }
    }

    init {
        // Aldi is the store this app was first built around; have it ready.
        Stores.all.first { it.key == "aldi" }.catalog?.let { file(it) }
    }

    private fun file(name: String) = byFile.getOrPut(name) {
        scope.async(Dispatchers.Default) { ProductMatcher(read(name)) }
    }

    private suspend fun load(name: String) = file(name).await()

    /** The catalogue for one store's receipts; null when there isn't one for that store. */
    suspend fun matcher(store: StoreInfo?): ProductMatcher? = store?.catalog?.let { load(it) }

    /** Every catalogue together: for barcode scans and the add-item search. */
    suspend fun all(): ProductMatcher = everything.await()

    /** A product by the number printed on a receipt or read from a barcode: the store's catalogue first, then all. */
    suspend fun byCode(code: String, store: StoreInfo? = null): CatalogProduct? {
        val tries = Barcodes.candidates(code)
        matcher(store)?.let { m -> tries.firstNotNullOfOrNull { m.byBarcode(it) }?.let { return it } }
        // Only real UPC/EAN numbers are looked up across stores: short ones are store item numbers.
        if (code.filter(Char::isDigit).length < 8) return null
        val all = all()
        return tries.firstNotNullOfOrNull { all.byBarcode(it) }
    }

    private fun read(name: String): List<CatalogProduct> = runCatching {
        val text = context.assets.open(name).bufferedReader().use { it.readText() }
        Json.parseToJsonElement(text).jsonArray.map { row ->
            val a = row as JsonArray
            CatalogProduct(
                code = a[0].jsonPrimitive.content,
                // A few hundred names come in capitals ("WHOLE MILK"): shown in title case.
                name = NameCase.tidy(a[1].jsonPrimitive.content),
                brand = NameCase.tidy(a[2].jsonPrimitive.content),
                category = Category.fromKey(a[3].jsonPrimitive.content),
                size = a.getOrNull(4)?.jsonPrimitive?.content ?: "",
            )
        }
    }.getOrDefault(emptyList())
}
