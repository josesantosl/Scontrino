package dev.josesantosl.scontrino.ui.components

import android.text.format.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Receipt dates in the order of the user's region: 26/11/2026, 11/26/2026, 26.11.2026,
 * 2026/11/26...
 *
 * Receipt dates are stored as UTC midnight (the date picker's convention), so they are
 * formatted in UTC: in local time they would show the day before west of Greenwich.
 */
object Dates {

    /** Day, month and year, e.g. "26/11/2026". */
    fun full(millis: Long): String = formatter("ddMMyyyy").format(Date(millis))

    /** Day and month, e.g. "26/11", for chart labels. */
    fun dayMonth(millis: Long): String = formatter("ddMM").format(Date(millis))

    /** Abbreviated month, e.g. "Nov". */
    fun month(millis: Long): String = formatter("MMM").format(Date(millis))

    private fun formatter(skeleton: String): SimpleDateFormat {
        val locale = Locale.getDefault()
        return SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
    }
}
