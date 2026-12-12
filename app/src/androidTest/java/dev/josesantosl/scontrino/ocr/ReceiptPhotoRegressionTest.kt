package dev.josesantosl.scontrino.ocr

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.josesantosl.scontrino.ocr.draft.ProductNames
import dev.josesantosl.scontrino.ocr.parse.ParsedReceipt
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Runs the whole scanning pipeline (preprocessing, Tesseract, layout choice, parser) on real
 * receipt photos, so a change anywhere in it can't silently break receipts that read fine
 * today. Unit tests only cover what comes after the OCR.
 *
 * Each receipt is a pair in `androidTest/assets/receipts/`: `<name>.jpg` (or .png) and
 * `<name>.json`. Both are kept out of git (.gitignore): personal, local only. With no
 * receipts the test is skipped; a JSON without its photo too. Only in the test APK: never
 * in the app builds.
 * Run it on an emulator, not on a phone with real data: the app is uninstalled after the run.
 * ```
 * {
 *   "source": "Store, city, date; how the photo was taken; what was blanked.",
 *   "languages": ["ita", "eng"],
 *   "monthFirstDates": false,
 *   "expected": {                       // what is PRINTED, not what is read today
 *     "total": 806, "date": "2026-11-09", "vatNumber": "02924950963",
 *     "items": [{"name": "DRINK SOIA CRF BIO 1", "price": 219}, ...]  // line totals, cents
 *   },
 *   "baseline": {                       // how well it reads today
 *     "items": 3, "names": 3, "prices": 4, "maxExtra": 0,
 *     "fields": ["total", "date", "vatNumber"]
 *   }
 * }
 * ```
 * A receipt fails when it reads worse than its baseline; reading better only shows in the
 * report, so the baseline can be raised by hand. The report ends with the total score.
 *
 * Adding a photo: put it with a JSON holding only "source" and "languages", and run. The
 * failure message gives the reading as an "expected" block: fix it to what is printed and
 * run again; the next message gives the "baseline" to paste.
 *
 * Trying an option (A/B): `-Pandroid.testInstrumentationRunnerArguments.variant=removeLines=true`
 * (several separated by commas; see [Variant]) reads every photo a second time with it. The
 * report shows both readings and both totals; only the default one (A) can fail the test.
 *
 * Results can differ a little between ARM phones and the x86_64 emulator; baselines are
 * meant for one of them (say which in "source").
 */
@RunWith(AndroidJUnit4::class)
class ReceiptPhotoRegressionTest {

    private val testContext: Context = InstrumentationRegistry.getInstrumentation().context
    private val appContext: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun receiptPhotosReadAtLeastAsWellAsBefore() = runBlocking {
        val assets = testContext.assets.list(DIR).orEmpty().toSet()
        val names = assets
            .filter { it.endsWith(".json") }
            .map { it.removeSuffix(".json") }
            .filter { name -> PHOTO_EXTENSIONS.any { "$name.$it" in assets } }
            .sorted()
        assumeTrue("No receipt photos in androidTest/assets/$DIR", names.isNotEmpty())
        val variant = InstrumentationRegistry.getArguments().getString("variant")?.let(Variant::parse)

        // No known product names: the layout choice must not depend on this device's data.
        val scanner = ReceiptScanner(appContext, knownNames = { emptySet() })
        val reports = names.map { check(scanner, it, variant) }

        val text = buildString {
            append(reports.joinToString("\n\n") { it.text })
            append("\n\n")
            append(totals(reports.mapNotNull { it.a }, variant?.let { "A (default)" } ?: "TOTAL"))
            if (variant != null) {
                append("\n")
                append(totals(reports.mapNotNull { it.b }, "B ($variant)"))
                append("\n")
                append(comparison(reports))
            }
        }
        text.lines().forEach { Log.i(TAG, it) }
        if (reports.any { it.failed }) fail("Receipt photos read worse than before:\n\n$text")
    }

    private class Report(
        val name: String,
        val text: String,
        val failed: Boolean,
        /** Default options; null when the receipt has no "expected" block yet. */
        val a: Score? = null,
        /** The variant's reading, if one was asked for. */
        val b: Score? = null,
    )

