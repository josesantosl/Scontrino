package dev.josesantosl.scontrino.ocr.draft

import dev.josesantosl.scontrino.data.catalog.KnownStore
import dev.josesantosl.scontrino.data.model.Category
import dev.josesantosl.scontrino.data.model.ItemEntry
import dev.josesantosl.scontrino.data.model.Product
import dev.josesantosl.scontrino.data.model.Store
import dev.josesantosl.scontrino.ocr.parse.ParsedReceipt
import dev.josesantosl.scontrino.ui.viewmodel.CategoryMatcher
import dev.josesantosl.scontrino.ui.viewmodel.PurchaseHistory
import java.util.Calendar
import java.util.TimeZone

/**
 * A receipt read from a photo, ready to prefill the new receipt screen. The user
 * reviews and corrects it there before anything is saved.
 */
data class ReceiptDraft(
    /** Name of the recognised store, or blank if none matched. */
    val storeName: String,
    /** VAT number read on the receipt, remembered on the store when saved. */
    val storeVatNumber: String?,
    /** Purchase date as UTC midnight, the convention of the date picker. */
    val dateMillis: Long?,
    val items: List<ItemEntry>,
    /** Total printed on the receipt, to compare with the items while reviewing. */
    val receiptTotal: Double?,
    /** Whether the items (plus [tax]) add up to [receiptTotal] as read. */
    val addsUp: Boolean,
    /** Tax added on top of the items (US sales tax), 0 if prices include it. */
    val tax: Double = 0.0,
    /**
     * For each of [items], the receipt rows it was read from (several parsed lines when
     * grouped), to show them from the photo. Empty if unknown.
     */
    val itemRows: List<List<Int>> = emptyList(),
    /** For each of [items], what was read before being corrected. Empty if unknown. */
    val itemCorrections: List<ItemCorrection> = emptyList(),
)

/** What the OCR read for an item, where the draft changed it. */
data class ItemCorrection(
    /** Name as read, if replaced by one of the user's products (one or two letters off). */
    val readName: String? = null,
    /** Price as printed, if changed so that the receipt adds up. */
    val readPriceCents: Long? = null,
) {
    companion object {
        val NONE = ItemCorrection()
    }
}

object ReceiptDraftBuilder {

    private const val OTHER_CATEGORY_ID = 1

    /** The category whose weight field holds litres (see PriceComparisonViewModel). */
    private const val BEVERAGES_LABEL = "beverages"

    /**
     * [knownStores]: the bundled catalog, used only when none of the user's [stores] matches,
     * and only by tax id (a chain's name alone is too short and common to look for).
     */
    fun build(
        parsed: ParsedReceipt,
        stores: List<Store>,
        products: List<Product>,
        categories: List<Category>,
        knownStores: List<KnownStore> = emptyList(),
    ): ReceiptDraft {
        val storeName = StoreMatcher.match(stores, parsed.nonItemLines, parsed.vatNumber)?.store?.name
            ?: parsed.vatNumber?.let { vat -> knownStores.firstOrNull { vat in it.vatNumbers }?.name }
        val (items, itemRows, corrections) = items(parsed, products, categories)
        return ReceiptDraft(
            storeName = storeName.orEmpty(),
            storeVatNumber = parsed.vatNumber,
            dateMillis = parsed.date?.let { utcMidnight(it.year, it.month, it.day) },
            items = items,
            receiptTotal = parsed.totalCents?.let { it / 100.0 },
            addsUp = parsed.isConsistent,
            tax = (parsed.taxCents ?: 0L) / 100.0,
            itemRows = itemRows,
            itemCorrections = corrections,
        )
    }

    private data class Items(
        val entries: List<ItemEntry>,
        val rows: List<List<Int>>,
        val corrections: List<ItemCorrection>,
    )

