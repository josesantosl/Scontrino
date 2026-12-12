package dev.josesantosl.scontrino.ocr.parse

import dev.josesantosl.scontrino.ocr.OcrWord
import dev.josesantosl.scontrino.ocr.ReceiptRow
import java.util.Locale
import kotlin.math.abs

/**
 * Turns OCR rows into items, discounts, total and date, using only layout rules that
 * hold across stores:
 *
 * - the item list sits between the column header ("DESCRIZIONE ... PREZZO") and the
 *   first total line ("SUBTOTALE", "TOTALE");
 * - each item line ends with its price (the rightmost amount), optionally followed
 *   by a VAT letter, and may contain a VAT rate; when the header has a VAT column,
 *   a rate printed as a plain number under it ("2,19  22,00") is not the price;
 * - segments left of the header's description column are not part of the receipt
 *   (whatever lies next to it in the photo);
 * - where the item rows print quantity, unit price and line total as columns
 *   ("SAN CARLOS AZUCAR  1  1,1900  1.19", Ecuador), the quantity times the unit
 *   price checks the line total: it confirms a total with the VAT mark glued on
 *   ("6.37I" read "6.371") and fixes one misread character ("2.32" for 6 × 0,4696);
 * - a quantity line "2 x 0,79" belongs to the item whose price it multiplies to,
 *   the next one (Carrefour) or the previous one; "Cad 0,99 Pz. 2" (Lidl) always
 *   follows its item, so it is kept even if the unit price is one character off;
 *   a quantity line that also prints the line total ("2 UN X 4,99  9,98", Brazil)
 *   is the price of the name above it, and printed inside the item line
 *   ("LEITE 2 UN X 4,99  9,98") it is taken out of the name;
 * - a column of units left of the names ("1 CANÓNIGOS  1,19", Spain) is recognised
 *   when most item rows start with a small number, and that number is the quantity;
 * - a weight line "1,378 kg  3,15 €/kg  4,34" or "1.25 lb @ 2.99 /lb  3.74" (US)
 *   prices the name printed above it, or gives its weight to the item above whose
 *   price it prints or multiplies to ("2.18 lb @ 1 lb /0.58" under "BANANAS 1.26");
 * - a negative amount, or a "Sconto" line, is a discount on the previous item;
 * - the total is cross-checked with the payment lines and, where a VAT table with the
 *   taxable base is printed (Spain), with its TOTAL row (base + tax); if the items do
 *   not add up, a single misread price (one digit off) is corrected;
 * - where prices exclude taxes (US), a tax line whose amount, added to the items,
 *   makes the total is the tax added on top.
 *
 * Store-specific formats (other quantity wordings) will be added with more receipts.
 */
object ReceiptParser {

    /**
     * Column header words, as whole words: "DESCR." (Ecuador), "DESCRIZIONE",
     * "DESCRIPCION", "DESCRIÇÃO", "PREZZO". Whole words so that an item like
     * "LECHE DESCREMADA" is not mistaken for the header.
     */
    private val COLUMN_HEADER =
        Regex("""\b(DESCR(\.|IZIONE\b|IPCI[OÓ]N\b|IPTION\b|I[ÇC][ÃA]O\b|\b)|PREZZO\b)""")
    private val DISCOUNT = listOf("SCONT", "DESCUENTO", "RABATT", "REMISE", "DESCONTO")
    private val PAYMENT = listOf(
        "PAGAMENTO", "PAGATO", "BANCOMAT", "CONTANTI", "IMPORTO",
        "EFECTIVO", "TARJETA", "VISA", "MASTERCARD",
        // Portuguese: "VALOR A PAGAR", "VALOR PAGO", cash, card, Portuguese debit network.
        "PAGAR", "PAGO", "DINHEIRO", "CARTÃO", "CARTAO", "MULTIBANCO", "NUMERÁRIO", "NUMERARIO",
        // German: "gegeben bar" (cash given), card payment, German debit network.
        "GEGEBEN", "KARTENZAHLUNG", "GIROCARD", "EC-KARTE",
        // French: bank card, cash, "paiement".
        "CARTE BANCAIRE", "CARTE BLEUE", "ESPECES", "ESPÈCES", "PAIEMENT",
    )

    /**
     * Lines that close the item list (the total), by language:
     * - Italian "TOTALE", Spanish "TOTAL (€)", Portuguese "TOTAL", "TOTAL A PAGAR",
     *   "VALOR TOTAL", French "TOTAL", "TOTAL TTC", English "TOTAL": all contain "TOTAL";
     * - German "Summe", "zu zahlen";
     * - French "NET À PAYER" (often printed without "TOTAL").
     */
    private val TOTAL = listOf("TOTAL", "SUMME", "ZU ZAHLEN", "A PAYER", "À PAYER")

    /**
     * "TOT 72,79" (Alcampo). Only at the start of a line, so that a column header
     * "EUROS/TOT" (Eroski) or a name such as "TOTOPOS" is not taken for it.
     */
    private val SHORT_TOTAL = Regex("""^\W*TOT\b""")

    /**
     * Payment and change lines with an amount ("TARJETA 19,43", "CAMBIO 0,00", Spain):
     * they close the item list when the total line was misread. With an amount only,
     * so that a header line naming a loyalty card does not.
     */
    private val PAYMENT_AMOUNT = Regex("""\b(TARJETA|CAMBIO)\b""")

    /**
     * Subtotals: they close the item list but are not what was paid. Italian "SUBTOTALE",
     * Spanish/Portuguese/English "SUBTOTAL", French "SOUS-TOTAL", German "Zwischensumme".
     */
    private val SUBTOTAL = listOf("SUBTOTAL", "SOUS-TOTAL", "SOUS TOTAL", "ZWISCHENSUMME")

    /**
     * Lines that only come after the items: payment and "VAT included" lines. They close
     * the item list when the total line itself was lost (a large font read as "TTT").
     * Whole words, so that "OLIO OLIVA" doesn't.
     */
    private val AFTER_ITEMS = Regex(
        """\b(PAGAMENTO|CONTANTI|BANCOMAT|IMPORTO PAGATO|DI CUI IVA|EFECTIVO|KARTENZAHLUNG|GEGEBEN|TARIFA)\b"""
    )

