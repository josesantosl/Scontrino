package dev.josesantosl.scontrino.data.settings

import dev.josesantosl.scontrino.data.model.Category
import dev.josesantosl.scontrino.data.model.ItemEntry
import kotlin.math.roundToLong

/**
 * Sales tax rates typed by the user (percent), used where prices exclude taxes to fill in
 * the tax of a receipt. Never downloaded: the real rate depends on the state, the city or
 * even the ZIP code, so the user knows it better than any built-in list.
 */
data class TaxRates(
    /** Rate of everything not in a reduced category. */
    val general: Double = 0.0,
    /** Rate of the reduced categories (food); 0 where groceries are exempt. */
    val reduced: Double = 0.0,
    /**
     * Ids of the categories taxed at [reduced]. Null until the user changes one: then the
     * default food categories ([DEFAULT_REDUCED_LABELS]) are.
     */
    val reducedCategoryIds: Set<Int>? = null,
) {
    /** Whether there is any rate to compute a tax with. */
    val isSet: Boolean get() = general > 0.0 || reduced > 0.0

    fun isReduced(category: Category): Boolean =
        reducedCategoryIds?.contains(category.id)
            ?: (!category.isCustom && category.label in DEFAULT_REDUCED_LABELS)

    /** Puts [category] in or out of the reduced rate, keeping the others as they are now. */
    fun withReduced(category: Category, reduced: Boolean, categories: List<Category>): TaxRates {
        val current = categories.filter(::isReduced).map { it.id }.toSet()
        return copy(reducedCategoryIds = if (reduced) current + category.id else current - category.id)
    }

    /**
     * Tax on top of [items]: each rate applied to the sum of its items and rounded to the cent,
     * as the till does. Items of an unknown category pay the general rate.
     */
    fun taxOn(items: List<ItemEntry>, categories: List<Category>): Double {
        val byId = categories.associateBy { it.id }
        val (reducedItems, generalItems) = items.partition { item -> byId[item.categoryId]?.let(::isReduced) == true }
        fun cents(items: List<ItemEntry>, rate: Double): Long =
            (items.sumOf { it.price * it.quantity } * rate).roundToLong() // amount × % = cents
        return (cents(generalItems, general) + cents(reducedItems, reduced)) / 100.0
    }

    companion object {
        /** Food categories, usually taxed at a reduced rate (or exempt). */
        val DEFAULT_REDUCED_LABELS = setOf(
            "vegetables_fruit", "meat", "seafood", "dairy", "eggs", "legumes", "bakery",
            "pasta_rice", "condiments", "snacks_sweets", "ready_meals", "beverages",
        )
    }
}
