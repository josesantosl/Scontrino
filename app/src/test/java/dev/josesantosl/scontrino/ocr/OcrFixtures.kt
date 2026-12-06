package dev.josesantosl.scontrino.ocr

import org.json.JSONObject
import java.io.File

/**
 * Loads real receipts exported from the OCR debug screen ("Copy JSON") and saved
 * under src/test/resources/ocr/. Only the words are needed: rows are rebuilt by
 * the code under test.
 */
object OcrFixtures {

    fun json(name: String): JSONObject {
        val stream = javaClass.classLoader!!.getResourceAsStream("ocr/$name.json")
            ?: error("Fixture not found: ocr/$name.json")
        return JSONObject(stream.bufferedReader().use { it.readText() })
    }

    /** Names of all the fixtures, without ".json". */
    fun names(): List<String> {
        val dir = File(javaClass.classLoader!!.getResource("ocr")!!.toURI())
        return dir.listFiles { file -> file.extension == "json" }!!.map { it.nameWithoutExtension }.sorted()
    }

    fun words(name: String): List<OcrWord> {
        val words = json(name).getJSONArray("words")
        return (0 until words.length()).map { i ->
            val word = words.getJSONObject(i)
            val box = word.getJSONArray("box")
            OcrWord(
                text = word.getString("text"),
                box = BoundingBox(box.getInt(0), box.getInt(1), box.getInt(2), box.getInt(3)),
                confidence = word.getDouble("confidence").toFloat(),
                line = if (word.has("line")) word.getInt("line") else null,
            )
        }
    }
}