    /** Quantity column of item rows printed as columns: "1", "12". */
    private val COLUMN_COUNT = Regex("""^\d{1,3}$""")

    /** Unit price column, with up to four decimals: "6,7220", "0.2957", "2,03". */
    private val COLUMN_UNIT_PRICE = Regex("""^(\d{1,5})[.,](\d{2,4})$""")

    /** A line total with a VAT mark glued on: "6.37I" read "6.371", "0,89I" read "0,89rt*". */
    private val MARKED_AMOUNT = Regex("""^(\d{1,5}[.,]\d{2})\S{1,3}$""")

    /** A price with its VAT letter glued on: "1,99L" for "1,99 L" (Crai). */
    private val GLUED_VAT_LETTER = Regex("""^(\d{1,5}[.,]\d{2})([A-Z])$""")

    /** Words shorter than this share of the text's usual height are specks, never a name. */
    private const val SPECK_HEIGHT = 0.5

    /** Words of a price line that make its amount the price of one unit ("Einzelpreis"). */
    private val UNIT_PRICE = listOf("EINZELPREIS")

    /** A count before the name: "1 * IBU 400 AKUT", "2 x COLA" (Germany). */
    private val COUNT_SIGN = Regex("""^[X×*]$""")

    /**
     * Lines with an amount that is not the total: VAT breakdown, taxes, change, savings,
     * item count ("QTD. TOTAL DE ITENS"), and the Brazilian tax notice ("Tributos Totais
     * Incidentes", included in the prices).
     */
    private val NOT_TOTAL = listOf(
        "IVA", "TAX", "IMPUESTO", "RESTO", "CAMBIO", "VUELTO", "CHANGE", "SCONT", "RISPARMI",
        "TROCO", "TRIBUTOS", "DESCONTO", "POUPAN", "ITENS",
        // German: VAT, net sum ("Nettosumme"), change ("zurück", "Rückgeld").
        "MWST", "NETTO", "ZURÜCK", "ZURUCK", "RÜCKGELD", "RUCKGELD",
        // French: VAT, total before VAT ("TOTAL HT"), change ("rendu", "monnaie").
        "TVA", "TOTAL HT", "RENDU", "MONNAIE",
    )

    /** Header of a VAT table with the taxable base: "IVA  BASE IMPONIBLE (€)  CUOTA (€)". */
    private val VAT_TABLE_HEADER = listOf("IMPONIBLE", "BASE IMP")

    /** Tax lines: VAT included in the prices ("DI CUI IVA") or sales tax added to them. */
    private val TAX_LINE = listOf("TAX", "IMPUESTO", "IVA", "MWST", "TVA")

    private val VAT_LEGEND = Regex("""^([A-F])\s*[:.]?\s*IVA\s*(\d{1,2}(?:[,.]\d{1,2})?)\s*%""")
    private val VAT_LETTER = Regex("""^[A-F]$""")
    /** "IVA", "%IVA", "IVA%" and misreads such as "XIVA" in the column header. */
    private val VAT_HEADER = Regex("""^.?IVA.?$""")
    /** Highest VAT rate that a number in the VAT column can be (cents of a percent). */
    private const val MAX_VAT_RATE_CENTS = 3000L

    /**
     * A pack weight in grams whose "G" the thermal print turned into a "6": "1256" for
     * "125G", "2X906" for "2X90G". Only round sizes (ending in 0 or 5) qualify, which is
     * how packs are sold, so a real number such as "1246" is left alone.
     */
    private val GRAMS_READ_AS_SIX = Regex("""^((?:\d{1,2}[X×])?\d{1,3}[05])6$""")
    /**
     * "2 x 0,79", "3 X 1,20", "2 * 0,50", "2x0,79" at the start of a line, tolerating
     * the usual misreads of the thin print: a speck after the count ("2.") and a
     * doubled sign ("xX").
     */
    private val QUANTITY = Regex("""^(\d{1,3})(?:[.,]0{0,3})?\s*(?:$UNITS)?\.?\s*[X×*]{1,2}\s*(\S+)""")

    /** Unit words after a count: "2 UN", "1UN", "3 UND", "2 PÇ" (Brazil, Portugal). */
    private const val UNITS = "UNID|UND|UN|PÇ|PC|PZ"

    /**
     * A quantity at the end of an item's name, before its price: "LEITE 2 UN X 4,99",
     * "ARROZ 1UN X 22,90", "LEITE 2 UN 4,99" (Brazilian QTD / UN / VL UNIT columns).
     */
    private val INLINE_QUANTITY =
        Regex("""\s(\d{1,3})(?:[.,]0{0,3})?\s*(?:(?:$UNITS)\.?\s*[X×*]?|[X×*])\s*(\S+)$""")
    /**
     * A weight at the start of a line: kilograms with three decimals ("1,378 kg",
     * "0.456KG") or pounds with two or three ("1.25 lb", "0.84LB", "2.18 lbs"; "Ib"
     * is how the OCR often reads a lowercase "lb").
     */
    private val WEIGHT = Regex("""^(\d{1,3})[.,](\d{3})\s*KG\b|^(\d{1,3})\.(\d{2,3})\s*[LI]BS?\b""")

    private const val GRAMS_PER_POUND = 453.59237

    /** The units column printed before the name: "1 CANÓNIGOS", "2 LECHE ENTERA". */
    private val LEADING_COUNT = Regex("""^\d{1,2}$""")

    /** Words after a number that make it a quantity line, not a units column. */
    private val QUANTITY_SIGN = Regex("""^(?:[X×*]{1,2}|(?:$UNITS)\.?)$""")

