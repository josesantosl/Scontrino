package dev.josesantosl.scontrino.ocr.draft

import java.util.Locale

/**
 * The pack size printed in a product name: "MOZZARELLA 125G", "PATATA 1 KG",
 * "ACQUA 6X1,5L", "SODA 12 FL OZ". Packs are multiplied: the line price is the
 * whole pack's.
 */
object PackSize {

    /** A size as the item's weight field stores it: grams, or litres for beverages. */
    sealed interface Size {
        data class Grams(val grams: Double) : Size
        data class Litres(val litres: Double) : Size
    }

    private const val GRAMS_PER_POUND = 453.59237
    private const val GRAMS_PER_OUNCE = 28.349523125
    private const val LITRES_PER_FLUID_OUNCE = 0.0295735295625

    /**
     * An optional pack count ("6X", "2 x "), a number and its unit, not inside a longer
     * word or number: "SALSA 4 GUSTI" has no size, "ARROZ TIPO 1 5KG" is 5 kg.
     */
    private val SIZE = Regex(
        """(?<![\p{L}\d.,])(?:(\d{1,2})\s*[X×]\s*)?(\d{1,4}(?:[.,]\d{1,3})?)\s*""" +
            """(KG|GR|G|ML|CL|LT|L|LBS|LB|FL\.?\s?OZ|OZ)(?![\p{L}\d])"""
    )

    /** The size in [name]; null if there is none, or two different ones. */
    fun find(name: String): Size? {
        val sizes = SIZE.findAll(name.uppercase(Locale.ROOT)).mapNotNull { match ->
            val (count, number, unit) = match.destructured
            val value = number.replace(',', '.').toDoubleOrNull() ?: return@mapNotNull null
            val packs = count.toIntOrNull()?.takeIf { it >= 1 } ?: 1
            size(value * packs, unit)
        }.distinct().toList()
        return sizes.singleOrNull()
    }

    /**
     * The weight field for [name] in a category: grams, or litres when [isBeverage].
     * Null when the unit does not fit the category (a litre of oil compared per kg would
     * be absurd): better empty than wrong.
     */
    fun weightField(name: String, isBeverage: Boolean): Double? =
        when (val size = find(name)) {
            is Size.Grams -> size.grams.takeIf { !isBeverage }
            is Size.Litres -> size.litres.takeIf { isBeverage }
            null -> null
        }

    private fun size(value: Double, unit: String): Size? {
        val size = when {
            unit == "KG" -> Size.Grams(value * 1000)
            unit == "G" || unit == "GR" -> Size.Grams(value)
            unit == "LB" || unit == "LBS" -> Size.Grams(value * GRAMS_PER_POUND)
            unit == "OZ" -> Size.Grams(value * GRAMS_PER_OUNCE)
            unit.startsWith("FL") -> Size.Litres(value * LITRES_PER_FLUID_OUNCE)
            unit == "L" || unit == "LT" -> Size.Litres(value)
            unit == "CL" -> Size.Litres(value / 100)
            unit == "ML" -> Size.Litres(value / 1000)
            else -> null
        }
        // Sizes a shop sells; anything else is a misread or a code.
        return when (size) {
            is Size.Grams -> size.takeIf { it.grams in 1.0..50_000.0 }
            is Size.Litres -> size.takeIf { it.litres in 0.01..50.0 }
            null -> null
        }
    }
}
