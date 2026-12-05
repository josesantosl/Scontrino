package dev.josesantosl.scontrino.ui.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class StatsPeriodsTest {

    private val utc = TimeZone.getTimeZone("UTC")

    /** UTC midnight of a date, like receipt dates. Month is 1-based. */
    private fun date(year: Int, month: Int, day: Int): Long = Calendar.getInstance(utc).run {
        clear()
        set(year, month - 1, day)
        timeInMillis
    }

    private fun monthIndex(year: Int, month: Int) = year * 12 + month - 1

    private val december2026 = monthIndex(2026, 12)

    @Test
    fun `month periods step one month at a time`() {
        val current = StatsPeriods.range(TimePeriod.THIS_MONTH, 0, december2026)
        assertEquals(date(2026, 12, 1), current.start)
        assertEquals(date(2027, 1, 1) - 1, current.end)

        val twoBack = StatsPeriods.range(TimePeriod.THIS_MONTH, -2, december2026)
        assertEquals(date(2026, 10, 1), twoBack.start)
        assertEquals(date(2026, 11, 1) - 1, twoBack.end)
    }

    @Test
    fun `three month periods end on today's month and cross years`() {
        val current = StatsPeriods.range(TimePeriod.THREE_MONTHS, 0, monthIndex(2026, 2))
        assertEquals(date(2025, 12, 1), current.start)
        assertEquals(date(2026, 3, 1) - 1, current.end)

        val before = StatsPeriods.range(TimePeriod.THREE_MONTHS, -1, monthIndex(2026, 2))
        assertEquals(date(2025, 9, 1), before.start)
        assertEquals(date(2025, 12, 1) - 1, before.end)
    }

    @Test
    fun `year periods are calendar years`() {
        val last = StatsPeriods.range(TimePeriod.THIS_YEAR, -1, december2026)
        assertEquals(date(2025, 1, 1), last.start)
        assertEquals(date(2026, 1, 1) - 1, last.end)
    }

    @Test
    fun `offset of the first receipt's period`() {
        val first = date(2026, 8, 31)
        assertEquals(-4, StatsPeriods.offsetOf(TimePeriod.THIS_MONTH, first, december2026))
        // Oct-Dec is 0, Jul-Sep is -1.
        assertEquals(-1, StatsPeriods.offsetOf(TimePeriod.THREE_MONTHS, first, december2026))
        assertEquals(0, StatsPeriods.offsetOf(TimePeriod.THIS_YEAR, first, december2026))
        assertEquals(-2, StatsPeriods.offsetOf(TimePeriod.THIS_YEAR, date(2024, 12, 31), december2026))
    }

    @Test
    fun `current period is compared with as many days right before it`() {
        val previous = StatsPeriods.previousRange(TimePeriod.THIS_MONTH, 0, december2026, date(2026, 12, 5))
        assertEquals(date(2026, 11, 26), previous.start)
        assertEquals(date(2026, 12, 1) - 1, previous.end)
    }

    @Test
    fun `past period is compared with the whole period before it`() {
        val previous = StatsPeriods.previousRange(TimePeriod.THIS_MONTH, -1, december2026, date(2026, 12, 5))
        assertEquals(date(2026, 10, 1), previous.start)
        assertEquals(date(2026, 11, 1) - 1, previous.end)
    }

    @Test
    fun `today uses the local date, not the UTC one`() {
        // 5 December 23:30 in Quito is already the 6th in UTC.
        val quito = Calendar.getInstance(TimeZone.getTimeZone("America/Guayaquil")).apply {
            clear()
            set(2026, Calendar.DECEMBER, 5, 23, 30)
        }
        val (month, start) = StatsPeriods.today(quito)
        assertEquals(december2026, month)
        assertEquals(date(2026, 12, 5), start)
    }
}