    /** "Cad 0,99 Pz. 2" (cadauno, pezzi), printed under the item it belongs to. */
    private val QUANTITY_EACH = Regex("""^CAD\.?\s+(\S+)\s+PZ\.?\s*(\d{1,3})(?!\d)""")
    /**
     * The store's tax id, by country. Only labels that identify the store: on
     * Ecuadorian receipts "RUC/CED/PAS" is the customer and "RUC Proveedor" the
     * e-invoicing provider, so "RUC" must be followed directly by the colon.
     */
    private val TAX_IDS = listOf(
        Regex("""\bRUC\s*:\s*(\d{13})\b"""), // Ecuador, RUC
        Regex("""\b(?:CIF|NIF)\s*:?\s*([A-Z][-\s]?\d{7}[A-Z0-9])\b"""), // Spain
        // Brazil, CNPJ "12.345.678/0001-90" (the customer's is a CPF).
        Regex("""\bCNPJ\s*[:.]?\s*(\d{2}\.?\d{3}\.?\d{3}/?\d{4}-?\d{2})"""),
    )

    /**
     * Germany, "USt-IdNr.: DE123456789" (also "USt-ID", "UStID-Nr."). The digits may
     * come with a slashed zero read as "O". Labelled, so not checked any further.
     */
    private val GERMAN_VAT_ID =
        Regex("""\bUST[-.\s]?ID[-.\s]*(?:NR|NUMMER)?\.?\s*:?\s*DE\s?([0-9O]{3}\s?[0-9O]{3}\s?[0-9O]{3})(?![0-9O])""")

    /** Portugal: "NIF: 500 100 144", "Contribuinte n.º 500100144", "NIPC". */
    private val PORTUGUESE_NIF = Regex("""\b(?:NIF|NIPC|CONTRIBUINTE)\b\D{0,12}?(\d{3}\s?\d{3}\s?\d{3})(?!\d)""")

    /** Lines with the customer's tax id, printed on Portuguese receipts as well. */
    private val CUSTOMER = listOf("CLIENTE", "ADQUIRENTE", "CONSUMIDOR")

    /** NIF of the "final consumer" (no customer id given). */
    private const val FINAL_CONSUMER_NIF = "999999990"

    /** @param monthFirstDates see [ReceiptDateParser.find]. */
    fun parse(rows: List<ReceiptRow>, monthFirstDates: Boolean = false): ParsedReceipt {
        val upper = rows.map { it.text.uppercase(Locale.ROOT) }

        val columnHeader = upper.indexOfFirst { COLUMN_HEADER.containsMatchIn(it) }
        val columns = Columns.of(rows.getOrNull(columnHeader))
        val start = if (columnHeader >= 0) columnHeader + 1 else 0
        val end = (start until rows.size).firstOrNull { index ->
            val line = upper[index]
            TOTAL.any { it in line } || AFTER_ITEMS.containsMatchIn(line) || SHORT_TOTAL.containsMatchIn(line.trim()) ||
                PAYMENT_AMOUNT.containsMatchIn(line) && lastAmount(rows[index]) != null
        } ?: rows.size
        val textHeight = rows.flatMap { row -> row.words.map { it.box.height } }.sorted().let { heights ->
            if (heights.isEmpty()) 0 else heights[heights.size / 2]
        }
        fun onlySpecks(row: ReceiptRow) = row.words.all { it.box.height < SPECK_HEIGHT * textHeight }
        val countColumn = hasCountColumn(rows, start, end)

        val vatLegend = upper.mapNotNull { line ->
            VAT_LEGEND.find(line.trim())?.destructured?.let { (letter, rate) ->
                letter to rate.replace(',', '.').toDouble()
            }
        }.toMap()

        val items = mutableListOf<ParsedItem>()
        val unparsed = mutableListOf<String>()
        // A name whose price ended up on the next row (e.g. a long, wrapped name).
        var pendingName: Name? = null
        // A quantity line waiting for the item it multiplies to.
        var pendingQuantity: Quantity? = null

        /** A quantity line that did not match the next item: the previous one, or nothing. */
        fun settle(quantity: Quantity) {
            val previous = items.getOrNull(quantity.previousItem)
            if (previous != null && quantity.fits(previous)) {
                items[quantity.previousItem] = quantity.applyTo(previous)
            } else {
                unparsed += quantity.text
            }
        }

        fun addItem(item: ParsedItem) {
            val quantity = pendingQuantity
            pendingQuantity = null
            if (quantity != null && quantity.fits(item)) {
                items += quantity.applyTo(item)
            } else {
                items += item
                quantity?.let(::settle)
            }
        }

        for (index in start until end) {
            // The units column is taken out first: it lies left of the description.
            val counted = if (countColumn) leadingCount(rows[index]) else null
            val row = columns.trim(counted?.second ?: rows[index]) ?: continue
            if (WEIGHT.containsMatchIn(row.text.uppercase(Locale.ROOT).trim())) {
                val weight = readWeight(row, index)
                val previous = items.lastOrNull()
                val name = pendingName
                when {
                    weight == null -> unparsed += row.text
                    name != null -> {
                        pendingName = null
                        addItem(weight.toItem(name))
                    }
                    previous != null && previous.weightGrams == null && weight.prices(previous.priceCents) ->
                        items[items.lastIndex] = previous.copy(
                            weightGrams = weight.grams,
                            extraRows = previous.extraRows + index,
                        )
                    else -> unparsed += row.text
                }
                continue
            }
            readQuantityEach(row, index, previousItem = items.lastIndex)?.let { quantity ->
                val previous = items.getOrNull(quantity.previousItem)
                if (previous != null && quantity.nearlyFits(previous)) {
                    items[quantity.previousItem] = quantity.applyTo(previous)
                } else {
                    unparsed += quantity.text
                }
                continue
            }
            readQuantity(row, index, columns, previousItem = items.lastIndex)?.let { quantity ->
                val name = pendingName
                if (name != null && quantity.lineCents != null) {
                    // "LEITE INTEGRAL" / "2 UN X 4,99  9,98": the price of the name above.
                    pendingName = null
                    addItem(quantity.toItem(name, index))
                } else {
                    pendingQuantity?.let(::settle)
                    pendingQuantity = quantity
                }
                continue
            }
            val line = readLine(row, index, vatLegend, columns, count = counted?.first)
            when {
                line == null -> {
                    pendingName?.let { unparsed += it.text }
                    pendingName = cleanName(row.words, rowIndex = index).takeIf { it.isValid && !onlySpecks(row) }
                    if (pendingName == null && row.text.isNotBlank()) unparsed += row.text
                }

                line.isDiscount -> {
                    val last = items.lastIndex
                    if (last >= 0) {
                        items[last] = items[last].let {
                            it.copy(discountCents = it.discountCents + abs(line.cents), extraRows = it.extraRows + index)
                        }
                    } else {
                        unparsed += row.text
                    }
                    pendingName = null
                }

                line.name.isValid -> {
                    pendingName?.let { unparsed += it.text }
                    pendingName = null
                    addItem(line.toItem(line.name))
                }

                pendingName != null && line.cents > 0 -> {
                    // "03045316  Einzelpreis  EUR 9,45": the digits are the article code.
                    val code = line.name.text.takeIf { text -> text.length >= 3 && text.all { it.isDigit() } }
                    addItem(line.toItem(pendingName.withCode(code)))
                    pendingName = null
                }

                else -> unparsed += row.text
            }
        }
        pendingName?.let { unparsed += it.text }
        pendingQuantity?.let(::settle)

        val itemsTotal = items.sumOf { it.netCents }
        val vatTable = vatTableTotal(rows, upper, from = end)
        val totals = totalCandidates(rows, upper, from = end, skip = vatTable?.first)
        val paid = totalCandidates(rows, upper, from = end, includeSubtotals = false, skip = vatTable?.first)
        val tax = addedTax(itemsTotal, paid, taxAmounts(rows, upper, from = end))
        val total = if (tax != null) itemsTotal + tax else chooseTotal(totals, itemsTotal, vatTable?.second)
        val candidates = if (total != null && tax == null) misreadCandidates(items, total, unparsed) else emptyMap()
        val checkedItems = candidates.entries.singleOrNull()?.let { (index, cents) ->
            items.toMutableList().also { it[index] = it[index].corrected(cents) }
        } ?: items

        return ParsedReceipt(
            items = checkedItems,
            priceCandidates = if (candidates.size > 1) candidates else emptyMap(),
            totalCents = total,
            date = ReceiptDateParser.find(rows.map { it.text }, monthFirstDates),
            vatNumber = upper.firstNotNullOfOrNull { line ->
                ItalianVatNumber.find(line)
                    ?: TAX_IDS.firstNotNullOfOrNull { regex ->
                        regex.find(line)?.groupValues?.get(1)?.filter { it.isLetterOrDigit() }
                    }
                    ?: portugueseNif(line)
                    ?: germanVatId(line)
                    ?: SpanishCif.findAlone(line)
            },
            headerLines = rows.take(if (columnHeader >= 0) columnHeader else start)
                .map { it.text }
                .filter { it.isNotBlank() },
            unparsedRows = unparsed,
            footerLines = rows.drop(end).map { it.text }.filter { it.isNotBlank() },
            taxCents = tax,
        )
    }

