package dev.josesantosl.scontrino.ui.components

import androidx.compose.runtime.compositionLocalOf
import dev.josesantosl.scontrino.data.settings.TaxRates
import java.util.Currency
import java.util.Locale

/** Currency chosen in the settings, for amounts not tied to one receipt (statistics). */
val LocalCurrency = compositionLocalOf { "EUR" }

/** Whether prices include taxes (settings): if not, receipts show a tax field. */
val LocalTaxIncluded = compositionLocalOf { true }

/** Tax rates (settings) that fill in a receipt's tax while [LocalTaxIncluded] is off. */
val LocalTaxRates = compositionLocalOf { TaxRates() }

/**
 * Formats amounts with a currency that is either an ISO 4217 code or a custom symbol
 * typed by the user ("£", "zł"...).
 */
object Money {

    /** Currencies offered directly in the settings. */
    val presets = listOf("EUR", "USD", "GBP", "CHF", "CNY")

    private val knownSymbols = mapOf(
        "EUR" to "€", "USD" to "$", "CHF" to "CHF", "GBP" to "£", "BRL" to "R$", "JPY" to "¥", "CNY" to "¥",
    )

    fun symbol(currency: String): String {
        knownSymbols[currency.uppercase(Locale.ROOT)]?.let { return it }
        val iso = currency.uppercase(Locale.ROOT).takeIf { it.length == 3 && it.all(Char::isLetter) }
        val symbol = iso?.let { runCatching { Currency.getInstance(it).getSymbol(Locale.getDefault()) }.getOrNull() }
        return symbol ?: currency
    }

    /** "€12.50", "$3.00", "CHF 4.20". */
    fun format(amount: Double, currency: String): String {
        val symbol = symbol(currency)
        val number = String.format(Locale.getDefault(), "%.2f", amount)
        return if (symbol.length == 1) "$symbol$number" else "$symbol $number"
    }

    /**
     * A unit price as shown: rounded up to the cent. Unit prices may be kept with more
     * decimals (6,722 = 33,61 / 5, see ReceiptDraftBuilder) so that the units make the
     * line total; shown, the unit costs 6,73. Prices already in cents stay as they are
     * (the small margin absorbs floating-point noise such as 241.00000000000003).
     */
    fun roundUpToCents(price: Double): Double = kotlin.math.ceil(price * 100 - 1e-6) / 100

    /** Name for the settings, e.g. "Euro (€)"; custom symbols are shown as typed. */
    fun displayName(currency: String): String {
        val iso = currency.uppercase(Locale.ROOT)
        val name = runCatching { Currency.getInstance(iso).getDisplayName(Locale.getDefault()) }.getOrNull()
            ?: return currency
        val symbol = symbol(currency)
        val capitalized = name.replaceFirstChar { it.titlecase(Locale.getDefault()) }
        return if (symbol == iso) "$capitalized ($iso)" else "$capitalized ($symbol)"
    }
}
