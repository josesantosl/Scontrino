package dev.josesantosl.scontrino.ocr.parse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AmountsAndDatesTest {

    @Test
    fun `amounts are read in cents`() {
        assertEquals(199L, Amounts.parseCents("1,99"))
        assertEquals(145L, Amounts.parseCents("1.45"))
        assertEquals(1667L, Amounts.parseCents("16,67"))
        assertEquals(-90L, Amounts.parseCents("-0,90"))
    }

    @Test
    fun `stray OCR marks around amounts are ignored`() {
        assertEquals(1667L, Amounts.parseCents("‘16,67"))
        assertEquals(199L, Amounts.parseCents("1,99."))
        assertEquals(55L, Amounts.parseCents("|0,55"))
    }

    @Test
    fun `a currency glued to the amount is ignored`() {
        assertEquals(712L, Amounts.parseCents("R$7,12"))
        assertEquals(199L, Amounts.parseCents("€1,99"))
        assertEquals(199L, Amounts.parseCents("1,99€"))
        assertEquals(402L, Amounts.parseCents("$4.02"))
        assertEquals(2699L, Amounts.parseCents("£26.99"))
        assertEquals(1250L, Amounts.parseCents("₹12.50"))
        assertEquals(310L, Amounts.parseCents("US$3.10"))
        assertEquals(310L, Amounts.parseCents("HK$3.10"))
        assertEquals(199L, Amounts.parseCents("1.99£"))
    }

    @Test
    fun `the sign before the currency is kept`() {
        assertEquals(-50L, Amounts.parseCents("-£0.50"))
        assertEquals(-90L, Amounts.parseCents("-€0,90"))
        assertEquals(-90L, Amounts.parseCents("~€0,90"))
    }

    @Test
    fun `a currency symbol alone or with letters only is not an amount`() {
        assertNull(Amounts.parseCents("£"))
        assertNull(Amounts.parseCents("EUR"))
        assertNull(Amounts.parseCents("€/kg"))
    }

    @Test
    fun `a tilde is a misread minus`() {
        assertEquals(-90L, Amounts.parseCents("~0,90"))
    }

    @Test
    fun `things that are not amounts are rejected`() {
        assertNull(Amounts.parseCents("1768"))      // total with the comma lost
        assertNull(Amounts.parseCents("19,9"))      // one decimal
        assertNull(Amounts.parseCents("22%"))
        assertNull(Amounts.parseCents("17:24"))
        assertNull(Amounts.parseCents("0755-9021"))
        assertNull(Amounts.parseCents("ARANCIA"))
    }

    @Test
    fun `VAT rates are read with surrounding marks`() {
        assertEquals(22.0, Amounts.parsePercent("22%")!!, 0.0)
        assertEquals(22.0, Amounts.parsePercent("/22%")!!, 0.0)
        assertEquals(10.0, Amounts.parsePercent("10%.")!!, 0.0)
        assertEquals(4.0, Amounts.parsePercent("4,0%")!!, 0.0)
        assertNull(Amounts.parsePercent("1,99"))
    }

    @Test
    fun `amounts are formatted with a comma`() {
        assertEquals("1,99", Amounts.format(199))
        assertEquals("0,05", Amounts.format(5))
        assertEquals("-0,90", Amounts.format(-90))
    }

    @Test
    fun `dates with time in common formats`() {
        assertEquals(ReceiptDate(2026, 8, 17, 17, 24), ReceiptDateParser.find(listOf("17-08-2026 17:24")))
        assertEquals(
            ReceiptDate(2026, 11, 7, 9, 40),
            ReceiptDateParser.find(listOf("RESTO 0,00", "07/11/2026 09:40  DOC. N0106-0021"))
        )
        assertEquals(ReceiptDate(2026, 3, 5), ReceiptDateParser.find(listOf("05.03.26")))
    }

    @Test
    fun `slashed zeros read as 9 or at sign are fixed when the date is impossible`() {
        assertEquals(ReceiptDate(2026, 8, 17, 17, 24), ReceiptDateParser.find(listOf("17-98-2026 17:24")))
        assertEquals(ReceiptDate(2026, 8, 17, 17, 24), ReceiptDateParser.find(listOf("17-@8-2026 17:24")))
        // Year and minutes too; one "9" at a time, so "99" minutes are 09, not 00.
        assertEquals(ReceiptDate(2026, 11, 20, 15, 9), ReceiptDateParser.find(listOf("20-11-2926 15:99")))
        assertEquals(ReceiptDate(2019, 5, 3), ReceiptDateParser.find(listOf("03-05-2019")))
    }

    @Test
    fun `year first dates`() {
        assertEquals(ReceiptDate(2026, 11, 8), ReceiptDateParser.find(listOf("2026/11/08 TIENDA:5 POS:202 <A>")))
        assertEquals(ReceiptDate(2026, 3, 5, 14, 2), ReceiptDateParser.find(listOf("2026-03-05 14:02")))
    }

    @Test
    fun `German dates with dots and a four digit year`() {
        assertEquals(ReceiptDate(2019, 1, 30, 14, 33), ReceiptDateParser.find(listOf("30.01.2019 14:33")))
        assertEquals(ReceiptDate(2026, 3, 5), ReceiptDateParser.find(listOf("05.03.2026"), monthFirst = true))
    }

    @Test
    fun `month first only in the US`() {
        assertEquals(ReceiptDate(2026, 3, 5, 18, 2), ReceiptDateParser.find(listOf("03/05/2026 18:02"), monthFirst = true))
        assertEquals(ReceiptDate(2026, 11, 20), ReceiptDateParser.find(listOf("11/20/26"), monthFirst = true))
        // Only possible day first: still read, e.g. a receipt from abroad.
        assertEquals(ReceiptDate(2026, 8, 17), ReceiptDateParser.find(listOf("17/08/2026"), monthFirst = true))
        // Slashed zero misread, month first: "98" is the 08th.
        assertEquals(ReceiptDate(2026, 11, 8), ReceiptDateParser.find(listOf("11/98/2026"), monthFirst = true))
        // Elsewhere, unchanged.
        assertEquals(ReceiptDate(2026, 5, 3), ReceiptDateParser.find(listOf("03/05/2026")))
        assertNull(ReceiptDateParser.find(listOf("11/20/2026")))

        assertTrue(ReceiptDateParser.monthFirstFor(Locale.US))
        assertTrue(ReceiptDateParser.monthFirstFor(Locale.forLanguageTag("es-US")))
        assertFalse(ReceiptDateParser.monthFirstFor(Locale.UK))
        assertFalse(ReceiptDateParser.monthFirstFor(Locale.GERMANY))
        assertFalse(ReceiptDateParser.monthFirstFor(Locale.ENGLISH))
    }

    @Test
    fun `numbers that only look like dates are ignored`() {
        assertNull(ReceiptDateParser.find(listOf("DOCUMENTO N. 0755-9021", "tel:+39 800 919024")))
        assertNull(ReceiptDateParser.find(listOf("45-13-2026")))
    }
}
