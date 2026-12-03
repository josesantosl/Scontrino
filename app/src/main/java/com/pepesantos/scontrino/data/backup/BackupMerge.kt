package com.pepesantos.scontrino.data.backup

import com.pepesantos.scontrino.data.model.LoyaltyCard
import com.pepesantos.scontrino.data.model.Store
import java.text.Normalizer

/**
 * What importing a backup adds to this phone. Nothing is ever deleted or changed: receipts
 * already here (same uid) are skipped, and stores and cards are matched to the existing ones.
 * Built before asking the user, so the summary and the import agree.
 *
 * Plain JVM code, so it is unit tested.
 */
class ImportPlan(
    /** Where each store of the backup goes, by its index in BackupData.stores. */
    val storeTargets: List<StoreTarget>,
    /** Stores to create; [StoreTarget.New] points into this list. */
    val newStores: List<BackupData.Store>,
    /** Existing stores without a colour or VAT number that get the backup's. */
    val storeFills: List<Store>,
    /** Cards to add, in wallet order (their store as an index in BackupData.stores). */
    val newCards: List<BackupData.Card>,
    val newReceipts: List<BackupData.Receipt>,
    /** Receipts of the backup this phone already has. */
    val existingReceipts: Int,
) {
    sealed interface StoreTarget {
        data class Existing(val id: Int) : StoreTarget
        data class New(val index: Int) : StoreTarget
    }

    val isEmpty: Boolean get() = newStores.isEmpty() && newCards.isEmpty() && newReceipts.isEmpty()
}

object BackupMerge {

    fun plan(
        backup: BackupData,
        stores: List<Store>,
        cards: List<LoyaltyCard>,
        receiptUids: Set<String>,
    ): ImportPlan {
        // Stores with a colour first, like when a receipt is saved: they are the loyalty card holders.
        val existing = stores.sortedByDescending { it.color != null }
        val newStores = mutableListOf<BackupData.Store>()
        val fills = LinkedHashMap<Int, Store>()
        val targets = backup.stores.map { store ->
            val vat = store.vatNumber?.trim()?.ifEmpty { null }
            val match = vat?.let { v -> existing.firstOrNull { it.vatNumber?.trim() == v } }
                ?: existing.firstOrNull { sameName(it.name, store.name) }
            if (match != null) {
                val current = fills[match.id] ?: match
                val filled = current.copy(
                    color = current.color ?: store.color,
                    vatNumber = current.vatNumber ?: vat,
                )
                if (filled != match) fills[match.id] = filled
                ImportPlan.StoreTarget.Existing(match.id)
            } else {
                val index = newStores.indexOfFirst { sameName(it.name, store.name) }
                    .takeIf { it >= 0 }
                    ?: newStores.size.also { newStores += store }
                ImportPlan.StoreTarget.New(index)
            }
        }

        val cardKeys = cards.map { ImportPlan.StoreTarget.Existing(it.storeId) to cardNumber(it.cardNumber) }
            .toMutableSet<Pair<ImportPlan.StoreTarget, String>>()
        val newCards = backup.cards.filter { card -> cardKeys.add(targets[card.store] to cardNumber(card.number)) }

        val uids = receiptUids.toMutableSet()
        val newReceipts = backup.receipts.filter { uids.add(it.uid) }

        return ImportPlan(
            storeTargets = targets,
            newStores = newStores,
            storeFills = fills.values.toList(),
            newCards = newCards,
            newReceipts = newReceipts,
            existingReceipts = backup.receipts.size - newReceipts.size,
        )
    }

    /** Same store name, whatever the case, accents or spacing ("Esselunga " = "esselunga"). */
    fun sameName(a: String, b: String): Boolean = key(a) == key(b)

    private fun key(name: String): String =
        Normalizer.normalize(name.trim().lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("\\s+"), " ")

    /** Card numbers compared without spaces. */
    private fun cardNumber(number: String): String = number.filterNot { it.isWhitespace() }
}
