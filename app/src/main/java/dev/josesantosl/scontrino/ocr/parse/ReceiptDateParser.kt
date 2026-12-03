package dev.josesantosl.scontrino.ocr.parse

import java.util.Locale

/** Finds the purchase date (and time, if printed next to it) in the receipt text. */
object ReceiptDateParser {

    // "@" is included because the OCR sometimes reads a slashed zero that way.
    /**
     * Day or month first: "17-08-2026", "07/11/2026", "05.03.26" (Italy, Spain,
     * Germany...), or "11/20/2026" in the US.
     */
    private val DAY_FIRST = Regex("""(?<![\d@])([\d@]{1,2})[-/.]([\d@]{1,2})[-/.]([\d@]{4}|[\d@]{2})(?![\d@])""")

    /** Year first: "2026/11/08" (Ecuador, ISO). Four-digit year only, to avoid ambiguity. */
    private val YEAR_FIRST = Regex("""(?<![\d@])([\d@]{4})[-/.]([\d@]{1,2})[-/.]([\d@]{1,2})(?![\d@])""")

    private val TIME = Regex("""(?<!\d)(\d{1,2}):(\d{2})(?!\d)""")

    /** Regions whose receipts print the month first ("MM/DD/YYYY"). */
    private val MONTH_FIRST_REGIONS = setOf("US")

    /** Whether receipts in the region of [locale] put the month first. */
    fun monthFirstFor(locale: Locale): Boolean = locale.country in MONTH_FIRST_REGIONS

    /**
     * @param monthFirst read "03/05/2026" as March 5 (US receipts). A date that can only
     *   be day first ("17/08/2026") is still read that way, and so is one with dots
     *   ("05.03.2026"), which is a European format. When false, the month is never first.
     */
    fun find(lines: List<String>, monthFirst: Boolean = false): ReceiptDate? {
        for (line in lines) {
            val candidates = YEAR_FIRST.findAll(line).map { it to true } +
                DAY_FIRST.findAll(line).map { it to false }
            for ((match, yearFirst) in candidates) {
                val (first, second, third) = match.destructured
                // Each reading as (day, month, year), the preferred one first.
                val readings = when {
                    yearFirst -> listOf(Triple(third, second, first))
                    monthFirst && '.' !in match.value -> listOf(Triple(second, first, third), Triple(first, second, third))
                    else -> listOf(Triple(first, second, third))
                }
                val date = readings.firstNotNullOfOrNull { (day, month, year) -> readDate(day, month, year) } ?: continue

                val time = TIME.find(line, match.range.last + 1)
                val hour = time?.groupValues?.get(1)?.let { readNumber(it, 0..23) }
                val minute = time?.groupValues?.get(2)?.let { readNumber(it, 0..59) }
                return if (hour != null && minute != null) date.copy(hour = hour, minute = minute) else date
            }
        }
        return null
    }

    private fun readDate(rawDay: String, rawMonth: String, rawYear: String): ReceiptDate? {
        val day = readNumber(rawDay, 1..31) ?: return null
        val month = readNumber(rawMonth, 1..12) ?: return null
        val year = if (rawYear.length == 2) {
            readNumber(rawYear, 0..99)?.plus(2000)
        } else {
            readNumber(rawYear, 2000..2100)
        } ?: return null
        return ReceiptDate(year, month, day)
    }

    /**
     * Many receipt printers use a slashed zero, which the OCR reads as "9" or "@":
     * "17-98-2026" is really "17-08-2026", "2926" is 2026 and "15:99" is 15:09. When
     * the plain number is out of range, retry with one "9" as a zero (leftmost first),
     * then with all of them.
     */
    private fun readNumber(raw: String, range: IntRange): Int? {
        val plain = raw.replace('@', '0')
        val candidates = listOf(plain) +
            plain.indices.filter { plain[it] == '9' }.map { plain.replaceRange(it, it + 1, "0") } +
            plain.replace('9', '0')
        return candidates.firstNotNullOfOrNull { candidate -> candidate.toIntOrNull()?.takeIf { it in range } }
    }
}