    // region Lines

    private class Line(
        val cents: Long,
        val priceWord: OcrWord,
        val name: Name,
        val vatCode: String?,
        val vatRate: Double?,
        val isDiscount: Boolean,
        val rowIndex: Int,
        /** Units printed inside the line ("2 UN X 4,99"), 1 if none. */
        val quantity: Int = 1,
        /** The amount is the price of one unit ("Einzelpreis"), not the line total. */
        val isUnitPrice: Boolean = false,
        /** The line total as read, when the quantity and unit price columns corrected it. */
        val readCents: Long? = null,
        /** [quantity] times the printed unit price makes [cents] (see [ParsedItem.quantityChecked]). */
        val quantityChecked: Boolean = false,
    ) {
        fun toItem(name: Name) = ParsedItem(
            name = name.text,
            code = name.code,
            // "2 * NAME" / "Einzelpreis 4,50": the line total is both units.
            priceCents = if (isUnitPrice) cents * name.count else cents,
            quantity = if (name.count > 1) name.count else quantity,
            quantityChecked = quantityChecked && name.count <= 1,
            vatCode = vatCode,
            vatRate = vatRate,
            priceConfidence = priceWord.confidence,
            nameConfidence = name.confidence,
            correctedFromCents = readCents,
            rowIndex = rowIndex,
            extraRows = listOfNotNull(name.rowIndex),
        )
    }

    /**
     * A row printed as columns, name / quantity / unit price / line total
     * ("BACI CHOCOLATE EST  1  6,3739  6.371"), whose quantity times unit price, rounded
     * to the cent, is the line total as read or one character away from it. Words after
     * the line total (VAT marks, specks) are ignored. Null if the row is not like that.
     */
    private fun readColumnsLine(row: ReceiptRow, index: Int): Line? {
        val words = row.words
        for (i in words.size - 3 downTo 1) {
            val count = COLUMN_COUNT.matchEntire(words[i].text)?.value?.toLong()?.takeIf { it >= 1 } ?: continue
            val unit = COLUMN_UNIT_PRICE.matchEntire(words[i + 1].text) ?: continue
            val (units, decimals) = unit.destructured
            val unitTenThousandths = units.toLong() * 10_000 + decimals.padEnd(4, '0').toLong()
            val expected = (count * unitTenThousandths + 50) / 100
            if (expected <= 0) continue
            val totalWord = words[i + 2]
            val read = Amounts.parseCents(totalWord.text)
                ?: MARKED_AMOUNT.matchEntire(totalWord.text)?.groupValues?.get(1)?.let(Amounts::parseCents)
                ?: continue
            val fits = read == expected ||
                editDistance(Amounts.format(read), Amounts.format(expected)) == 1
            if (!fits) continue
            val name = cleanName(words.subList(0, i))
            if (!name.isValid) continue
            return Line(
                cents = expected,
                priceWord = totalWord,
                name = name,
                vatCode = null,
                vatRate = null,
                isDiscount = false,
                rowIndex = index,
                quantity = count.toInt(),
                readCents = read.takeIf { it != expected },
                quantityChecked = true,
            )
        }
        return null
    }

