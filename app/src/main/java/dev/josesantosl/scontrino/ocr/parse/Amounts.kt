package dev.josesantosl.scontrino.ocr.parse

import kotlin.math.abs

/** Reads money amounts and VAT rates from single OCR words. */
object Amounts {

    /**
     * An amount always has exactly two decimals ("1,99", "1.45"). A leading "~" is
     * how the OCR often reads the minus of a discount ("~0,90").
     */
    private val AMOUNT = Regex("""^([-–~]?)(\d{1,5})[,.](\d{2})$""")
    private val PERCENT = Regex("""^(\d{1,2}(?:[,.]\d{1,2})?)%$""")

    /**
     * A comma read as a slash ("3/99"): its tail is a stroke on thin print. Not where it
     * can be a day and month ("12/05"), nor with a leading zero ("061/87", a phone
     * prefix): receipts print both.
     */
    private val SLASHED = Regex("""^(0|[1-9]\d{0,2})/(\d{2})$""")

    /** Stray marks the OCR glues to numbers: quotes, underscores, bars... */
    private const val JUNK = "‘’'`“”\"_|>«»*/"

    /**
     * Any currency symbol glued to the amount (Unicode "Sc": € $ £ ¥ ₹ ...), optionally
     * with a country prefix ("R$", "US$", "HK$") and after the sign ("-£0.50").
     * Group 1 keeps the sign.
     */
    private val CURRENCY = Regex("""^([-–~]?)[A-Z]{0,3}\p{Sc}|\p{Sc}$""")

    /** Amount in cents (negative for discounts), or null if the word is not an amount. */
    fun parseCents(word: String): Long? {
        SLASHED.matchEntire(word.trim())?.let { slashed ->
            val (units, decimals) = slashed.destructured
            val couldBeDate = units.toInt() in 1..31 && decimals.toInt() in 1..12
            return if (couldBeDate) null else units.toLong() * 100 + decimals.toLong()
        }
        val match = AMOUNT.matchEntire(clean(word)) ?: return null
        val (sign, units, decimals) = match.destructured
        val cents = units.toLong() * 100 + decimals.toLong()
        return if (sign.isEmpty()) cents else -cents
    }

    /** VAT rate in percent ("22%", "/22%", "10%." → 22.0, 22.0, 10.0). */
    fun parsePercent(word: String): Double? {
        val match = PERCENT.matchEntire(clean(word)) ?: return null
        return match.groupValues[1].replace(',', '.').toDoubleOrNull()
    }

    fun format(cents: Long): String {
        val sign = if (cents < 0) "-" else ""
        val positive = abs(cents)
        return "$sign${positive / 100},${(positive % 100).toString().padStart(2, '0')}"
    }

    private fun clean(word: String) =
        CURRENCY.replace(word.trim()) { it.groupValues[1] }.trimStart { it in JUNK }.trimEnd { it in JUNK || it == '.' }
}
