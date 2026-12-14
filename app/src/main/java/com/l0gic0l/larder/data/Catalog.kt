package com.l0gic0l.larder.data

import android.content.Context
import com.l0gic0l.larder.domain.CatalogProduct
import com.l0gic0l.larder.domain.Category
import com.l0gic0l.larder.domain.ProductMatcher
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/**
 * Bundled product catalog (Aldi US house brands from Open Food Facts, ODbL).
 * Loaded once in the background; callers await [matcher].
 */
class Catalog(private val context: Context, scope: CoroutineScope) {
    private val ready = CompletableDeferred<ProductMatcher>()

    init {
        scope.launch(Dispatchers.Default) {
            val products = runCatching {
                val text = context.assets.open("catalog_aldi_us.json").bufferedReader().use { it.readText() }
                Json.parseToJsonElement(text).jsonArray.map { row ->
                    val a = row as JsonArray
                    CatalogProduct(
                        code = a[0].jsonPrimitive.content,
                        name = a[1].jsonPrimitive.content,
                        brand = a[2].jsonPrimitive.content,
                        category = Category.fromKey(a[3].jsonPrimitive.content),
                        size = a.getOrNull(4)?.jsonPrimitive?.content ?: "",
                    )
                }
            }.getOrDefault(emptyList())
            ready.complete(ProductMatcher(products))
        }
    }

    suspend fun matcher(): ProductMatcher = ready.await()
}
