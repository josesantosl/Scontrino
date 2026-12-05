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
 * report, so the baseline can be raised by hand.
 *
 * Adding a photo: put it with a JSON holding only "source" and "languages", and run. The
 * failure message gives the reading as an "expected" block: fix it to what is printed and
 * run again; the next message gives the "baseline" to paste.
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

        // No known product names: the layout choice must not depend on this device's data.
        val scanner = ReceiptScanner(appContext, knownNames = { emptySet() })
        val reports = names.map { check(scanner, it) }

        val text = reports.joinToString("\n\n") { it.text }
        text.lines().forEach { Log.i(TAG, it) }
        if (reports.any { it.failed }) fail("Receipt photos read worse than before:\n\n$text")
    }

    private class Report(val text: String, val failed: Boolean)

    private suspend fun check(scanner: ReceiptScanner, name: String): Report {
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
        photo.delete()

        val expected = spec.optJSONObject("expected")
            ?: return Report("$name: new photo, check this reading against the receipt and save it as \"expected\":\n${expectedJson(parsed)}", true)
        val score = Score.of(expected, parsed)
        val baseline = spec.optJSONObject("baseline")
            ?: return Report("$name: ${score.summary(expected)}\n${score.details}\nNo baseline yet, paste this:\n${score.baselineJson()}", true)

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
        return Report("$name: $status\n  ${score.summary(expected)}\n${score.details}", problems.isNotEmpty())
    }

    /** Copies the photo out of the test APK: the scanner reads a Uri. */
    private fun photoFile(name: String): File {
        val asset = PHOTO_EXTENSIONS.map { "$name.$it" }
            .first { it in testContext.assets.list(DIR).orEmpty() }
        val file = File(appContext.cacheDir, "regression-$asset")
        testContext.assets.open("$DIR/$asset").use { input -> file.outputStream().use { input.copyTo(it) } }
        return file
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
        val details: String,
    ) {
        fun summary(expected: JSONObject): String {
            val count = expected.getJSONArray("items").length()
            return "items $items/$count, names $names/$count, prices $prices/$count, extra $extra, " +
                "right: ${fieldsRight.sorted().joinToString().ifEmpty { "none" }}"
        }

        fun baselineJson(): String =
            "\"baseline\": {\"items\": $items, \"names\": $names, \"prices\": $prices, \"maxExtra\": $extra, " +
                "\"fields\": [${fieldsRight.sorted().joinToString { "\"$it\"" }}]}"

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
                val details = buildString {
                    if (missing.isNotEmpty()) append("  not read: ${missing.joinToString { it.show() }}\n")
                    if (unexpected.isNotEmpty()) append("  read instead: ${unexpected.joinToString { it.show() }}\n")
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
                    details = details,
                )
            }

            private fun Pair<String, Long>.show() = "\"$first\" %d,%02d".format(second / 100, second % 100)
        }
    }

    private companion object {
        const val DIR = "receipts"
        const val TAG = "ReceiptRegression"
        val PHOTO_EXTENSIONS = listOf("jpg", "jpeg", "png")

        /** Same comparison as the app's product names (case and spaces ignored). */
        fun normalize(name: String) = ProductNames.normalize(name)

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
