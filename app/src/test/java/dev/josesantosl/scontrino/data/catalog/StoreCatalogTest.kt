package dev.josesantosl.scontrino.data.catalog

import dev.josesantosl.scontrino.ocr.parse.ReceiptParser
import dev.josesantosl.scontrino.ocr.ReceiptRow
import dev.josesantosl.scontrino.ocr.OcrWord
import dev.josesantosl.scontrino.ocr.BoundingBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import dev.josesantosl.scontrino.data.model.Store
import java.io.File
import java.text.Normalizer
import java.util.Locale

class StoreCatalogTest {

    private val bundled: List<KnownStore> by lazy {
        StoreCatalog.parse(File("src/main/assets/stores.json").readText())
    }

    @Test
    fun `the bundled catalog parses`() {
        assertTrue(bundled.size >= 30)
        assertTrue(bundled.all { it.name.isNotBlank() && it.name == it.name.trim() })
    }

    @Test
    fun `no chain is listed twice, even with other case or accents`() {
        val keys = bundled.map {
            Normalizer.normalize(it.name, Normalizer.Form.NFD)
                .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
                .lowercase(Locale.ROOT)
        }
        assertEquals(keys.distinct(), keys)
        val vats = bundled.flatMap { it.vatNumbers }
        assertEquals(vats.distinct(), vats)
    }

    @Test
    fun `colours are opaque`() {
        assertEquals(0xFF0050AAL, bundled.single { it.name == "Lidl" }.color)
        assertTrue((bundled.mapNotNull { it.color } + bundled.flatMap { it.countryColors.values }).all { it ushr 24 == 0xFFL })
    }

    @Test
    fun `a chain named alike in two countries takes the colour of the user's region`() {
        val coop = bundled.single { it.name == "Coop" }
        assertEquals(0xFFFF5404L, coop.colorIn(setOf("CH")))
        assertEquals(0xFFE30613L, coop.colorIn(setOf("IT")))
        assertEquals(0xFFE30613L, coop.colorIn(null))
        assertEquals(coop.countryColors.keys, coop.countryColors.keys.filterTo(HashSet()) { it in coop.countries })
    }

    @Test
    fun `tax ids are in the format the parser reads them`() {
        bundled.flatMap { it.vatNumbers }.forEach { vat ->
            val label = if (vat.first().isLetter()) "CIF: $vat" else "P.IVA $vat"
            assertEquals(label, vat, ReceiptParser.parse(listOf(row(label))).vatNumber)
        }
    }

    @Test
    fun `parse reads optional fields`() {
        val json = """{"stores": [
            {"name": "A", "color": "#123456", "vatNumbers": ["1", "2"], "countries": ["IT"]},
            {"name": "B"}
        ]}"""
        assertEquals(
            listOf(
                KnownStore("A", 0xFF123456L, listOf("1", "2"), listOf("IT")),
                KnownStore("B", null, emptyList()),
            ),
            StoreCatalog.parse(json),
        )
    }

    @Test
    fun `the bundled chains say where they are`() {
        assertTrue(bundled.all { it.countries.isNotEmpty() && it.countries.all { c -> c.matches(Regex("[A-Z]{2}")) } })
    }

    private fun chain(name: String, vararg countries: String) = KnownStore(name, null, emptyList(), countries.toList())

    @Test
    fun `suggestions - own stores first, catalog after, without repeating`() {
        val own = listOf("Lidl Via Lancia", "lidl")
        val known = listOf(chain("Lidl", "IT"), chain("Aldi", "IT"), chain("Carrefour", "IT"))

        assertEquals(listOf("Lidl Via Lancia"), StoreSuggestions.filter("lidl", own, known, null))
        assertEquals(listOf("Lidl Via Lancia", "lidl"), StoreSuggestions.filter("li", own, known, null))
        assertEquals(listOf("Carrefour"), StoreSuggestions.filter("carre", own, known, null))
    }

    @Test
    fun `suggestions ignore accents and need something typed`() {
        val known = listOf(chain("Intermarché", "FR"), chain("Monoprix", "FR"))

        assertEquals(listOf("Intermarché"), StoreSuggestions.filter("INTÉRM", emptyList(), known, null))
        assertEquals(emptyList<String>(), StoreSuggestions.filter(" ", emptyList(), known, null))
        assertEquals(emptyList<String>(), StoreSuggestions.filter("intermarche", emptyList(), known, null))
    }

    @Test
    fun `chains are suggested from the start of a word, sooner in the user's region`() {
        val known = listOf(chain("Walmart", "US"), chain("Pingo Doce", "PT"), chain("Intermarché", "FR", "PT"))
        val italy = setOf("IT")
        val portugal = setOf("PT")

        // Inside a word: never.
        assertEquals(emptyList<String>(), StoreSuggestions.filter("marche", emptyList(), known, portugal))
        // Region unknown or another one: from the 4th letter.
        assertEquals(emptyList<String>(), StoreSuggestions.filter("wal", emptyList(), known, null))
        assertEquals(listOf("Walmart"), StoreSuggestions.filter("walm", emptyList(), known, italy))
        // The user's region: from the 2nd letter, and first.
        assertEquals(emptyList<String>(), StoreSuggestions.filter("in", emptyList(), known, italy))
        assertEquals(listOf("Intermarché"), StoreSuggestions.filter("in", emptyList(), known, portugal))
        assertEquals(listOf("Pingo Doce"), StoreSuggestions.filter("do", emptyList(), known, portugal))
    }

    @Test
    fun `region - the user's stores and tax ids first, the system region only if the currency agrees`() {
        val catalog = listOf(chain("Bennet", "IT"), chain("Lidl", "IT", "ES"), chain("Mercadona", "ES", "PT"))

        assertEquals(setOf("IT"), SuggestionRegion.of(listOf(Store(1, "bennet ")), catalog, "US", "USD"))
        // Chains in several countries tell nothing.
        assertEquals(null, SuggestionRegion.of(listOf(Store(1, "Lidl"), Store(2, "Mercadona")), catalog, "US", "EUR"))
        assertEquals(
            setOf("ES", "DE"),
            SuggestionRegion.of(
                listOf(Store(1, "Mi súper", vatNumber = "A46103834"), Store(2, "Laden", vatNumber = "DE123456789")),
                catalog, "IT", "EUR",
            ),
        )
        assertEquals(setOf("IT"), SuggestionRegion.of(emptyList(), catalog, "it", "EUR"))
        // English (US) phone whose user switched to euros: unknown, not a wrong guess.
        assertEquals(null, SuggestionRegion.of(emptyList(), catalog, "US", "EUR"))
        assertEquals(null, SuggestionRegion.of(emptyList(), catalog, "", "USD"))
    }

    @Test
    fun `the bundled tax ids are recognised by country`() {
        val countries = bundled.flatMap { chain -> chain.vatNumbers.map { it to chain.countries } }
        countries.forEach { (vat, where) -> assertTrue(vat, SuggestionRegion.countryOfTaxId(vat) in where) }
    }

    private fun row(text: String): ReceiptRow {
        val words = text.split(" ").map { OcrWord(it, BoundingBox(0, 0, 10, 10), 95f) }
        return ReceiptRow(words = words, segmentWords = listOf(words))
    }
}