    /**
     * Reads a row that contains an amount, or returns null if it has none. [count] is
     * the units column, already taken out of the row.
     */
    private fun readLine(
        row: ReceiptRow,
        index: Int,
        vatLegend: Map<String, Double>,
        columns: Columns,
        count: Int? = null,
    ): Line? {
        if (count == null) readColumnsLine(row, index)?.let { return it }
        val words = row.words
        val amounts = words.indices.filter { Amounts.parseCents(words[it].text) != null }
            // "1,99L": the VAT letter glued to the price, only trusted under the price column.
            .ifEmpty {
                listOfNotNull(words.indices.lastOrNull()?.takeIf { last ->
                    GLUED_VAT_LETTER.matches(words[last].text) && columns.isUnderPrice(words[last])
                })
            }
        if (amounts.isEmpty()) return null
        // "2,19  22,00": with a VAT column, the rate is the last amount, not the price.
        val columnRate = columns.vatRate(words[amounts.last()]).takeIf { amounts.size > 1 }
        val priceIndex = if (columnRate != null) amounts[amounts.size - 2] else amounts.last()
        val priceWord = words[priceIndex]
        val glued = GLUED_VAT_LETTER.matchEntire(priceWord.text)
        val cents = Amounts.parseCents(glued?.groupValues?.get(1) ?: priceWord.text)!!

        val vatLetter = (glued?.groupValues?.get(2) ?: words.getOrNull(priceIndex + 1)?.text)
            ?.takeIf { VAT_LETTER.matches(it) }
        val percentWord = words.subList(0, priceIndex).lastOrNull { Amounts.parsePercent(it.text) != null }
        val vatRate = percentWord?.let { Amounts.parsePercent(it.text) }
            ?: columnRate
            ?: vatLetter?.let { vatLegend[it] }

        // The name is the first column, unless the price shares it (short rows).
        val firstSegment = row.segmentWords.first()
        val inline = if (count == null) inlineQuantity(words.subList(0, priceIndex), cents) else null
        // A first segment of specks only ("| =" left of the name) is no name either.
        val specks = firstSegment.none { word -> word.text.any { it.isLetterOrDigit() } }
        val nameWords = (if (priceWord in firstSegment || specks) words.subList(0, priceIndex) else firstSegment)
            .filterNot { word -> inline?.second?.any { it === word } == true }
            // With a units column, the unit price sits between the name and the price.
            .filterNot { word -> count != null && Amounts.parseCents(word.text) != null }
        val name = cleanName(nameWords)

        val upperName = name.text.uppercase(Locale.ROOT)
        return Line(
            cents = cents,
            priceWord = priceWord,
            name = name,
            vatCode = vatLetter
                ?: percentWord?.text?.let { "${Amounts.parsePercent(it)?.toInt()}%" }
                ?: columnRate?.let { "${it.toInt()}%" },
            vatRate = vatRate,
            isDiscount = cents < 0 || DISCOUNT.any { it in upperName },
            rowIndex = index,
            quantity = count ?: inline?.first ?: 1,
            isUnitPrice = row.text.uppercase(Locale.ROOT).let { text -> UNIT_PRICE.any { it in text } },
        )
    }

    /**
     * Whether the item rows start with a units column ("1 CANÓNIGOS  1,19"): most
     * rows with a name and an amount between [start] and [end] begin with a small
     * number. Rows without an amount are left out: where the column header was not
     * read, the store's address and the invoice number lie in that range too.
     */
    private fun hasCountColumn(rows: List<ReceiptRow>, start: Int, end: Int): Boolean {
        val named = (start until end).map { rows[it] }
            .filter { row -> row.words.any { word -> word.text.count { it.isLetter() } >= 2 } }
            .filter { row -> row.words.any { Amounts.parseCents(it.text) != null } }
        val counted = named.count { leadingCount(it) != null }
        return counted >= 3 && counted * 5 >= named.size * 3
    }

    /**
     * The units printed before the name ("1 CANÓNIGOS", "1 12 HUEVOS") and the row
     * without them; not a quantity line ("2 x 0,79", "2 UN") nor a bare amount.
     */
    private fun leadingCount(row: ReceiptRow): Pair<Int, ReceiptRow>? {
        val words = row.words
        // Specks before the number (":", "|") are skipped.
        val first = words.indexOfFirst { word -> word.text.any { it.isLetterOrDigit() } }
        if (first < 0) return null
        val countWord = words[first]
        val count = LEADING_COUNT.matchEntire(countWord.text)?.value?.toInt()?.takeIf { it >= 1 } ?: return null
        val next = words.getOrNull(first + 1) ?: return null
        if (QUANTITY_SIGN.matches(next.text.uppercase(Locale.ROOT)) || Amounts.parseCents(next.text) != null) return null
        val segments = row.segmentWords
            .map { segment -> segment.filterNot { it === countWord } }
            .filter { it.isNotEmpty() }
        return count to ReceiptRow(segments.flatten(), segments)
    }

    /**
     * "1,378 kg  3,15 €/kg  4,34": [grams] sold for [lineCents]. [units] is the weight
     * as printed (kilograms or pounds), [amounts] every amount after it.
     */
    private class Weight(
        val grams: Double,
        val units: Double,
        val amounts: List<Long>,
        val lineCents: Long,
        val confidence: Float,
        val rowIndex: Int,
    ) {
        /**
         * Whether this line belongs to an item priced [cents]: it prints that price, or
         * one of its amounts is the price per kg or lb that makes it ("2.18 lb @ 1 lb
         * /0.58" under 1.26; "0,852 kg x 2,10 EUR/kg" under 1,79), to the cent.
         */
        fun prices(cents: Long): Boolean =
            cents == lineCents || amounts.any { abs(Math.round(units * it) - cents) <= 1 }

        fun toItem(name: Name) = ParsedItem(
            name = name.text,
            code = name.code,
            priceCents = lineCents,
            weightGrams = grams,
            priceConfidence = confidence,
            nameConfidence = name.confidence,
            rowIndex = rowIndex,
            extraRows = listOfNotNull(name.rowIndex),
        )
    }

