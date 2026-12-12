package dev.josesantosl.scontrino.ocr.parse

import dev.josesantosl.scontrino.ocr.BoundingBox
import dev.josesantosl.scontrino.ocr.OcrFixtures
import dev.josesantosl.scontrino.ocr.OcrWord
import dev.josesantosl.scontrino.ocr.ReceiptRow
import dev.josesantosl.scontrino.ocr.ReceiptRowBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Parser rules on hand-written rows; each argument of [row] is a column. */
class ReceiptParserTest {

    /** "word@80" sets the OCR confidence of that word (default 95); a lone "@" is text. */
    private fun row(vararg segments: String): ReceiptRow {
        val segmentWords = segments.map { segment ->
            segment.split(" ").filter { it.isNotBlank() }.map { token ->
                val confidence = token.substringAfterLast('@', "").toFloatOrNull()
                val text = if (confidence != null) token.substringBeforeLast('@') else token
                OcrWord(text, BoundingBox(0, 0, 10, 10), confidence ?: 95f)
            }
        }
        return ReceiptRow(words = segmentWords.flatten(), segmentWords = segmentWords)
    }

    /**
     * A row with real positions: each segment starts at its x; words are 20 px per
     * character with 20 px gaps, as on a ~1300 px wide receipt photo.
     */
    private fun placedRow(vararg segments: Pair<Int, String>): ReceiptRow {
        val segmentWords = segments.map { (x, segment) ->
            var left = x
            segment.split(" ").filter { it.isNotBlank() }.map { text ->
                OcrWord(text, BoundingBox(left, 0, left + 20 * text.length, 40), 95f).also {
                    left += 20 * text.length + 20
                }
            }
        }
        return ReceiptRow(words = segmentWords.flatten(), segmentWords = segmentWords)
    }

    /** Crai's header: DESCRIZIONE at the left, PREZZO(€) centred at x 1010, IVA right of it. */
    private val craiHeader = placedRow(140 to "DESCRIZIONE", 920 to "PREZZO(€) IVA")

