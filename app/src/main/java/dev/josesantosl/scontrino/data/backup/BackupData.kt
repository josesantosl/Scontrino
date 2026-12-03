package dev.josesantosl.scontrino.data.backup

import dev.josesantosl.scontrino.data.backup.BackupArchive.InvalidBackupException
import dev.josesantosl.scontrino.data.backup.BackupArchive.Reason
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * What a backup carries: stores, loyalty cards, receipts with their items and product aliases
 * (applied on import only if the user wants, see BackupMerge). Not the settings. Products travel
 * by name and categories by their key (Category.label), never by id: ids are local to each phone.
 *
 * Plain JVM code (org.json), so it is unit tested.
 */
data class BackupData(
    /** When the backup was made (epoch millis). */
    val createdAt: Long,
    val stores: List<Store>,
    /** In wallet order. */
    val cards: List<Card>,
    val receipts: List<Receipt>,
    val aliases: List<Alias> = emptyList(),
) {
    data class Store(val name: String, val color: Long?, val vatNumber: String?)

    /** [store]: index in [stores]. */
    data class Card(val store: Int, val number: String)

    /** [uid]: the receipt's id on every phone (Receipt.uid). [store]: index in [stores]. */
    data class Receipt(
        val uid: String,
        val date: Long,
        val total: Double,
        val tax: Double,
        val currency: String,
        val note: String?,
        val store: Int,
        val items: List<Item>,
    )

    /** An alias with its category (Category.label) and the names of the products grouped under it. */
    data class Alias(val name: String, val category: String, val products: List<String>)

    /** [category]: Category.label. */
    data class Item(
        val product: String,
        val category: String,
        val price: Double,
        val quantity: Int,
        val weight: Double?,
    )

    fun toJson(appVersion: String): String = JSONObject()
        .put("app", APP_ID)
        .put("format", FORMAT_VERSION)
        .put("appVersion", appVersion)
        .put("createdAt", createdAt)
        .put("stores", JSONArray(stores.map { store ->
            JSONObject()
                .put("name", store.name)
                .putIfNotNull("color", store.color)
                .putIfNotNull("vatNumber", store.vatNumber)
        }))
        .put("cards", JSONArray(cards.map { card ->
            JSONObject().put("store", card.store).put("number", card.number)
        }))
        .put("receipts", JSONArray(receipts.map { receipt ->
            JSONObject()
                .put("uid", receipt.uid)
                .put("date", receipt.date)
                .put("total", receipt.total)
                .put("tax", receipt.tax)
                .put("currency", receipt.currency)
                .putIfNotNull("note", receipt.note)
                .put("store", receipt.store)
                .put("items", JSONArray(receipt.items.map { item ->
                    JSONObject()
                        .put("product", item.product)
                        .put("category", item.category)
                        .put("price", item.price)
                        .put("quantity", item.quantity)
                        .putIfNotNull("weight", item.weight)
                }))
        }))
        .put("aliases", JSONArray(aliases.map { alias ->
            JSONObject()
                .put("name", alias.name)
                .put("category", alias.category)
                .put("products", JSONArray(alias.products))
        }))
        // Compact: about a third smaller than indented, and any JSON viewer can still show it.
        .toString()

    companion object {
        /** Marks the file as ours; not the package name, which a fork would change. */
        const val APP_ID = "scontrino"
        const val FORMAT_VERSION = 1

        /** Reads [json]; throws [InvalidBackupException] if it isn't a backup this version understands. */
        fun fromJson(json: String): BackupData {
            try {
                val root = JSONObject(json)
                if (root.optString("app") != APP_ID) throw InvalidBackupException(Reason.NOT_A_BACKUP)
                if (root.getInt("format") > FORMAT_VERSION) throw InvalidBackupException(Reason.TOO_NEW)
                val stores = root.getJSONArray("stores").objects().map { store ->
                    Store(
                        name = store.getString("name"),
                        color = if (store.has("color")) store.getLong("color") else null,
                        vatNumber = store.optStringOrNull("vatNumber"),
                    )
                }
                fun storeIndex(index: Int): Int =
                    index.takeIf { it in stores.indices } ?: throw InvalidBackupException(Reason.NOT_A_BACKUP)
                val cards = root.getJSONArray("cards").objects().map { card ->
                    Card(store = storeIndex(card.getInt("store")), number = card.getString("number"))
                }
                val receipts = root.getJSONArray("receipts").objects().map { receipt ->
                    Receipt(
                        uid = receipt.getString("uid"),
                        date = receipt.getLong("date"),
                        total = receipt.getDouble("total"),
                        tax = receipt.optDouble("tax", 0.0),
                        currency = receipt.getString("currency"),
                        note = receipt.optStringOrNull("note"),
                        store = storeIndex(receipt.getInt("store")),
                        items = receipt.getJSONArray("items").objects().map { item ->
                            Item(
                                product = item.getString("product"),
                                category = item.getString("category"),
                                price = item.getDouble("price"),
                                quantity = item.getInt("quantity"),
                                weight = if (item.has("weight")) item.getDouble("weight") else null,
                            )
                        },
                    )
                }
                // Optional: backups made before aliases were included have none.
                val aliases = root.optJSONArray("aliases")?.objects().orEmpty().map { alias ->
                    val products = alias.getJSONArray("products")
                    Alias(
                        name = alias.getString("name"),
                        category = alias.getString("category"),
                        products = (0 until products.length()).map { products.getString(it) },
                    )
                }
                return BackupData(root.optLong("createdAt"), stores, cards, receipts, aliases)
            } catch (_: JSONException) {
                throw InvalidBackupException(Reason.NOT_A_BACKUP)
            }
        }

        private fun JSONObject.putIfNotNull(name: String, value: Any?): JSONObject =
            if (value == null) this else put(name, value)

        private fun JSONObject.optStringOrNull(name: String): String? =
            if (has(name) && !isNull(name)) getString(name) else null

        private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
    }
}