    /** Reads a weight line, or null if it has no positive line total. */
    private fun readWeight(row: ReceiptRow, index: Int): Weight? {
        val match = WEIGHT.find(row.text.uppercase(Locale.ROOT).trim()) ?: return null
        val (kilos, thousandths, pounds, poundDecimals) = match.destructured
        val (units, grams) = if (kilos.isNotEmpty()) {
            "$kilos.$thousandths".toDouble().let { it to it * 1000.0 }
        } else {
            "$pounds.$poundDecimals".toDouble().let { it to it * GRAMS_PER_POUND }
        }
        if (grams <= 0.0) return null
        // The first word is the weight itself ("1.25" also reads as an amount). A price
        // per unit may have the unit glued on: "$3.49/lb", "/0.58".
        fun amount(word: OcrWord) = word.text.split('/').firstNotNullOfOrNull(Amounts::parseCents)?.takeIf { it > 0 }
        val amountWords = row.words.drop(1).filter { amount(it) != null }
        val amounts = amountWords.map { amount(it)!! }
        // The line total is the amount that the weight times another one makes
        // ("1.25 lb @ 2.99 /lb  3.74"), otherwise the last one.
        val lineIndex = amounts.indices.lastOrNull { i ->
            amounts.indices.any { j -> j != i && abs(Math.round(units * amounts[j]) - amounts[i]) <= 1 }
        } ?: amounts.lastIndex
        if (lineIndex < 0) return null
        val lineWord = amountWords[lineIndex]
        return Weight(grams, units, amounts, amounts[lineIndex], lineWord.confidence, index)
    }

    /**
     * A quantity at the end of [words] ("LEITE 2 UN X 4,99") whose units make the line
     * price [cents]: the count and the words it takes, to leave them out of the name.
     */
    private fun inlineQuantity(words: List<OcrWord>, cents: Long): Pair<Int, List<OcrWord>>? {
        if (words.size < 2 || cents <= 0) return null
        val text = words.joinToString(" ") { it.text }.uppercase(Locale.ROOT)
        val match = INLINE_QUANTITY.find(text) ?: return null
        val count = match.groupValues[1].toInt().takeIf { it >= 1 } ?: return null
        val unitCents = Amounts.parseCents(match.groupValues[2]) ?: return null
        if (count * unitCents != cents) return null
        val taken = match.value.trim().split(Regex("""\s+""")).size
        if (taken >= words.size) return null
        return count to words.takeLast(taken)
    }

    /** A line like "2 x 0,79": [count] units at [unitCents] each. */
    private class Quantity(
        val count: Int,
        val unitCents: Long,
        val vatRate: Double?,
        val text: String,
        /** Row of this line. */
        val rowIndex: Int,
        /** Index of the item read just before this line, or -1. */
        val previousItem: Int,
        /** The line total printed after the unit price ("2 UN X 4,99  9,98"), if any. */
        val lineCents: Long? = null,
        val lineConfidence: Float = 0f,
    ) {
        /** The item of a name printed above this line, priced with [lineCents]. */
        fun toItem(name: Name, rowIndex: Int) = ParsedItem(
            name = name.text,
            code = name.code,
            priceCents = lineCents ?: (count * unitCents),
            quantity = count,
            vatRate = vatRate,
            vatCode = vatRate?.let { "${it.toInt()}%" },
            priceConfidence = lineConfidence,
            nameConfidence = name.confidence,
            rowIndex = rowIndex,
            extraRows = listOfNotNull(name.rowIndex),
        )

        fun fits(item: ParsedItem) = item.quantity == 1 && item.priceCents == count * unitCents

        /**
         * [fits], or the unit price is one character away from the item's price
         * divided by [count] ("Cad 9,99 Pz. 2" under 1,98: a slashed zero read as 9).
         */
        fun nearlyFits(item: ParsedItem) = fits(item) || item.quantity == 1 &&
            item.priceCents > 0 && item.priceCents % count == 0L &&
            editDistance(Amounts.format(unitCents), Amounts.format(item.priceCents / count)) == 1

        fun applyTo(item: ParsedItem) = item.copy(
            quantity = count,
            // Carrefour prints the rate on the quantity line when it does not fit the item's.
            vatRate = item.vatRate ?: vatRate,
            vatCode = item.vatCode ?: vatRate?.let { "${it.toInt()}%" },
            extraRows = item.extraRows + rowIndex,
        )
    }

    private fun readQuantity(row: ReceiptRow, index: Int, columns: Columns, previousItem: Int): Quantity? {
        val text = row.words.joinToString(" ") { it.text }
        val match = QUANTITY.find(text.uppercase(Locale.ROOT).trim()) ?: return null
        val count = match.groupValues[1].toInt()
        val unitCents = Amounts.parseCents(match.groupValues[2])?.takeIf { it > 0 } ?: return null
        // "2 UN X 4,99  9,98": the last amount is the line total if the units make it.
        val lineWord = row.words.lastOrNull { Amounts.parseCents(it.text) != null }
            ?.takeIf { row.words.count { word -> Amounts.parseCents(word.text) != null } >= 2 }
            ?.takeIf { Amounts.parseCents(it.text) == count * unitCents }
        if (count < 2 && lineWord == null) return null
        return Quantity(
            count = count,
            unitCents = unitCents,
            vatRate = row.words.firstNotNullOfOrNull { columns.vatRate(it) },
            text = row.text,
            rowIndex = index,
            previousItem = previousItem,
            lineCents = lineWord?.let { Amounts.parseCents(it.text) },
            lineConfidence = lineWord?.confidence ?: 0f,
        )
    }

    private fun readQuantityEach(row: ReceiptRow, index: Int, previousItem: Int): Quantity? {
        val text = row.words.joinToString(" ") { it.text }
        val match = QUANTITY_EACH.find(text.uppercase(Locale.ROOT).trim()) ?: return null
        val unitCents = Amounts.parseCents(match.groupValues[1])?.takeIf { it > 0 } ?: return null
        val count = match.groupValues[2].toInt().takeIf { it >= 2 } ?: return null
        return Quantity(count, unitCents, vatRate = null, text = row.text, rowIndex = index, previousItem = previousItem)
    }