    @Test
    fun `items between the column header and the total`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("SUPERMERCATO PROVA"),
                row("DESCRIZIONE", "IVA PREZZO"),
                row("PANE", "4%", "1,20"),
                row("LATTE", "10%", "0,99"),
                row("TOTALE", "2,19"),
            )
        )
        assertEquals(listOf("PANE", "LATTE"), parsed.items.map { it.name })
        assertEquals(listOf(120L, 99L), parsed.items.map { it.priceCents })
        assertEquals(listOf(4.0, 10.0), parsed.items.map { it.vatRate })
        assertEquals(219L, parsed.totalCents)
        assertTrue(parsed.isConsistent)
        assertEquals(listOf("SUPERMERCATO PROVA"), parsed.headerLines)
    }

    @Test
    fun `a G misread as 6 after a round pack weight is restored`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("DESCRIZIONE", "IVA PREZZO"),
                row("MOZZARELLA 1256", "4%", "0,89"),
                row("TIRAMISU 2X906", "10%", "2,99"),
                row("PESTO 190G", "10%", "2,59"),
                row("BIRRA 1246", "22%", "1,00"),
                row("TOTALE", "7,47"),
            )
        )
        assertEquals(
            listOf("MOZZARELLA 125G", "TIRAMISU 2X90G", "PESTO 190G", "BIRRA 1246"),
            parsed.items.map { it.name },
        )
    }

    @Test
    fun `German - count before the name, Einzelpreis is per unit, Zwischensumme is not paid`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("2 * NASENSPRAY 10ML"),
                row("01234567", "Einzelpreis", "EUR", "4,50"),
                row("1 * PFLASTER"),
                row("07654321", "EUR", "2,00"),
                row("Zwischensumme", "EUR", "11,00"),
                row("zu zahlen", "EUR", "11,00"),
                row("incl. MWST 19,00 %", "EUR", "1,76"),
                row("gegeben bar", "EUR", "20,00"),
                row("zurück", "EUR", "9,00"),
            )
        )
        assertEquals(listOf("NASENSPRAY 10ML", "PFLASTER"), parsed.items.map { it.name })
        assertEquals(listOf("01234567", "07654321"), parsed.items.map { it.code })
        assertEquals(listOf(2, 1), parsed.items.map { it.quantity })
        assertEquals(listOf(900L, 200L), parsed.items.map { it.priceCents })
        assertEquals(1100L, parsed.totalCents)
        assertTrue(parsed.isConsistent)
        // VAT included in the prices: nothing added on top.
        assertNull(parsed.taxCents)
    }

    @Test
    fun `French - TOTAL HT and TVA are not the total, NET A PAYER closes the list`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("BAGUETTE", "1,10"),
                row("LAIT DEMI-ECREME", "0,99"),
                row("NET A PAYER", "2,09"),
                row("TOTAL HT", "1,98"),
                row("TVA 5,5%", "0,11"),
                row("CARTE BANCAIRE", "2,09"),
                row("RENDU", "0,00"),
            )
        )
        assertEquals(listOf("BAGUETTE", "LAIT DEMI-ECREME"), parsed.items.map { it.name })
        assertEquals(209L, parsed.totalCents)
        assertTrue(parsed.isConsistent)
        assertNull(parsed.taxCents)
    }

    @Test
    fun `French - SOUS-TOTAL closes the list, TOTAL TTC is the total, not TOTAL HT`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("BAGUETTE", "1,10"),
                row("FROMAGE", "3,50"),
                row("FROMAGE", "-0,50"),
                row("SOUS-TOTAL", "4,60"),
                row("TOTAL HT", "3,89"),
                row("TOTAL TTC", "4,10"),
                row("ESPECES", "5,00"),
            )
        )
        // The discount line is a negative amount on the item above.
        assertEquals(410L, parsed.totalCents)
        assertTrue(parsed.isConsistent)
    }

    @Test
    fun `units column - quantity, unit price left out of the name, weights`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("Descripción", "P. Unit", "Imp.(€)"),
                row("1 PAN DE MOLDE", "1,45"),
                row("2 LECHE ENTERA", "0,89", "1,78"),
                row("1 PLATANO"),
                row("1,378 kg", "3,15 €/kg", "4,34"),
                row("1 TOMATE PERA", "1,20"),
                row("0,512 kg", "2,35 €/kg", "1,20"),
                row("TOTAL (€)", "8,77"),
            )
        )
        assertEquals(
            listOf("PAN DE MOLDE", "LECHE ENTERA", "PLATANO", "TOMATE PERA"),
            parsed.items.map { it.name }
        )
        assertEquals(listOf(1, 2, 1, 1), parsed.items.map { it.quantity })
        assertEquals(listOf(145L, 178L, 434L, 120L), parsed.items.map { it.priceCents })
        // Under a name without price, or under an item with that price.
        assertEquals(listOf(null, null, 1378.0, 512.0), parsed.items.map { it.weightGrams })
        // A weight line belongs to its item, to show it from the photo.
        assertEquals(listOf(listOf(1), listOf(2), listOf(3, 4), listOf(5, 6)), parsed.items.map { it.rows })
        assertTrue(parsed.unparsedRows.isEmpty())
        assertTrue(parsed.isConsistent)
    }

    @Test
    fun `US - weights in pounds, under a name or under the item they multiply to`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("BANANAS", "1.26"),
                row("2.18 lb @ 1 lb /0.58"),
                row("GALA APPLES"),
                row("1.25 lb @ 2.99 /lb", "3.74"),
                row("GRAPES"),
                row("0.84 Ib @ $3.49/lb", "2.93"),
                row("TOTAL", "7.93"),
            )
        )
        assertEquals(listOf("BANANAS", "GALA APPLES", "GRAPES"), parsed.items.map { it.name })
        assertEquals(listOf(126L, 374L, 293L), parsed.items.map { it.priceCents })
        assertEquals(listOf(988.8, 567.0, 381.0), parsed.items.map { Math.round(it.weightGrams!! * 10) / 10.0 })
        assertTrue(parsed.unparsedRows.isEmpty())
        assertTrue(parsed.isConsistent)
    }

    @Test
    fun `German - weight and price per kg under the item it multiplies to`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("BANANE", "1,79 A"),
                row("0,852 kg x", "2,10 EUR/kg"),
                row("SUMME", "1,79"),
            )
        )
        assertEquals(listOf(852.0), parsed.items.map { it.weightGrams })
        assertTrue(parsed.unparsedRows.isEmpty())
    }

    @Test
    fun `a few rows starting with a number are not a units column`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("DESCRIZIONE", "PREZZO"),
                row("7 CEREALI", "2,10"),
                row("PANE", "1,20"),
                row("LATTE", "0,99"),
                row("YOGURT", "0,79"),
                row("TOTALE", "5,08"),
            )
        )
        assertEquals(listOf("7 CEREALI", "PANE", "LATTE", "YOGURT"), parsed.items.map { it.name })
    }

    @Test
    fun `VAT table base plus tax fixes a large total misread on both lines`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("PAN", "1,45"),
                row("TOMATE", "2,95"), // printed 2,35
                row("TOTAL (€)", "3,20"), // printed 3,80
                row("TARJETA BANCARIA", "3,20"),
                row("IVA", "BASE IMPONIBLE (€)", "CUOTA (€)"),
                row("4%", "3,65", "0,15"),
                row("TOTAL", "3,65", "0,15"),
            )
        )
        // 3,65 + 0,15 is one character from the 3,20 read twice: the real total, and
        // with it the misread price can be corrected.
        assertEquals(380L, parsed.totalCents)
        assertEquals(295L, parsed.items[1].correctedFromCents)
        assertTrue(parsed.isConsistent)
    }

    @Test
    fun `VAT table far from the printed total does not replace it`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("PAN", "1,45"),
                row("TOMATE", "2,35"),
                row("TOTAL (€)", "3,80"),
                row("IVA", "BASE IMPONIBLE (€)", "CUOTA (€)"),
                row("TOTAL", "5,65", "0,15"), // misread base
            )
        )
        assertEquals(380L, parsed.totalCents)
        assertTrue(parsed.isConsistent)
    }

    @Test
    fun `Spanish CIF alone on a line, with a valid control character`() {
        assertEquals("A46103834", ReceiptParser.parse(listOf(row("A-46103834"))).vatNumber)
        assertNull(ReceiptParser.parse(listOf(row("A-46103835"))).vatNumber)
        assertEquals("A46103834", ReceiptParser.parse(listOf(row("CIF: A-46103834"))).vatNumber)
        assertTrue(SpanishCif.isValid("B12345674"))
    }

    @Test
    fun `US sales tax is added on top of the items, past a subtotal equal to them`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("WALMART"),
                row("MILK", "3.49"),
                row("BREAD", "2.51"),
                row("SUBTOTAL", "6.00"),
                row("TAX 1 8.000 %", "0.48"),
                row("TOTAL", "6.48"),
                row("VISA TEND", "6.48"),
            )
        )
        assertEquals(listOf("MILK", "BREAD"), parsed.items.map { it.name })
        assertEquals(48L, parsed.taxCents)
        assertEquals(648L, parsed.totalCents)
        assertTrue(parsed.isConsistent)
        assertTrue(parsed.items.all { it.correctedFromCents == null })
    }

    @Test
    fun `state and city taxes add up to the tax`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("COFFEE", "10.00"),
                row("SUBTOTAL", "10.00"),
                row("STATE TAX", "0.40"),
                row("CITY TAX", "0.20"),
                row("TOTAL", "10.60"),
            )
        )
        assertEquals(60L, parsed.taxCents)
        assertEquals(1060L, parsed.totalCents)
        assertTrue(parsed.isConsistent)
    }

    @Test
    fun `a subtotal that names the tax is not the tax`() {
        // Items misread: 5,10 plus the subtotal 2,20 happens to make what was paid, 7,30.
        val parsed = ReceiptParser.parse(
            listOf(
                row("PAN", "5.10"),
                row("Subtotal sin IVA", "2.20"),
                row("IVA 15%", "0.33"),
                row("TOTAL", "7.30"),
            )
        )
        assertNull(parsed.taxCents)
        assertFalse(parsed.isConsistent)
    }

    @Test
    fun `VAT included in the prices is not added`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("DESCRIZIONE", "PREZZO"),
                row("PANE", "1,20"),
                row("LATTE", "0,99"),
                row("TOTALE COMPLESSIVO", "2,19"),
                row("DI CUI IVA", "0,14"),
                row("PAGAMENTO CONTANTE", "2,19"),
            )
        )
        assertNull(parsed.taxCents)
        assertEquals(219L, parsed.totalCents)
        assertTrue(parsed.isConsistent)
    }

    @Test
    fun `Ecuadorian VAT breakdown is included in the prices, even if a line matches by chance`() {
        // Prices include IVA: SUBTOTAL 15% is the base, IVA 15% its tax, TOTAL what was paid.
        // "VALOR TOTAL" repeats the total plus the IVA, as if it were a total with tax added.
        val parsed = ReceiptParser.parse(
            listOf(
                row("CODIGO DESCR.", "CANT. P.UNIT. VALOR"),
                row("000178 MADURO", "2.87"),
                row("000201 LECHE", "1.15"),
                row("SUBTOTAL 15%", "3.50"),
                row("IVA 15%", "0.52"),
                row("TOTAL", "4.02"),
                row("VALOR TOTAL", "4.54"),
                row("EFECTIVO", "4.02"),
            )
        )
        assertNull(parsed.taxCents)
        assertEquals(402L, parsed.totalCents)
        assertTrue(parsed.isConsistent)
    }

    @Test
    fun `discount lines reduce the previous item`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("DESCRIZIONE", "PREZZO"),
                row("353406 CONT.LEGGEREZZA G", "2,99 B"),
                row("Sconto Art. 30%", "-0,90"),
                row("TOTALE", "2,09"),
            )
        )
        val item = parsed.items.single()
        assertEquals("CONT.LEGGEREZZA G", item.name)
        assertEquals("353406", item.code)
        assertEquals("B", item.vatCode)
        assertEquals(90L, item.discountCents)
        assertEquals(listOf(1, 2), item.rows)
        assertTrue(parsed.isConsistent)
    }

    @Test
    fun `a quantity line belongs to the item it multiplies, before or after it`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("DESCRIZIONE", "PREZZO"),
                row("2 x 0,79"),
                row("YOGURT", "1,58"),
                row("PANE", "1,98"),
                row("Cad 0,99 Pz. 2"),
                row("TOTALE", "3,56"),
            )
        )
        assertEquals(listOf(2, 2), parsed.items.map { it.quantity })
        assertEquals(listOf(listOf(1, 2), listOf(3, 4)), parsed.items.map { it.rows })
    }

    @Test
    fun `a Sconto line is a discount even if the minus was lost`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("ARTICOLO", "2,99"),
                row("Sconto Art. 30%", "0,90"),
                row("TOTALE", "2,09"),
            )
        )
        assertEquals(90L, parsed.items.single().discountCents)
    }

    @Test
    fun `VAT letters use the legend printed on the receipt`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("ARTICOLO", "2,99 C"),
                row("TOTALE", "2,99"),
                row("C: IVA 10,0%"),
            )
        )
        assertEquals(10.0, parsed.items.single().vatRate!!, 0.0)
    }

    @Test
    fun `a name whose price fell on the next row is joined`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("COLA"),
                row("22%", "0,55"),
                row("TOTALE", "0,55"),
            )
        )
        assertEquals("COLA", parsed.items.single().name)
        assertEquals(55L, parsed.items.single().priceCents)
        assertEquals(listOf(0, 1), parsed.items.single().rows)
    }

    @Test
    fun `a price with the VAT letter glued on is read under the price column`() {
        val parsed = ReceiptParser.parse(
            listOf(
                craiHeader,
                placedRow(210 to "WHISKAS TEMPTATIONS", 1090 to "1,99L"),
                placedRow(210 to "TOTALE COMPLESSIVO", 1090 to "1,99"),
            )
        )
        assertEquals("WHISKAS TEMPTATIONS", parsed.items.single().name)
        assertEquals(199L, parsed.items.single().priceCents)
    }

    @Test
    fun `a glued amount is not a price without a column header`() {
        val parsed = ReceiptParser.parse(
            listOf(
                placedRow(210 to "WHISKAS TEMPTATIONS", 1090 to "1,99L"),
                placedRow(210 to "TOTALE", 1090 to "1,99"),
            )
        )
        assertTrue(parsed.items.isEmpty())
    }

    @Test
    fun `litres at the end of a wrapped name are not a price`() {
        // "0,75L" ends far left of the price column: the price is on the next row.
        val parsed = ReceiptParser.parse(
            listOf(
                craiHeader,
                placedRow(210 to "BIRRA MORETTI 0,75L"),
                placedRow(1090 to "1,29 L"),
                placedRow(210 to "TOTALE COMPLESSIVO", 1090 to "1,29"),
            )
        )
        assertEquals("BIRRA MORETTI 0,75L", parsed.items.single().name)
        assertEquals(129L, parsed.items.single().priceCents)
    }

    @Test
    fun `litres in a name with its price stay in the name`() {
        val parsed = ReceiptParser.parse(
            listOf(
                craiHeader,
                placedRow(210 to "ACQUA NATURALE 0,75L", 1090 to "0,39 L"),
                placedRow(210 to "VINO ROSSO 1,5L", 1090 to "3,99L"),
                placedRow(210 to "TOTALE COMPLESSIVO", 1090 to "4,38"),
            )
        )
        assertEquals(listOf("ACQUA NATURALE 0,75L", "VINO ROSSO 1,5L"), parsed.items.map { it.name })
        assertEquals(listOf(39L, 399L), parsed.items.map { it.priceCents })
    }

    @Test
    fun `specks as the first column are not the name, quotes are trimmed`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("DESCRIZIONE", "PREZZO(€) IVA"),
                row("| =", "SEITAN CRAI 2006", "2,49 L"),
                row("\"BURGER CRAI SPINACI", "2,59 L"),
                row("TOTALE COMPLESSIVO", "5,08"),
            )
        )
        assertEquals(listOf("SEITAN CRAI 200G", "BURGER CRAI SPINACI"), parsed.items.map { it.name })
        assertEquals(listOf(249L, 259L), parsed.items.map { it.priceCents })
    }

    @Test
    fun `an unreadable total falls back to the payment lines`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("ARTICOLO", "17,68"),
                row("TOTALE COMPLESSIVO E", "1768"),
                row("DI CUI IVA", "2.08"),
                row("PAGAMENTO ELETTRONICO", "17,68"),
                row("RESTO", "0,00"),
            )
        )
        assertEquals(1768L, parsed.totalCents)
    }

    @Test
    fun `a single misread price is corrected using the total`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("FALAFEL AGLIO", "1,99@96"),
                row("FALAFEL PICCANTE", "11,99@14"),
                row("TOTALE", "3,98"),
            )
        )
        val corrected = parsed.items[1]
        assertEquals(199L, corrected.priceCents)
        assertEquals(1199L, corrected.correctedFromCents)
        assertNull(parsed.items[0].correctedFromCents)
        assertTrue(parsed.isConsistent)
    }

    @Test
    fun `no correction when several prices could be the misread one`() {
        // 4 cents too many: 2,99 → 2,95 or 2,39 → 2,35 are both one digit away, and the
        // least confident read is not always the misread one (Kikkoman 3,99 vs wafer 1,79).
        val parsed = ReceiptParser.parse(
            listOf(
                row("ACQUA", "2,99@92"),
                row("FARINATA", "2,39@76"),
                row("TOTALE", "5,34"),
            )
        )
        assertEquals(listOf(299L, 239L), parsed.items.map { it.priceCents })
        assertFalse(parsed.isConsistent)
    }

    @Test
    fun `no correction when a row with an amount was left out of the items`() {
        // Two bags not read as items: some price one digit away from 1,00 more is a coincidence.
        val parsed = ReceiptParser.parse(
            listOf(
                row("TIRAS BACON", "1,87"),
                row("| ,12", "0,12@20"),
                row("TOT", "2,87"),
            )
        )
        assertNull(parsed.items.firstOrNull { it.correctedFromCents != null })
    }

    @Test
    fun `no correction when no price is one digit away`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("ARTICOLO", "2,99"),
                row("TOTALE", "7,50"),
            )
        )
        assertEquals(299L, parsed.items.single().priceCents)
        assertFalse(parsed.isConsistent)
    }

    @Test
    fun `ecuadorian layout - DESCR header, dot decimals, CAMBIO is not the total`() {
        // Names and numbers are made up; the layout is that of a real receipt.
        val parsed = ReceiptParser.parse(
            listOf(
                row("CORPORACION EJEMPLO S.A."),
                row("RUC:0990000000001"),
                row("CODIGO DESCR. CANT. P.UNIT.", "VALOR"),
                row("008336 HIELO 1", "0.99", "0.99"),
                row("001242 TILAPIA 1", "5.70", "5.70"),
                row("SUBTOTAL", "6.69"),
                row("TOTAL", "6.69"),
                row("CAMBIO", "3.31"),
                row("2026/11/08 TIENDA:5 POS:202"),
                row("NOMBRE : CLIENTE DE PRUEBA"),
                row("RUC/CED/PAS: 0900000000"),
                row("RUC Proveedor: 0990000000002"),
            )
        )
        assertEquals(listOf("008336", "001242"), parsed.items.map { it.code })
        assertEquals(listOf(99L, 570L), parsed.items.map { it.priceCents })
        assertEquals(669L, parsed.totalCents)
        assertTrue(parsed.isConsistent)
        assertEquals(ReceiptDate(2026, 11, 8), parsed.date)
        // The store's RUC, not the customer's id nor the e-invoicing provider's.
        assertEquals("0990000000001", parsed.vatNumber)
    }

    @Test
    fun `a product containing DESCR is not the column header`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("PANE", "1,20"),
                row("LECHE DESCREMADA", "0,99"),
                row("TOTALE", "2,19"),
            )
        )
        assertEquals(listOf("PANE", "LECHE DESCREMADA"), parsed.items.map { it.name })
    }

    @Test
    fun `brazilian NFC-e - codes, quantity lines with the line total, tax notice and change`() {
        // Made-up store and values, in the usual NFC-e layout (no real receipt yet).
        val parsed = ReceiptParser.parse(
            listOf(
                row("SUPERMERCADO EXEMPLO LTDA"),
                row("CNPJ: 11.222.333/0001-81"),
                row("CÓDIGO DESCRIÇÃO QTDE UN VL.UNIT VL.TOTAL"),
                row("001 7891000100103 LEITE INTEGRAL 1L"),
                row("2 UN X 4,99", "9,98"),
                row("002 7896000000017 ARROZ TIPO 1 5KG 1UN X 22,90", "22,90"),
                row("003 7890000000024 BANANA PRATA", "3,49"),
                row("QTD. TOTAL DE ITENS", "4"),
                row("VALOR TOTAL R$", "36,37"),
                row("FORMA DE PAGAMENTO VALOR PAGO R$"),
                row("Dinheiro", "50,00"),
                row("TROCO R$", "13,63"),
                row("Tributos Totais Incidentes (Lei Federal 12.741/2012)", "R$7,12"),
                row("CONSUMIDOR - CPF 123.456.789-00"),
                row("Emissão: 21/11/2026 10:15:32"),
            )
        )
        assertEquals(listOf("LEITE INTEGRAL 1L", "ARROZ TIPO 1 5KG", "BANANA PRATA"), parsed.items.map { it.name })
        assertEquals(listOf("7891000100103", "7896000000017", "7890000000024"), parsed.items.map { it.code })
        assertEquals(listOf(998L, 2290L, 349L), parsed.items.map { it.priceCents })
        assertEquals(listOf(2, 1, 1), parsed.items.map { it.quantity })
        assertEquals(3637L, parsed.totalCents)
        assertTrue(parsed.isConsistent)
        assertNull(parsed.taxCents)
        assertEquals(ReceiptDate(2026, 11, 21, 10, 15), parsed.date)
        assertEquals("11222333000181", parsed.vatNumber)
    }

    @Test
    fun `quantity inside a brazilian item line is taken out of the name`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("DESCRIÇÃO", "VL.TOTAL"),
                row("LEITE INTEGRAL 3 UN 4,50", "13,50"),
                row("VALOR TOTAL R$", "13,50"),
            )
        )
        val item = parsed.items.single()
        assertEquals("LEITE INTEGRAL", item.name)
        assertEquals(3, item.quantity)
        assertEquals(1350L, item.priceCents)
    }

    @Test
    fun `portuguese receipt - store NIF, discount, Multibanco, IVA included`() {
        // Made-up store and values.
        val parsed = ReceiptParser.parse(
            listOf(
                row("MERCADO EXEMPLO, S.A."),
                row("NIF: 500 100 144"),
                row("Descrição", "IVA Valor"),
                row("LEITE MEIO GORDO", "C 0,79"),
                row("2 X 0,79"),
                row("PÃO DE FORMA", "1,58 C"),
                row("Desconto Imediato", "-0,30"),
                row("TOTAL A PAGAR", "2,07"),
                row("Multibanco", "2,07"),
                row("Troco", "0,00"),
                row("C 6% 1,95 0,12"),
                row("Contribuinte n.º: 999999990"),
                row("2026-11-21 18:40"),
            )
        )
        assertEquals(listOf("LEITE MEIO GORDO", "PÃO DE FORMA"), parsed.items.map { it.name })
        assertEquals(listOf(1, 2), parsed.items.map { it.quantity })
        assertEquals(30L, parsed.items[1].discountCents)
        assertEquals(207L, parsed.totalCents)
        assertTrue(parsed.isConsistent)
        assertNull(parsed.taxCents)
        assertEquals("500100144", parsed.vatNumber)
        assertEquals(ReceiptDate(2026, 11, 21, 18, 40), parsed.date)
    }

    @Test
    fun `portuguese NIF of the customer or with a wrong check digit is not the store's`() {
        fun vat(line: String) = ReceiptParser.parse(listOf(row(line), row("PAO", "1,00"), row("TOTAL", "1,00"))).vatNumber
        assertEquals("500100144", vat("Contribuinte 500100144"))
        assertNull(vat("NIF Cliente: 500100144"))
        assertNull(vat("NIF: 500100145"))
        assertNull(vat("Contribuinte: 999999990"))
    }

    @Test
    fun `noise rows in the item list are reported, not turned into items`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("DESCRIZIONE", "PREZZO"),
                row(". |", "00"),
                row("ARTICOLO", "1,00"),
                row("TOTALE", "1,00"),
            )
        )
        assertEquals(listOf("ARTICOLO"), parsed.items.map { it.name })
        assertEquals(1, parsed.unparsedRows.size)
    }

    @Test
    fun `without a total line the items end at the payment, whole words only`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("DESCRIZIONE", "PREZZO"),
                row("OLIO OLIVA", "5,99"),
                row("PANE", "1,00"),
                row("DI CUI IVA", "0,62"),
                row("PAGAMENTO ELETTRONICO", "6,99"),
            )
        )
        assertEquals(listOf("OLIO OLIVA", "PANE"), parsed.items.map { it.name })
        assertEquals(699L, parsed.totalCents)
        assertTrue(parsed.isConsistent)
    }

    @Test
    fun `a comma read as a slash is still a price, unless it could be a date`() {
        assertEquals(399L, Amounts.parseCents("3/99"))
        assertEquals(1250L, Amounts.parseCents("12/50"))
        assertEquals(99L, Amounts.parseCents("0/99"))
        assertNull(Amounts.parseCents("12/05"))
        // Phone prefix and number ("Tel.: 061/87").
        assertNull(Amounts.parseCents("061/87"))
        assertNull(Amounts.parseCents("08/11/2026"))
    }

    @Test
    fun `German Summe closes the item list (real receipt)`() {
        val parsed = ReceiptParser.parse(
            ReceiptRowBuilder.build(OcrFixtures.words("tal-apotheke-trebbus-2019-01-30"), useEngineLines = true)
        )
        assertTrue(parsed.footerLines.first().startsWith("Summe"))
    }

    @Test
    fun `Alcampo TOT closes the item list and is the total`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("ALCAMPO"),
                row("ZUMO NARANJA", "1,85 B"),
                row("TOT", "1,85"),
                row("TARJETA", "1,85"),
            )
        )
        assertEquals(listOf("ZUMO NARANJA"), parsed.items.map { it.name })
        assertEquals(185L, parsed.totalCents)
    }

    @Test
    fun `a card payment closes the item list when the total was misread`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("ZUMO MANZANA", "0,79 B"),
                row("LECHE", "1,21 B"),
                row("EX", "2,00"),
                row("TARJETA", "2,00"),
                row("CAMBIO", "0,00"),
            )
        )
        // "EX" (TOT misread) stays an item; the payment line does not.
        assertEquals(listOf("ZUMO MANZANA", "LECHE", "EX"), parsed.items.map { it.name })
    }

    @Test
    fun `a TOT column header and a loyalty card line do not close the item list`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("TARJETA CLUB EROSKI"),
                row("EUROS/TOT ING.CLUB"),
                row("TOTOPOS", "1,50"),
                row("TOTAL", "1,50"),
            )
        )
        assertEquals(listOf("TOTOPOS"), parsed.items.map { it.name })
    }

    @Test
    fun `the units column is found without a header, among the store's address lines`() {
        val parsed = ReceiptParser.parse(
            listOf(
                row("MERCADONA, S.A. A-46103834"),
                row("AVDA. DE GOYA 61"),
                row("50005 ZARAGOZA"),
                row("TELÉFONO: 976000000"),
                row("FACTURA SIMPLIFICADA: 4628-015-580123"),
                row("1 ALLIOLI SOBRE", "1,60"),
                row("1 MIGAS", "1,90"),
                row("1 FIDEUA", "4,75"),
                row("TOTAL (€)", "8,25"),
            )
        )
        assertEquals(listOf("ALLIOLI SOBRE", "MIGAS", "FIDEUA"), parsed.items.map { it.name })
    }
}
