package dev.josesantosl.scontrino.data.backup

import dev.josesantosl.scontrino.data.backup.ImportPlan.StoreTarget
import dev.josesantosl.scontrino.data.model.LoyaltyCard
import dev.josesantosl.scontrino.data.model.Product
import dev.josesantosl.scontrino.data.model.Store
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupMergeTest {

    private fun receipt(uid: String, store: Int = 0) = BackupData.Receipt(
        uid = uid, date = 0, total = 1.0, tax = 0.0, currency = "EUR", note = null, store = store, items = emptyList(),
    )

    private fun backup(
        stores: List<BackupData.Store>,
        cards: List<BackupData.Card> = emptyList(),
        receipts: List<BackupData.Receipt> = emptyList(),
        aliases: List<BackupData.Alias> = emptyList(),
    ) = BackupData(createdAt = 0, stores = stores, cards = cards, receipts = receipts, aliases = aliases)

    @Test
    fun aliasesOnlyCountWhenTheyGroupAProductWithoutAlias() {
        val lidl = listOf(BackupData.Store("Lidl", null, null))
        val newReceipt = receipt("new").copy(
            items = listOf(BackupData.Item("BEVANDA SOIA", "dairy", 1.0, 1, null)),
        )
        val plan = BackupMerge.plan(
            backup(
                stores = lidl,
                receipts = listOf(newReceipt),
                aliases = listOf(
                    // A product here without alias: counts.
                    BackupData.Alias("latte", "dairy", listOf("LATTE INTERO")),
                    // Only a product that already has its own alias here: doesn't.
                    BackupData.Alias("pane", "bakery", listOf("PANE BIANCO")),
                    // A product the new receipt brings: counts.
                    BackupData.Alias("latte di soia", "dairy", listOf("BEVANDA SOIA")),
                    // A product neither here nor in a new receipt: doesn't.
                    BackupData.Alias("caffe", "drinks", listOf("CAFFE MOKA")),
                ),
            ),
            stores = listOf(Store(id = 1, name = "Lidl")),
            cards = emptyList(),
            receiptUids = emptySet(),
            products = listOf(
                Product(id = 1, name = "Latte intero"),
                Product(id = 2, name = "PANE BIANCO", alias = "pagnotta"),
            ),
        )
        assertEquals(listOf("latte", "latte di soia"), plan.newAliases.map { it.name })
        assertTrue(plan.phoneHasAliases)
    }

    @Test
    fun onlyAliasesLeftIsNotAnEmptyPlan() {
        val plan = BackupMerge.plan(
            backup(
                stores = emptyList(),
                aliases = listOf(BackupData.Alias("latte", "dairy", listOf("LATTE INTERO"))),
            ),
            stores = emptyList(),
            cards = emptyList(),
            receiptUids = emptySet(),
            products = listOf(Product(id = 1, name = "LATTE INTERO")),
        )
        assertFalse(plan.isEmpty)
        assertFalse(plan.phoneHasAliases)
    }

    @Test
    fun onlyReceiptsThisPhoneLacksAreAdded() {
        val plan = BackupMerge.plan(
            backup(
                stores = listOf(BackupData.Store("Lidl", null, null)),
                receipts = listOf(receipt("mine"), receipt("theirs"), receipt("theirs")),
            ),
            stores = listOf(Store(id = 7, name = "Lidl")),
            cards = emptyList(),
            receiptUids = setOf("mine"),
        )
        assertEquals(listOf("theirs"), plan.newReceipts.map { it.uid })
        assertEquals(2, plan.existingReceipts)
    }

    @Test
    fun storesMatchByNameIgnoringCaseAccentsAndSpaces() {
        val plan = BackupMerge.plan(
            backup(stores = listOf(BackupData.Store(" carrefour  MARKET ", null, null), BackupData.Store("Crai", null, null))),
            stores = listOf(Store(id = 3, name = "Carrefour Market"), Store(id = 4, name = "Crài")),
            cards = emptyList(),
            receiptUids = emptySet(),
        )
        assertEquals(listOf(StoreTarget.Existing(3), StoreTarget.Existing(4)), plan.storeTargets)
        assertTrue(plan.newStores.isEmpty())
    }

    @Test
    fun storesMatchByVatNumberEvenWithAnotherName() {
        val plan = BackupMerge.plan(
            backup(stores = listOf(BackupData.Store("Bennet Torino", null, "01234567890"))),
            stores = listOf(Store(id = 5, name = "Bennet", vatNumber = "01234567890")),
            cards = emptyList(),
            receiptUids = emptySet(),
        )
        assertEquals(listOf(StoreTarget.Existing(5)), plan.storeTargets)
    }

    @Test
    fun unknownStoresAreCreatedOnce() {
        val plan = BackupMerge.plan(
            backup(stores = listOf(BackupData.Store("Mercato", null, null), BackupData.Store("mercato", null, null))),
            stores = emptyList(),
            cards = emptyList(),
            receiptUids = emptySet(),
        )
        assertEquals(1, plan.newStores.size)
        assertEquals(listOf(StoreTarget.New(0), StoreTarget.New(0)), plan.storeTargets)
    }

    @Test
    fun existingStoresOnlyGetWhatTheyLack() {
        val plan = BackupMerge.plan(
            backup(
                stores = listOf(
                    BackupData.Store("Coop", color = 0xFF0000FF, vatNumber = "111"),
                    BackupData.Store("Lidl", color = 0xFFFFFF00, vatNumber = null),
                )
            ),
            stores = listOf(Store(id = 1, name = "Coop"), Store(id = 2, name = "Lidl", color = 0xFF00FF00)),
            cards = emptyList(),
            receiptUids = emptySet(),
        )
        // Coop gets colour and VAT number; Lidl keeps its own colour.
        assertEquals(listOf(Store(id = 1, name = "Coop", color = 0xFF0000FF, vatNumber = "111")), plan.storeFills)
    }

    @Test
    fun cardsAlreadyInTheWalletAreSkipped() {
        val plan = BackupMerge.plan(
            backup(
                stores = listOf(BackupData.Store("Esselunga", null, null), BackupData.Store("Nuovo", null, null)),
                cards = listOf(
                    BackupData.Card(store = 0, number = "2600 0123"),
                    BackupData.Card(store = 0, number = "999"),
                    BackupData.Card(store = 1, number = "2600 0123"),
                ),
            ),
            stores = listOf(Store(id = 9, name = "Esselunga")),
            cards = listOf(LoyaltyCard(id = 1, storeId = 9, cardNumber = "26000123")),
            receiptUids = emptySet(),
        )
        assertEquals(listOf("999", "2600 0123"), plan.newCards.map { it.number })
    }

    @Test
    fun nothingNewMeansAnEmptyPlan() {
        val plan = BackupMerge.plan(
            backup(stores = listOf(BackupData.Store("Lidl", null, null)), receipts = listOf(receipt("a"))),
            stores = listOf(Store(id = 1, name = "Lidl")),
            cards = emptyList(),
            receiptUids = setOf("a"),
        )
        assertTrue(plan.isEmpty)
    }
}
