package dev.josesantosl.scontrino.ui.viewmodel

import java.util.Calendar
import java.util.TimeZone

/**
 * Calendar periods of the statistics screen.
 *
 * Receipt dates are stored as UTC midnight (see Dates), so periods are built in UTC from
 * the user's local "today": a receipt dated the 1st always falls in its own month, whatever
 * the time zone.
 *
 * Months are counted as `year * 12 + month` ("month index"). The offset is 0 for the period
 * holding today, -1 for the one before, and so on. Three-month periods end on today's month
 * (Oct–Dec, Jul–Sep...), years are calendar years.
 */
object StatsPeriods {

    /** Inclusive range of UTC millis. */
    data class Range(val start: Long, val end: Long)

    private val UTC: TimeZone = TimeZone.getTimeZone("UTC")
    private const val DAY_MILLIS = 24L * 60 * 60 * 1000

    fun months(period: TimePeriod): Int = when (period) {
        TimePeriod.THIS_MONTH -> 1
        TimePeriod.THREE_MONTHS -> 3
        TimePeriod.THIS_YEAR -> 12
    }

    /** Month index of the first month of the period [offset] steps away from today's. */
    fun firstMonth(period: TimePeriod, offset: Int, todayMonth: Int): Int = when (period) {
        TimePeriod.THIS_YEAR -> (Math.floorDiv(todayMonth, 12) + offset) * 12
        else -> {
            val months = months(period)
            todayMonth - (months - 1) + offset * months
        }
    }

    fun range(period: TimePeriod, offset: Int, todayMonth: Int): Range {
        val first = firstMonth(period, offset, todayMonth)
        return Range(monthStart(first), monthStart(first + months(period)) - 1)
    }

    /** Offset of the period holding [date] (a receipt date, UTC). */
    fun offsetOf(period: TimePeriod, date: Long, todayMonth: Int): Int =
        Math.floorDiv(monthIndex(date) - firstMonth(period, 0, todayMonth), months(period))

    /**
     * Range the shown period is compared with. A past period is compared with the whole
     * period before it; the current one, still running, with as many days right before it
     * as have gone by (so 1–5 December is compared with 26–30 November).
     */
    fun previousRange(period: TimePeriod, offset: Int, todayMonth: Int, todayStart: Long): Range {
        if (offset < 0) return range(period, offset - 1, todayMonth)
        val start = range(period, offset, todayMonth).start
        val elapsed = todayStart + DAY_MILLIS - start
        return Range(start - elapsed, start - 1)
    }

    /** Month index of a UTC date. */
    fun monthIndex(utcMillis: Long): Int {
        val cal = Calendar.getInstance(UTC).apply { timeInMillis = utcMillis }
        return cal.get(Calendar.YEAR) * 12 + cal.get(Calendar.MONTH)
    }

    /** UTC midnight of the first day of a month index. */
    fun monthStart(monthIndex: Int): Long = Calendar.getInstance(UTC).run {
        clear()
        set(Math.floorDiv(monthIndex, 12), Math.floorMod(monthIndex, 12), 1)
        timeInMillis
    }

    /** Today's month index and the UTC midnight of today's date, both from the local clock. */
    fun today(now: Calendar = Calendar.getInstance()): Pair<Int, Long> {
        val year = now.get(Calendar.YEAR)
        val month = now.get(Calendar.MONTH)
        val day = now.get(Calendar.DAY_OF_MONTH)
        val start = Calendar.getInstance(UTC).run {
            clear()
            set(year, month, day)
            timeInMillis
        }
        return Pair(year * 12 + month, start)
    }
}
