package dev.josesantosl.scontrino.data.catalog

import dev.josesantosl.scontrino.ocr.parse.ReceiptParser
import dev.josesantosl.scontrino.ocr.ReceiptRow
import dev.josesantosl.scontrino.ocr.OcrWord
import dev.josesantosl.scontrino.ocr.BoundingBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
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
        assertTrue(bundled.mapNotNull { it.color }.all { it ushr 24 == 0xFFL })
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
            {"name": "A", "color": "#123456", "vatNumbers": ["1", "2"]},
            {"name": "B"}
        ]}"""
        assertEquals(
            listOf(
                KnownStore("A", 0xFF123456L, listOf("1", "2")),
                KnownStore("B", null, emptyList()),
            ),
            StoreCatalog.parse(json),
        )
    }

    @Test
    fun `suggestions - own stores first, catalog after, without repeating`() {
        val own = listOf("Lidl Via Lancia", "lidl")
        val known = listOf("Lidl", "Aldi", "Carrefour")

        assertEquals(listOf("Lidl Via Lancia"), StoreSuggestions.filter("lidl", own, known))
        assertEquals(listOf("Lidl Via Lancia", "lidl"), StoreSuggestions.filter("li", own, known))
        assertEquals(listOf("Carrefour"), StoreSuggestions.filter("carre", own, known))
    }

    @Test
    fun `suggestions ignore accents and need something typed`() {
        val known = listOf("Intermarché", "Monoprix")

        assertEquals(listOf("Intermarché"), StoreSuggestions.filter("interm", emptyList(), known))
        assertEquals(listOf("Intermarché"), StoreSuggestions.filter("MARCHE", emptyList(), known))
        assertEquals(emptyList<String>(), StoreSuggestions.filter(" ", emptyList(), known))
        assertEquals(emptyList<String>(), StoreSuggestions.filter("intermarche", emptyList(), known))
    }

    private fun row(text: String): ReceiptRow {
        val words = text.split(" ").map { OcrWord(it, BoundingBox(0, 0, 10, 10), 95f) }
        return ReceiptRow(words = words, segmentWords = listOf(words))
    }
}