    /**
     * Where the column header puts the description, price and VAT columns. Lets the
     * parser ignore what lies left of the receipt in the photo and tell a VAT rate
     * printed as a number from the price.
     */
    private class Columns(
        private val descriptionLeft: Int?,
        private val priceCenter: Double?,
        private val vatCenter: Double?,
    ) {
        /**
         * The row without segments lying wholly left of the description column; null if
         * nothing is left. Whole segments, since names may start left of an indented
         * header ("SAN CARLOS AZUCAR" under "Descripción").
         */
        fun trim(row: ReceiptRow): ReceiptRow? {
            val left = descriptionLeft ?: return row
            val segments = row.segmentWords.filter { segment -> segment.any { it.box.right >= left } }
            if (segments.isEmpty()) return null
            return ReceiptRow(segments.flatten(), segments)
        }

        /**
         * Whether [word] ends at or right of the middle of the price header, so it is in
         * the price or VAT column, not in the name ("BIRRA 0,33L"). False without a header.
         */
        fun isUnderPrice(word: OcrWord): Boolean = priceCenter?.let { word.box.right >= it } == true

        /** The VAT rate if [word] is a plain number under the VAT column ("22,00"). */
        fun vatRate(word: OcrWord): Double? {
            val vat = vatCenter ?: return null
            val price = priceCenter ?: return null
            val cents = Amounts.parseCents(word.text)?.takeIf { it in 0..MAX_VAT_RATE_CENTS } ?: return null
            val center = (word.box.left + word.box.right) / 2.0
            return if (abs(center - vat) < abs(center - price)) cents / 100.0 else null
        }

        companion object {
            private val NONE = Columns(null, null, null)

            fun of(header: ReceiptRow?): Columns {
                val words = header?.words ?: return NONE
                fun center(word: OcrWord?) = word?.let { (it.box.left + it.box.right) / 2.0 }
                val upper = words.map { it.text.uppercase(Locale.ROOT) }
                val description = words.indices.firstOrNull { upper[it].startsWith("DESCR") }
                val price = words.indices.firstOrNull { index ->
                    listOf("PREZZO", "PRECIO", "PREÇO", "PRECO").any { it in upper[index] }
                }
                val vat = words.indices.firstOrNull { VAT_HEADER.matches(upper[it]) }
                return Columns(
                    descriptionLeft = description?.let { words[it].box.left },
                    priceCenter = center(price?.let(words::get)),
                    vatCenter = center(vat?.let(words::get)),
                )
            }
        }
    }

    /**
     * [rowIndex]: the row of a name printed apart from its price, null if on the same row.
     * [count]: units printed before the name ("1 * IBU 400"), 1 if none.
     */
    private class Name(
        val text: String,
        val code: String?,
        val confidence: Float,
        val rowIndex: Int? = null,
        val count: Int = 1,
    ) {
        /** A product name needs some letters; "." or "00" is OCR noise. */
        val isValid: Boolean get() = text.count { it.isLetter() } >= 2

        /** This name with the article code [code] printed on another row, if it has none. */
        fun withCode(code: String?) =
            if (this.code != null || code == null) this else Name(text, code, confidence, rowIndex, count)
    }

    private fun cleanName(allWords: List<OcrWord>, rowIndex: Int? = null): Name {
        // "1 * IBU 400 AKUT": the count and its sign are not part of the name.
        val count = allWords.firstOrNull()?.text?.takeIf { text -> text.length <= 3 && text.all { it.isDigit() } }
            ?.takeIf { allWords.size > 2 && COUNT_SIGN.matches(allWords[1].text.uppercase(Locale.ROOT)) }
            ?.toInt()
            ?.takeIf { it >= 1 }
        val words = if (count != null) allWords.drop(2) else allWords
        val tokens = words.map { it.text }
            .filter { token -> token.any { it.isLetterOrDigit() } }
            // Receipts print names in capitals; lone lowercase letters are specks.
            .filterNot { it.length == 1 && it[0].isLowerCase() }
            .filter { Amounts.parsePercent(it) == null }
            .map { token -> GRAMS_READ_AS_SIX.matchEntire(token)?.let { "${it.groupValues[1]}G" } ?: token }
        // Some stores print an article code first: "353406 CONT.LEGGEREZZA G"; Brazilian
        // ones the item number and the barcode: "001 7891000100103 LEITE INTEGRAL".
        val codes = tokens.takeWhile { token -> token.length >= 3 && token.all { it.isDigit() } }
            .take(2)
            .takeIf { it.size < tokens.size }
            .orEmpty()
        val hasCode = codes.isNotEmpty()
        val nameTokens = tokens.drop(codes.size)
        // Confidence of the words that make the name itself, not of codes or specks.
        val nameWords = words.filter { word -> word.text.any { it.isLetter() } }
        return Name(
            text = nameTokens.joinToString(" ").trim { it in ".,;:|-_=\"'‘’" || it.isWhitespace() },
            code = if (hasCode) codes.last() else null,
            confidence = if (nameWords.isEmpty()) 0f else nameWords.map { it.confidence }.average().toFloat(),
            rowIndex = rowIndex,
            count = count ?: 1,
        )
    }

    // endregion

    /**
     * The Portuguese NIF of the store, if [line] has one: not the customer's, nor the
     * "final consumer" placeholder, and with a valid check digit (mod 11).
     */
    private fun portugueseNif(line: String): String? {
        if (CUSTOMER.any { it in line }) return null
        val nif = PORTUGUESE_NIF.find(line)?.groupValues?.get(1)?.filter { it.isDigit() } ?: return null
        if (nif == FINAL_CONSUMER_NIF) return null
        val sum = (0 until 8).sumOf { (nif[it] - '0') * (9 - it) }
        val check = (11 - sum % 11).let { if (it >= 10) 0 else it }
        return nif.takeIf { nif[8] - '0' == check }
    }

    /** The German VAT id of the store ("DE" and nine digits), if [line] has one. */
    private fun germanVatId(line: String): String? =
        GERMAN_VAT_ID.find(line)?.groupValues?.get(1)
            ?.filterNot { it.isWhitespace() }
            ?.replace('O', '0')
            ?.let { "DE$it" }

    // region Total

