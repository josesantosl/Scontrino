package dev.josesantosl.scontrino.data.catalog

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

/** A national supermarket chain from the bundled catalog (assets/stores.json). */
data class KnownStore(
    val name: String,
    /** Brand colour (ARGB), offered when adding its loyalty card; null if not set. */
    val color: Long?,
    /**
     * Tax ids printed on its receipts, in the parser's format (ParsedReceipt.vatNumber). Only
     * ids seen on real receipts: chains run by franchisees print each owner's own id.
     */
    val vatNumbers: List<String>,
)

/**
 * Well-known chains of the countries the app targets, all of them in every install (no
 * guess by region). App data, never written to the user's stores: they only show up as
 * suggestions while typing a store name, and a scanned receipt with one of their tax ids
 * is prefilled with its name. A `Store` is created only when a receipt or card is saved.
 *
 * Not kept up to date on purpose: an outdated entry is just a suggestion nobody picks.
 */
class StoreCatalog(private val readJson: () -> String) {

    private val stores: List<KnownStore> by lazy { parse(readJson()) }

    /** Read on the first call, off the main thread. */
    suspend fun stores(): List<KnownStore> = withContext(Dispatchers.IO) { stores }

    companion object {
        private const val FILE = "stores.json"

        fun fromAssets(context: Context): StoreCatalog {
            val assets = context.applicationContext.assets
            return StoreCatalog { assets.open(FILE).bufferedReader().use { it.readText() } }
        }

        /** Plain JVM code (org.json), so the bundled file is unit tested. */
        fun parse(json: String): List<KnownStore> {
            val array = JSONObject(json).getJSONArray("stores")
            return (0 until array.length()).map { i ->
                val store = array.getJSONObject(i)
                val vats = store.optJSONArray("vatNumbers")
                KnownStore(
                    name = store.getString("name"),
                    color = store.optString("color").takeIf { it.isNotEmpty() }?.let(::parseColor),
                    vatNumbers = if (vats == null) emptyList() else (0 until vats.length()).map(vats::getString),
                )
            }
        }

        /** `#RRGGBB` as an opaque ARGB colour. */
        private fun parseColor(hex: String): Long {
            require(hex.length == 7 && hex[0] == '#') { "Colour must be #RRGGBB: $hex" }
            return 0xFF000000L or hex.substring(1).toLong(16)
        }
    }
}

/** Store name suggestions while typing: the user's own stores first, then the catalog's. */
object StoreSuggestions {

    const val LIMIT = 5

    /**
     * Names containing [query] (case and accents ignored), except [query] itself. Catalog
     * names already among [own] are not repeated. Nothing for a blank query: the catalog is
     * only a help to type, never a list to scroll.
     */
    fun filter(query: String, own: List<String>, known: List<String>): List<String> {
        val wanted = normalize(query.trim())
        if (wanted.isEmpty()) return emptyList()
        val ownKeys = own.map(::normalize).toSet()
        return (own.distinct() + known.filter { normalize(it) !in ownKeys })
            .filter { name ->
                val key = normalize(name)
                key.contains(wanted) && key != wanted
            }
            .take(LIMIT)
    }

    private fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .lowercase(Locale.ROOT)
}
