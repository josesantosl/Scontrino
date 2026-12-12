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
    /** Where it has shops (ISO 3166 codes): its name is suggested early there. */
    val countries: List<String> = emptyList(),
    /**
     * Brand colour in countries where the same name is another company's (Coop in Italy and
     * in Switzerland); [color] elsewhere.
     */
    val countryColors: Map<String, Long> = emptyMap(),
) {
    /** The brand colour in [region] (null = unknown), see [SuggestionRegion]. */
    fun colorIn(region: Set<String>?): Long? =
        region?.firstNotNullOfOrNull { countryColors[it] } ?: color
}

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
                KnownStore(
                    name = store.getString("name"),
                    color = store.optString("color").takeIf { it.isNotEmpty() }?.let(::parseColor),
                    vatNumbers = store.strings("vatNumbers"),
                    countries = store.strings("countries"),
                    countryColors = store.optJSONObject("countryColors")?.let { colors ->
                        colors.keys().asSequence().associateWith { parseColor(colors.getString(it)) }
                    }.orEmpty(),
                )
            }
        }

        private fun JSONObject.strings(key: String): List<String> {
            val array = optJSONArray(key) ?: return emptyList()
            return (0 until array.length()).map(array::getString)
        }

        /** `#RRGGBB` as an opaque ARGB colour. */
        private fun parseColor(hex: String): Long {
            require(hex.length == 7 && hex[0] == '#') { "Colour must be #RRGGBB: $hex" }
            return 0xFF000000L or hex.substring(1).toLong(16)
        }
    }
}

/**
 * Store name suggestions while typing: the user's own stores first, then the catalog's. The
 * catalog only helps to type, never advertises: a chain shows up once its name is being
 * typed, sooner in the user's region (see [SuggestionRegion]).
 */
object StoreSuggestions {

    const val LIMIT = 5

    /** Letters before a chain of the user's region is suggested. */
    const val REGION_MIN_LENGTH = 2

    /** Letters before any other chain is suggested, or any chain if the region is unknown. */
    const val OTHER_MIN_LENGTH = 4

    /**
     * [own] names containing [query] (case and accents ignored), then [known] chains with a
     * word starting with it, those of [region] (null = unknown) first. Never [query] itself,
     * and no chain already among [own]. Nothing for a blank query.
     */
    fun filter(query: String, own: List<String>, known: List<KnownStore>, region: Set<String>?): List<String> {
        val wanted = normalize(query.trim())
        if (wanted.isEmpty()) return emptyList()
        val ownKeys = own.map(::normalize).toSet()
        val ownMatches = own.distinct().filter { name ->
            val key = normalize(name)
            key.contains(wanted) && key != wanted
        }
        val chains = known
            .filter { chain ->
                val key = normalize(chain.name)
                val inRegion = region != null && chain.countries.any { it in region }
                val minLength = if (inRegion) REGION_MIN_LENGTH else OTHER_MIN_LENGTH
                key !in ownKeys && key != wanted && wanted.length >= minLength && startsAWord(key, wanted)
            }
            .sortedByDescending { chain -> region != null && chain.countries.any { it in region } }
            .map { it.name }
        return (ownMatches + chains).take(LIMIT)
    }

    /** "pingo doce" starts a word with "do"; "intermarche" doesn't with "marche". */
    private fun startsAWord(name: String, prefix: String): Boolean =
        name.startsWith(prefix) ||
            Regex("[^\\p{L}\\p{N}]+").findAll(name).any { name.startsWith(prefix, it.range.last + 1) }

    internal fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .lowercase(Locale.ROOT)
}
