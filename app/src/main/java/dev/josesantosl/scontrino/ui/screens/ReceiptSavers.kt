package dev.josesantosl.scontrino.ui.screens

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.toMutableStateList
import dev.josesantosl.scontrino.data.model.ItemEntry
import dev.josesantosl.scontrino.data.model.Receipt
import dev.josesantosl.scontrino.data.model.ReceiptWithStoreName
import dev.josesantosl.scontrino.ocr.draft.ItemCorrection
import dev.josesantosl.scontrino.ocr.draft.ReceiptDraft
import dev.josesantosl.scontrino.ui.viewmodel.AutoFilled

/**
 * Saved state of a receipt being typed or reviewed, so that it is still there when coming
 * back from another tab (or after rotating, or Android closing the app in the background).
 * Plain lists of values: the parcelize plugin doesn't work with AGP's built-in Kotlin.
 */
@Suppress("UNCHECKED_CAST")
internal object ReceiptSavers {

    private fun ItemEntry.toSaved(): ArrayList<Any?> =
        arrayListOf(name, price, quantity, categoryId, weight, alias)

    private fun itemFrom(saved: List<Any?>) = ItemEntry(
        name = saved[0] as String,
        price = saved[1] as Double,
        quantity = saved[2] as Int,
        categoryId = saved[3] as Int,
        weight = saved[4] as Double?,
        alias = saved[5] as String?,
    )

    private fun List<ItemEntry>.toSaved(): ArrayList<ArrayList<Any?>> = ArrayList(map { it.toSaved() })

    private fun itemsFrom(saved: Any?): List<ItemEntry> = (saved as List<List<Any?>>).map(::itemFrom)

    /** The rows of the receipt being typed. */
    val ItemRows = Saver<SnapshotStateList<ItemEntry>, ArrayList<ArrayList<Any?>>>(
        save = { it.toSaved() },
        restore = { itemsFrom(it).toMutableStateList() },
    )

    /** A list of rows, for a MutableState. */
    val Items = Saver<List<ItemEntry>, ArrayList<ArrayList<Any?>>>(
        save = { it.toSaved() },
        restore = { itemsFrom(it) },
    )

    /** Which row values were prefilled: row index and flags (1 price, 2 weight). */
    val AutoFilledRows = Saver<SnapshotStateMap<Int, AutoFilled>, ArrayList<Int>>(
        save = { map ->
            ArrayList(map.flatMap { (index, auto) ->
                listOf(index, (if (auto.price) 1 else 0) or (if (auto.weight) 2 else 0))
            })
        },
        restore = { saved ->
            mutableStateMapOf<Int, AutoFilled>().apply {
                saved.chunked(2).forEach { (index, flags) ->
                    put(index, AutoFilled(price = flags and 1 != 0, weight = flags and 2 != 0))
                }
            }
        },
    )

    val Typed = Saver<TypedHeader?, ArrayList<Any?>>(
        save = { it?.let { typed -> arrayListOf(typed.storeName, typed.dateMillis, typed.note) } },
        restore = { TypedHeader(it[0] as String, it[1] as Long?, it[2] as String) },
    )

    val EditingReceipt = Saver<ReceiptWithStoreName?, ArrayList<Any?>>(
        save = {
            it?.let { r ->
                with(r.receipt) {
                    arrayListOf(id, date, total, storeId, note, currency, tax, uid, r.storeName, r.storeColor)
                }
            }
        },
        restore = {
            ReceiptWithStoreName(
                receipt = Receipt(
                    id = it[0] as Int,
                    date = it[1] as Long,
                    total = it[2] as Double,
                    storeId = it[3] as Int,
                    note = it[4] as String?,
                    currency = it[5] as String,
                    tax = it[6] as Double,
                    uid = it[7] as String,
                ),
                storeName = it[8] as String,
                storeColor = it[9] as Long?,
            )
        },
    )

    val Draft = Saver<ReceiptDraft?, ArrayList<Any?>>(
        save = {
            it?.let { d ->
                arrayListOf(
                    d.storeName,
                    d.storeVatNumber,
                    d.dateMillis,
                    d.items.toSaved(),
                    d.receiptTotal,
                    d.addsUp,
                    d.tax,
                    ArrayList(d.itemRows.map { rows -> ArrayList(rows) }),
                    ArrayList(d.itemCorrections.map { c -> arrayListOf<Any?>(c.readName, c.readPriceCents) }),
                )
            }
        },
        restore = {
            ReceiptDraft(
                storeName = it[0] as String,
                storeVatNumber = it[1] as String?,
                dateMillis = it[2] as Long?,
                items = itemsFrom(it[3]),
                receiptTotal = it[4] as Double?,
                addsUp = it[5] as Boolean,
                tax = it[6] as Double,
                itemRows = it[7] as List<List<Int>>,
                itemCorrections = (it[8] as List<List<Any?>>).map { c ->
                    ItemCorrection(readName = c[0] as String?, readPriceCents = c[1] as Long?)
                },
            )
        },
    )
}