    /** The last amount of [row], if positive. */
    private fun lastAmount(row: ReceiptRow): Long? =
        row.words.asReversed().firstNotNullOfOrNull { word -> Amounts.parseCents(word.text)?.takeIf { it > 0 } }

    /**
     * Amounts of the total and payment lines from row [from] on, in order; without
     * [includeSubtotals], only what was paid ("SUBTOTAL", "SUBTOTALE" left out).
     */
    private fun totalCandidates(
        rows: List<ReceiptRow>,
        upper: List<String>,
        from: Int,
        includeSubtotals: Boolean = true,
        /** The VAT table's TOTAL row, whose last amount is the tax, not the total. */
        skip: Int? = null,
    ): List<Long> =
        (from until rows.size).filter { it != skip }.mapNotNull { index ->
            val line = upper[index]
            val isTotal = (TOTAL.any { it in line } || SHORT_TOTAL.containsMatchIn(line.trim())) &&
                (includeSubtotals || SUBTOTAL.none { it in line })
            val isPayment = PAYMENT.any { it in line }
            if (!isTotal && !isPayment || NOT_TOTAL.any { it in line }) null else lastAmount(rows[index])
        }

    /**
     * Amounts of the tax lines from row [from] on: VAT included, or tax to add. Subtotals
     * are not, even when they name the tax ("Subtotal sin IVA 102,85", Ecuador).
     */
    private fun taxAmounts(rows: List<ReceiptRow>, upper: List<String>, from: Int): List<Long> =
        (from until rows.size).mapNotNull { index ->
            val line = upper[index]
            if (TAX_LINE.any { it in line } && SUBTOTAL.none { it in line }) lastAmount(rows[index]) else null
        }

    /**
     * The tax added on top of the items (US sales tax): a tax line, or the sum of
     * several (state and city), that together with the items makes what was [paid].
     * Where VAT is included (Italy "DI CUI IVA 0,84", Ecuador "IVA 15%") the items
     * alone already make the total or the payment, so nothing is added. A subtotal
     * equal to the items does not count as paid: "SUBTOTAL 10,00 / TAX 0,80 / TOTAL
     * 10,80" has tax 0,80.
     *
     * A cent off is rounding: line totals rounded one by one add up to a cent more or
     * less than the subtotal the tax was computed on (Ecuador: items 102,86, "Subtotal
     * 102,85", "IVA 7,24", "TOTAL 110,09"). Then the tax is what was paid minus the
     * items, so that the receipt adds up to what was paid.
     */
    private fun addedTax(itemsTotal: Long, paid: List<Long>, taxes: List<Long>): Long? {
        if (itemsTotal <= 0 || taxes.isEmpty() || itemsTotal in paid) return null
        val options = if (taxes.size > 1) taxes + taxes.sum() else taxes
        options.firstOrNull { tax -> itemsTotal + tax in paid }?.let { return it }
        return options.firstNotNullOfOrNull { tax ->
            paid.firstOrNull { abs(itemsTotal + tax - it) == 1L }?.let { it - itemsTotal }
        }
    }

    /**
     * The TOTAL row of a VAT table with the taxable base ("TOTAL  45,72  3,01", Spain)
     * after row [from]: its index and base + tax, the total computed from small print.
     */
    private fun vatTableTotal(rows: List<ReceiptRow>, upper: List<String>, from: Int): Pair<Int, Long>? {
        val header = (from until rows.size).firstOrNull { index -> VAT_TABLE_HEADER.any { it in upper[index] } }
            ?: return null
        val index = (header + 1 until rows.size).firstOrNull { "TOTAL" in upper[it] } ?: return null
        val amounts = rows[index].words.mapNotNull { word -> Amounts.parseCents(word.text)?.takeIf { it > 0 } }
        if (amounts.size < 2) return null
        val (base, tax) = amounts.takeLast(2)
        return if (base > tax) index to base + tax else null
    }

    /**
     * The printed total is cross-checked with the payment lines, since a large or
     * condensed total font is often misread ("1768", "19,9"). Preference: an amount
     * equal to the items' sum, then the most repeated one, then the total line.
     * Where the payment line shares the large font (Mercadona: "48,73" read "48,13"
     * on both), the VAT table's base + tax [vatTable] wins if it is one character
     * away from that choice.
     */
    private fun chooseTotal(candidates: List<Long>, itemsTotal: Long, vatTable: Long? = null): Long? {
        if (itemsTotal in candidates || itemsTotal == vatTable) return itemsTotal
        val printed = if (candidates.isEmpty()) null else {
            val counts = candidates.groupingBy { it }.eachCount()
            val best = counts.values.max()
            candidates.first { counts[it] == best }
        }
        if (vatTable == null || printed == vatTable) return printed
        if (printed == null) return vatTable
        return if (editDistance(Amounts.format(printed), Amounts.format(vatTable)) == 1) vatTable else printed
    }

    /**
     * If the items do not add up to the total, the prices that are a single character
     * away from the value that would make them add up ("11,99" → "1,99", "2,39" →
     * "2,35"): item index → that value. A single one is corrected, keeping the original
     * so the review screen can show it; several are left for the price history to tell
     * apart ("3,99" → "3,95" and "1,79" → "1,75" both make up 4 cents, and the least
     * confident read is not always the misread one).
     *
     * None if a row of the item list with an amount was left out ([unparsed]): then
     * items are missing, and a price one digit away from making up for them is a
     * coincidence ("1,87" → "2,87" for two bags and an item not read). The receipt is
     * then left not adding up, which the review screen shows.
     */
    private fun misreadCandidates(items: List<ParsedItem>, total: Long, unparsed: List<String>): Map<Int, Long> {
        val difference = items.sumOf { it.netCents } - total
        if (difference == 0L) return emptyMap()
        val leftOut = unparsed.any { text -> text.split(' ').any { (Amounts.parseCents(it) ?: 0) > 0 } }
        if (leftOut) return emptyMap()
        return items.withIndex().mapNotNull { (index, item) ->
            val fixed = item.priceCents - difference
            (index to fixed).takeIf {
                fixed > 0 && editDistance(Amounts.format(item.priceCents), Amounts.format(fixed)) == 1
            }
        }.toMap()
    }

    // endregion
}
