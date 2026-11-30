package com.pepesantos.scontrino.ocr

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import com.pepesantos.scontrino.data.AppDatabase
import com.pepesantos.scontrino.ocr.draft.StoreMatcher
import com.pepesantos.scontrino.ocr.parse.ParsedReceipt
import com.pepesantos.scontrino.ocr.parse.ReceiptDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar

/**
 * A scan's preprocessed image (full OCR resolution) and its OCR JSON, written to a temp
 * folder so testers can send both as a fixture. Tester tools only (BuildConfig.TESTER_TOOLS):
 * the FileProvider is declared in src/testerTools. Nothing else is kept: each folder ([LAB], [SCAN]) is
 * overwritten on every write and deleted when its screen is left.
 */
object OcrShareFiles {
    /** Must match src/testerTools/res/xml/tester_share_paths.xml. */
    private const val DIR = "tester-share"

    /** One folder per screen, so the lab and the scan review don't delete each other's. */
    const val LAB = "lab"
    const val SCAN = "scan"

    /** Named after the store and date, see [OcrShareName]. */
    suspend fun write(
        context: Context,
        folder: String,
        image: Bitmap,
        json: String,
        parsed: ParsedReceipt?,
    ): List<File> = withContext(Dispatchers.IO) {
        val baseName = OcrShareName.of(storeName(context, parsed), parsed?.date, today())
        val dir = dir(context, folder).apply { deleteRecursively(); mkdirs() }
        val png = File(dir, "$baseName.png")
        png.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val text = File(dir, "$baseName.json").apply { writeText(json) }
        listOf(png, text)
    }

    fun clear(context: Context, folder: String) {
        dir(context, folder).deleteRecursively()
    }

    /** Opens the share sheet with [files]. */
    fun share(context: Context, files: List<File>) {
        val authority = "${context.packageName}.testershare"
        val uris = files.map { FileProvider.getUriForFile(context, authority, it) }
        val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "*/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            // The ClipData carries the read grant through the chooser to the target app.
            clipData = ClipData.newRawUri(null, uris.first()).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, null))
    }

    /** One of the user's stores, recognised the same way as in the scan review. */
    private suspend fun storeName(context: Context, parsed: ParsedReceipt?): String? {
        parsed ?: return null
        val stores = AppDatabase.getDatabase(context).storeDao().getAll()
        return StoreMatcher.match(stores, parsed.nonItemLines, parsed.vatNumber)?.store?.name
    }

    private fun today(): ReceiptDate = Calendar.getInstance().run {
        ReceiptDate(get(Calendar.YEAR), get(Calendar.MONTH) + 1, get(Calendar.DAY_OF_MONTH))
    }

    private fun dir(context: Context, folder: String) = File(File(context.cacheDir, DIR), folder)
}
