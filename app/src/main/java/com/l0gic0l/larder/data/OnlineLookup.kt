package com.l0gic0l.larder.data

import android.content.Context
import android.util.Log
import com.l0gic0l.larder.BuildConfig
import com.l0gic0l.larder.domain.Barcodes
import com.l0gic0l.larder.domain.CatalogProduct
import com.l0gic0l.larder.domain.Category
import com.l0gic0l.larder.domain.NameCase
import com.l0gic0l.larder.domain.OffCategories
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Looks a barcode up on Open Food Facts (ODbL), only when the user allowed it. Sends the barcode
 * number and nothing else. Answers are kept on the phone, so each code is asked about once.
 */
class OnlineLookup internal constructor(
    context: Context,
    /** Asks the server about one code; tests pass their own. */
    private val fetcher: ((String) -> Entry?)?,
    private val now: () -> Long,
) {
    constructor(context: Context) : this(context, null, System::currentTimeMillis)

    @Serializable
    data class Entry(val found: Boolean, val name: String = "", val brand: String = "", val category: String = "", val size: String = "", val at: Long = 0)

    private val file = File(context.filesDir, "barcode_cache.json")
    private val serializer = MapSerializer(String.serializer(), Entry.serializer())
    private val lock = Mutex()
    private var cache: MutableMap<String, Entry>? = null
    /** After a network failure, stop trying for a while: a receipt full of codes shouldn't wait on each one. */
    @Volatile private var offlineUntil = 0L

    /**
     * [exact]: a code read by the camera, asked about as it is. A code printed on a receipt may lack
     * its check digit, so both forms are tried, but never a 14-digit form of a 13-digit code: that
     * would be a case-pack number, not what was bought.
     */
    suspend fun lookup(code: String, exact: Boolean = false): CatalogProduct? = withContext(Dispatchers.IO) {
        val digits = code.filter(Char::isDigit)
        val codes = if (exact) listOf(digits) else Barcodes.candidates(digits).filter { it.length <= 13 }
        for (c in codes.filter { Barcodes.isValid(it) }) {
            val e = cached(c) ?: (fetcher ?: ::fetch)(c)?.also { store(c, it) } ?: continue
            if (e.found) return@withContext e.toProduct(c)
        }
        null
    }

    private suspend fun cached(code: String): Entry? = lock.withLock {
        val map = cache ?: runCatching { json.decodeFromString(serializer, file.readText()).toMutableMap() }.getOrDefault(mutableMapOf())
            .also { cache = it }
        map[code]?.takeIf { it.found || now() - it.at < RETRY_MISS_MS }
    }

    private suspend fun store(code: String, e: Entry) = lock.withLock {
        val map = cache ?: mutableMapOf<String, Entry>().also { cache = it }
        map[code] = e
        runCatching { file.writeText(json.encodeToString(serializer, map)) }
    }

    /** null: couldn't ask (offline, server trouble); a not-found answer is an [Entry] with found = false. */
    private fun fetch(code: String): Entry? {
        if (now() < offlineUntil) return null
        val url = URL("https://world.openfoodfacts.org/api/v2/product/$code.json?fields=product_name,product_name_en,brands,categories_tags,quantity")
        val conn = url.openConnection() as HttpURLConnection
        return try {
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            // Open Food Facts asks apps to name themselves; nothing about the user is sent.
            conn.setRequestProperty("User-Agent", "LarderApp/${BuildConfig.VERSION_NAME} (personal pantry app)")
            when (conn.responseCode) {
                200 -> parse(conn.inputStream.bufferedReader().use { it.readText() }, now())
                404 -> Entry(found = false, at = now())
                else -> null
            }
        } catch (e: IOException) {
            Log.i("Larder", "Barcode lookup unavailable: ${e.javaClass.simpleName}")
            offlineUntil = now() + 120_000
            null
        } catch (e: Exception) {
            Log.w("Larder", "Barcode lookup failed", e)
            null
        } finally {
            conn.disconnect()
        }
    }

    private fun Entry.toProduct(code: String) =
        CatalogProduct(code, NameCase.tidy(name), NameCase.tidy(brand), Category.fromKey(category), size)

    companion object {
        /** A barcode nobody knew is asked about again after a month: Open Food Facts grows. */
        const val RETRY_MISS_MS = 30L * 24 * 3600 * 1000
        private val json = Json { ignoreUnknownKeys = true }

        /** Reads an Open Food Facts v2 product answer. */
        internal fun parse(body: String, at: Long): Entry {
            val root = json.parseToJsonElement(body).jsonObject
            val p = root["product"] as? JsonObject
            if (root["status"]?.jsonPrimitive?.intOrNull != 1 || p == null) return Entry(found = false, at = at)
            fun text(k: String) = (p[k] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
            val name = text("product_name_en") ?: text("product_name") ?: return Entry(found = false, at = at)
            val tags = (p["categories_tags"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
            return Entry(
                found = true, name = name,
                brand = text("brands")?.split(',')?.firstOrNull()?.trim().orEmpty(),
                category = OffCategories.categorize(tags, name)?.name.orEmpty(),
                size = text("quantity").orEmpty().take(24),
                at = at,
            )
        }
    }
}