    private suspend fun check(scanner: ReceiptScanner, name: String, variant: Variant?): Report {
        val spec = JSONObject(testContext.assets.open("$DIR/$name.json").use { it.reader().readText() })
        val photo = photoFile(name)

        val languages = OcrLanguage.fromCodes(spec.getJSONArray("languages").strings()) {
            error("$name: unknown languages")
        }
        val options = ReceiptScanner.Options(
            languages = languages,
            monthFirstDates = spec.optBoolean("monthFirstDates", false),
        )
        val parsed = scanner.scan(Uri.fromFile(photo), options).parsed
        val parsedB = variant?.let { scanner.scan(Uri.fromFile(photo), it.applyTo(options)).parsed }
        photo.delete()

        val expected = spec.optJSONObject("expected")
            ?: return Report(name, "$name: new photo, check this reading against the receipt and save it as \"expected\":\n${expectedJson(parsed)}", true)
        val score = Score.of(expected, parsed)
        val scoreB = parsedB?.let { Score.of(expected, it) }
        val prefix = if (variant != null) "A: " else ""
        fun lines(first: String, vararg more: String) = (listOf(first) + more).filter { it.isNotBlank() }.joinToString("\n")
        val variantLines = scoreB?.let { arrayOf("  B: ${it.summary()}", it.details.prependIndent("  ")) }.orEmpty()
        val baseline = spec.optJSONObject("baseline")
            ?: return Report(
                name,
                lines(
                    "$name: no baseline yet, paste this:", "  ${score.baselineJson()}",
                    "  $prefix${score.summary()}", score.details, *variantLines,
                ),
                true, score, scoreB,
            )

        val problems = mutableListOf<String>()
        val better = mutableListOf<String>()
        fun atLeast(key: String, value: Int) {
            val min = baseline.optInt(key, 0)
            if (value < min) problems += "$key $value < $min" else if (value > min) better += "$key $value > $min"
        }
        atLeast("items", score.items)
        atLeast("names", score.names)
        atLeast("prices", score.prices)
        val maxExtra = baseline.optInt("maxExtra", 0)
        if (score.extra > maxExtra) problems += "extra items ${score.extra} > $maxExtra"
        else if (score.extra < maxExtra) better += "extra items ${score.extra} < $maxExtra"
        val required = baseline.optJSONArray("fields")?.strings().orEmpty()
        for (field in required) if (field !in score.fieldsRight) problems += "$field wrong"
        for (field in score.fieldsRight) if (field !in required) better += "$field now right"

        val status = when {
            problems.isNotEmpty() -> "WORSE (${problems.joinToString()})"
            better.isNotEmpty() -> "BETTER, raise the baseline (${better.joinToString()})"
            else -> "same"
        }
        return Report(
            name,
            lines("$name: $status", "  $prefix${score.summary()}", score.details, *variantLines),
            problems.isNotEmpty(), score, scoreB,
        )
    }

    /** Copies the photo out of the test APK: the scanner reads a Uri. */
    private fun photoFile(name: String): File {
        val asset = PHOTO_EXTENSIONS.map { "$name.$it" }
            .first { it in testContext.assets.list(DIR).orEmpty() }
        val file = File(appContext.cacheDir, "regression-$asset")
        testContext.assets.open("$DIR/$asset").use { input -> file.outputStream().use { input.copyTo(it) } }
        return file
    }

    /**
     * Options to try against the default ones, e.g. "removeLines=true,pageSegMode=SINGLE_BLOCK".
     * Keys: the preprocessing switches (detectDocument, deskew, removeLines, binarize),
     * pageSegMode (AUTO, SINGLE_COLUMN, SINGLE_BLOCK) and tryOtherModes.
     */
    private class Variant(private val changes: Map<String, String>) {

