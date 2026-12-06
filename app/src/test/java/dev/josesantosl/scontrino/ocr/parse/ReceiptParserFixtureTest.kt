package dev.josesantosl.scontrino.ocr.parse

import dev.josesantosl.scontrino.ocr.OcrFixtures
import dev.josesantosl.scontrino.ocr.ReceiptRowBuilder
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/**
 * The whole pipeline after OCR (rows → parser) on real receipts: every fixture under
 * src/test/resources/ocr/ with an "expected" block is parsed and compared with it.
 *
 * "expected" is what the parser must get from that OCR reading, misreads included; what
 * is printed on the paper goes in the "note" fields (free text, never compared).
 * - "items", in order: "name" and "price" ("1,95"). "discount", "quantity",
 *   "weightGrams", "code" and "correctedFrom" (the price as read, when the sum check
 *   changed it) are always compared, absent meaning none. "vatCode", "vatRate" and
 *   "rows" are compared only when given.
 * - "total", "date" ("2026-12-06 10:46"), "vatNumber" and "tax" are always compared,
 *   absent meaning null; "consistent" defaults to true; "unparsedRows" is compared
 *   only when given.
 */
@RunWith(Parameterized::class)
class ReceiptParserFixtureTest(private val fixture: String) {

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun fixtures(): List<String> = OcrFixtures.names().filter { OcrFixtures.json(it).has("expected") }
    }

    @Test
    fun `parses as expected`() {
        val expected = OcrFixtures.json(fixture).getJSONObject("expected")
        val receipt =
            ReceiptParser.parse(ReceiptRowBuilder.build(OcrFixtures.words(fixture), useEngineLines = true))

        val items = expected.getJSONArray("items").objects()
        assertEquals(
            "items",
            items.map(::describe),
            receipt.items.mapIndexed { i, item -> describe(item, items.getOrNull(i)) },
        )
        assertEquals("total", expected.text("total"), receipt.totalCents?.let(Amounts::format))
        assertEquals("consistent", expected.optBoolean("consistent", true), receipt.isConsistent)
        assertEquals("tax", expected.text("tax"), receipt.taxCents?.let(Amounts::format))
        assertEquals("date", expected.text("date"), receipt.date?.let(::describe))
        assertEquals("vatNumber", expected.text("vatNumber"), receipt.vatNumber)
        if (expected.has("unparsedRows")) {
            assertEquals("unparsedRows", expected.getJSONArray("unparsedRows").strings(), receipt.unparsedRows)
        }
    }

    // Items are compared as one line of text each, so that a failure shows the whole list.

    private fun describe(item: JSONObject): String = listOfNotNull(
        item.getString("name"),
        item.getString("price"),
        item.text("discount")?.let { "discount $it" },
        item.optInt("quantity", 1).takeIf { it != 1 }?.let { "x$it" },
        item.number("weightGrams")?.let { "${grams(it)} g" },
        item.text("code")?.let { "code $it" },
        item.text("correctedFrom")?.let { "read $it" },
        if (item.has("vatCode")) "VAT ${item.text("vatCode")}" else null,
        if (item.has("vatRate")) "VAT rate ${item.number("vatRate")}" else null,
        if (item.has("rows")) "rows ${item.getJSONArray("rows").ints()}" else null,
    ).joinToString(" | ")

    /** [item] as [describe] shows the expected one; [expected] says which optional fields to show. */
    private fun describe(item: ParsedItem, expected: JSONObject?): String = listOfNotNull(
        item.name,
        Amounts.format(item.priceCents),
        item.discountCents.takeIf { it != 0L }?.let { "discount ${Amounts.format(it)}" },
        item.quantity.takeIf { it != 1 }?.let { "x$it" },
        item.weightGrams?.let { "${grams(it)} g" },
        item.code?.let { "code $it" },
        item.correctedFromCents?.let { "read ${Amounts.format(it)}" },
        if (expected?.has("vatCode") == true) "VAT ${item.vatCode}" else null,
        if (expected?.has("vatRate") == true) "VAT rate ${item.vatRate}" else null,
        if (expected?.has("rows") == true) "rows ${item.rows}" else null,
    ).joinToString(" | ")

    private fun describe(date: ReceiptDate): String {
        val day = "%04d-%02d-%02d".format(date.year, date.month, date.day)
        return if (date.hour != null && date.minute != null) "$day %02d:%02d".format(date.hour, date.minute) else day
    }

    private fun grams(value: Double) = if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()

    private fun JSONObject.text(key: String): String? = if (isNull(key)) null else getString(key)

    private fun JSONObject.number(key: String): Double? = if (isNull(key)) null else getDouble(key)

    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }

    private fun JSONArray.strings() = (0 until length()).map { getString(it) }

    private fun JSONArray.ints() = (0 until length()).map { getInt(it) }
}