    /**
     * One entry per product, with the price after discounts. Identical lines (the
     * same product bought twice) become one entry with quantity 2. A name that is the
     * user's product, or one or two misread letters away from it, takes that product's
     * name and category. Each entry comes with the rows it was read from and what was
     * read before any correction. The weight is the one the scale printed, otherwise
     * the pack size in the name, if its unit fits the category (see [PackSize]).
     */
    private fun items(
        parsed: ParsedReceipt,
        products: List<Product>,
        categories: List<Category>,
    ): Items {
        val matcher = ProductNameMatcher.Index(products)
        val categoryIdByLabel = categories.associate { it.label to it.id }
        val beverages = categoryIdByLabel[BEVERAGES_LABEL]

        // Keyed by the product's name when matched, so two readings of the same
        // product (one misread) still group together.
        val existingByName = mutableMapOf<String, Product>()
        // Items sold by weight only group when they weigh the same.
        // Keyed by name, unit price in cents (may have decimals, see below) and weight.
        val grouped = linkedMapOf<Triple<String, Double, Double?>, Int>()
        val rows = mutableMapOf<Triple<String, Double, Double?>, List<Int>>()
        val corrections = mutableMapOf<Triple<String, Double, Double?>, ItemCorrection>()
        for (item in parsed.items) {
            val existing = matcher.match(item.name)
            val name = existing?.name ?: item.name
            if (existing != null) existingByName[name] = existing
            // ItemEntry holds the unit price; a line "2 x 0,79 = 1,58" becomes 2 × 0,79,
            // unless a discount makes the units differ in price. Where the parser checked
            // the quantity against a printed unit price, that price may fall between cents
            // ("5 × 6,7220 = 33,61", prices before tax): it is kept exact, 6,722, so that
            // the units still make the line total; the screens show it rounded up to the
            // cent. An unchecked count that doesn't divide the price ("3" misread for "1")
            // stays one unit at the line total.
            val perUnit = item.quantity > 1 && (
                item.netCents % item.quantity == 0L ||
                    item.quantityChecked && item.discountCents == 0L
                )
            val unitCents = if (perUnit) item.netCents.toDouble() / item.quantity else item.netCents.toDouble()
            val units = if (perUnit) item.quantity else 1
            val key = Triple(name, unitCents, item.weightGrams)
            grouped[key] = (grouped[key] ?: 0) + units
            rows[key] = rows[key].orEmpty() + item.rows
            // A misread grouped with a correct reading still shows what was misread.
            val misreadName = item.name.takeIf { ProductNames.normalize(it) != ProductNames.normalize(name) }
            val correction = corrections[key] ?: ItemCorrection.NONE
            corrections[key] = correction.copy(
                readName = correction.readName ?: misreadName,
                readPriceCents = correction.readPriceCents ?: item.correctedFromCents,
            )
        }
        val entries = grouped.map { (key, quantity) ->
            val (name, netCents, weightGrams) = key
            val existing = existingByName[name]
            val categoryId = existing?.categoryId
                ?: CategoryMatcher.detectCategoryLabel(name)?.let { categoryIdByLabel[it] }
                ?: OTHER_CATEGORY_ID
            ItemEntry(
                name = name,
                price = netCents / 100.0,
                quantity = quantity,
                weight = weightGrams ?: PackSize.weightField(name, isBeverage = categoryId == beverages),
                categoryId = categoryId,
            )
        }
        return Items(
            entries = entries,
            rows = grouped.keys.map { rows[it].orEmpty().distinct().sorted() },
            corrections = grouped.keys.map { corrections[it] ?: ItemCorrection.NONE },
        )
    }

    /**
     * Where several prices could be the misread one ([ParsedReceipt.priceCandidates]),
     * corrects the one whose correction gives the price of that product's last purchase
     * in this store ([history]), when it is the only such one and its price as read is
     * not that one: "FARINATA 2,39" bought at 2,35 last time. Otherwise [parsed] as is.
     * Names are matched to the user's [products] as in [build].
     */
    fun withHistoryPrices(parsed: ParsedReceipt, products: List<Product>, history: PurchaseHistory): ParsedReceipt {
        if (parsed.priceCandidates.isEmpty()) return parsed
        val matcher = ProductNameMatcher.Index(products)
        val date = parsed.date?.let { utcMidnight(it.year, it.month, it.day) }
        val confirmed = parsed.priceCandidates.filter { (index, cents) ->
            val item = parsed.items[index]
            val name = matcher.match(item.name)?.name ?: item.name
            val last = history.lastPurchase(name, date) ?: return@filter false
            // History keeps the price of one unit, after discounts, as the draft does.
            fun isLast(lineCents: Long) =
                Math.round(last.price * 100 * item.quantity) == lineCents - item.discountCents
            isLast(cents) && !isLast(item.priceCents)
        }
        val (index, cents) = confirmed.entries.singleOrNull() ?: return parsed
        return parsed.copy(
            items = parsed.items.toMutableList().also { it[index] = it[index].corrected(cents) },
            priceCandidates = emptyMap(),
        )
    }

    /**
     * Fills the weight of the items that were bought before in the draft's store with the
     * same name and price (most receipts don't print weights). [history] is that store's.
     */
    fun withKnownWeights(draft: ReceiptDraft, history: PurchaseHistory): ReceiptDraft =
        draft.copy(
            items = draft.items.map { item ->
                if (item.weight != null) item
                else item.copy(weight = history.weightAtPrice(item.name, item.price))
            }
        )


    private fun utcMidnight(year: Int, month: Int, day: Int): Long =
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, month - 1, day)
        }.timeInMillis
}