        fun applyTo(options: ReceiptScanner.Options): ReceiptScanner.Options =
            changes.entries.fold(options) { current, (key, value) ->
                val pre = current.preprocessing
                when (key) {
                    "detectDocument" -> current.copy(preprocessing = pre.copy(detectDocument = value.toBooleanStrict()))
                    "deskew" -> current.copy(preprocessing = pre.copy(deskew = value.toBooleanStrict()))
                    "removeLines" -> current.copy(preprocessing = pre.copy(removeLines = value.toBooleanStrict()))
                    "binarize" -> current.copy(preprocessing = pre.copy(binarize = value.toBooleanStrict()))
                    "pageSegMode" -> current.copy(pageSegMode = OcrPageSegMode.valueOf(value))
                    "tryOtherModes" -> current.copy(tryOtherModes = value.toBooleanStrict())
                    else -> error("Unknown variant option \"$key\"")
                }
            }

        override fun toString() = changes.entries.joinToString(",") { (key, value) -> "$key=$value" }

        companion object {
            fun parse(text: String) = Variant(
                text.split(',').filter { it.isNotBlank() }.associate { part ->
                    val (key, value) = part.split('=', limit = 2).map { it.trim() }
                    key to value
                }
            )
        }
    }

    /** How much of what is printed was read. */
    private class Score(
        /** Expected items read with the same name and price. */
        val items: Int,
        val names: Int,
        val prices: Int,
        /** Items read that aren't on the receipt (by price). */
        val extra: Int,
        val fieldsRight: Set<String>,
        /** Items printed on the receipt. */
        val count: Int,
        /** Fields (total, date, tax number) given in "expected". */
        val fieldsExpected: Int,
        val details: String,
        /** Prices the parser changed, by outcome: [FIXED], [BROKE] or [UNCLEAR]. */
        val corrections: Map<String, Int> = emptyMap(),
    ) {
        fun summary(): String =
            "items $items/$count, names $names/$count, prices $prices/$count, extra $extra, " +
                "right: ${fieldsRight.sorted().joinToString().ifEmpty { "none" }}"

        fun baselineJson(): String =
            "\"baseline\": {\"items\": $items, \"names\": $names, \"prices\": $prices, \"maxExtra\": $extra, " +
                "\"fields\": [${fieldsRight.sorted().joinToString { "\"$it\"" }}]}"

        /** One number to compare readings by: everything right counts one, extra items minus one. */
        val points: Int get() = items + names + prices + fieldsRight.size - extra

        companion object {
            fun of(expected: JSONObject, parsed: ParsedReceipt): Score {
                val wanted = expected.getJSONArray("items").let { array ->
                    (0 until array.length()).map { i ->
                        val item = array.getJSONObject(i)
                        Pair(normalize(item.getString("name")), item.getLong("price"))
                    }
                }
                val read = parsed.items.map { Pair(normalize(it.name), it.priceCents) }

                val missing = wanted.minusEach(read)
                val unexpected = read.minusEach(wanted)
                val corrected = parsed.items.mapNotNull { item ->
                    val readCents = item.correctedFromCents ?: return@mapNotNull null
                    val name = normalize(item.name)
                    val printed = wanted.filter { it.first == name }.map { it.second }
                    val prices = printed.ifEmpty { wanted.map { it.second } }
                    val outcome = when {
                        item.priceCents in prices && readCents !in prices -> FIXED
                        readCents in prices && item.priceCents !in prices -> BROKE
                        else -> UNCLEAR
                    }
                    val price = "%d,%02d".format(item.priceCents / 100, item.priceCents % 100)
                    outcome to "${Pair(name, readCents).show()} -> $price $outcome"
                }
                val details = buildString {
                    if (missing.isNotEmpty()) append("  not read: ${missing.joinToString { it.show() }}\n")
                    if (unexpected.isNotEmpty()) append("  read instead: ${unexpected.joinToString { it.show() }}\n")
                    if (corrected.isNotEmpty()) append("  corrected: ${corrected.joinToString { it.second }}\n")
                }.trimEnd()

                val fields = buildSet {
                    if (expected.has("total") && parsed.totalCents == expected.getLong("total")) add("total")
                    if (expected.has("date") && parsed.date?.let { "%04d-%02d-%02d".format(it.year, it.month, it.day) } == expected.getString("date")) add("date")
                    if (expected.has("vatNumber") && parsed.vatNumber == expected.getString("vatNumber")) add("vatNumber")
                }
                return Score(
                    items = wanted.size - missing.size,
                    names = wanted.size - wanted.map { it.first }.minusEach(read.map { it.first }).size,
                    prices = wanted.size - wanted.map { it.second }.minusEach(read.map { it.second }).size,
                    extra = read.map { it.second }.minusEach(wanted.map { it.second }).size,
                    fieldsRight = fields,
                    count = wanted.size,
                    fieldsExpected = listOf("total", "date", "vatNumber").count { expected.has(it) },
                    details = details,
                    corrections = corrected.groupingBy { it.first }.eachCount(),
                )
            }

            /**
             * Outcomes of a corrected price, against what is printed (the item of that name,
             * or any item if the name was misread): the read price was wrong and the new one
             * is right; the read one was right; neither is.
             */
            const val FIXED = "fixed"
            const val BROKE = "BROKE"
            const val UNCLEAR = "unclear"

            // The name is an argument, not part of the format: names hold '%' ("CORNY 0% CHOCOLEC").
            private fun Pair<String, Long>.show() = "\"%s\" %d,%02d".format(first, second / 100, second % 100)
        }
    }

    private companion object {
        const val DIR = "receipts"
        const val TAG = "ReceiptRegression"
        val PHOTO_EXTENSIONS = listOf("jpg", "jpeg", "png")

        /** Same comparison as the app's product names (case and spaces ignored). */
        fun normalize(name: String) = ProductNames.normalize(name)

        /** Sum over every receipt, e.g. "TOTAL: items 92/120, names ..., fields 25/29". */
        fun totals(scores: List<Score>, label: String): String {
            val count = scores.sumOf { it.count }
            return "$label: items ${scores.sumOf { it.items }}/$count, names ${scores.sumOf { it.names }}/$count, " +
                "prices ${scores.sumOf { it.prices }}/$count, extra ${scores.sumOf { it.extra }}, " +
                "fields ${scores.sumOf { it.fieldsRight.size }}/${scores.sumOf { it.fieldsExpected }}, " +
                "points ${scores.sumOf { it.points }}; corrected prices: " +
                listOf(Score.FIXED, Score.BROKE, Score.UNCLEAR)
                    .joinToString { outcome -> "${scores.sumOf { it.corrections[outcome] ?: 0 }} $outcome" }
        }

        /** Where the variant reads better or worse than the default, by points. */
        fun comparison(reports: List<Report>): String {
            val pairs = reports.mapNotNull { report ->
                val a = report.a ?: return@mapNotNull null
                val b = report.b ?: return@mapNotNull null
                report.name to b.points - a.points
            }
            val better = pairs.filter { it.second > 0 }.joinToString { "${it.first} +${it.second}" }
            val worse = pairs.filter { it.second < 0 }.joinToString { "${it.first} ${it.second}" }
            return "B vs A: ${pairs.sumOf { it.second }.let { if (it > 0) "+$it" else "$it" }} points; " +
                "better in: ${better.ifEmpty { "none" }}; worse in: ${worse.ifEmpty { "none" }}"
        }

        /** This list minus each element of [other] once (multiset difference). */
        fun <T> List<T>.minusEach(other: List<T>): List<T> {
            val left = other.groupingBy { it }.eachCount().toMutableMap()
            return filter { element ->
                val count = left[element] ?: 0
                if (count > 0) { left[element] = count - 1; false } else true
            }
        }

        fun org.json.JSONArray.strings(): List<String> = (0 until length()).map { getString(it) }

        /** The reading in the "expected" format, to be checked against the paper. */
        fun expectedJson(parsed: ParsedReceipt): String = buildString {
            append("\"expected\": {\n")
            parsed.totalCents?.let { append("  \"total\": $it,\n") }
            parsed.date?.let { append("  \"date\": \"%04d-%02d-%02d\",\n".format(it.year, it.month, it.day)) }
            parsed.vatNumber?.let { append("  \"vatNumber\": \"$it\",\n") }
            append("  \"items\": [\n")
            append(parsed.items.joinToString(",\n") { item ->
                "    {\"name\": ${JSONObject.quote(item.name)}, \"price\": ${item.priceCents}}"
            })
            append("\n  ]\n}")
        }
    }
}
