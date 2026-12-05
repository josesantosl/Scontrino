package dev.josesantosl.scontrino.ocr

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import dev.josesantosl.scontrino.data.AppDatabase
import dev.josesantosl.scontrino.ocr.draft.StoreMatcher
import dev.josesantosl.scontrino.ocr.parse.ParsedReceipt
import dev.josesantosl.scontrino.ocr.parse.ReceiptDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * A scan's original photo, byte for byte (EXIF orientation included), and its OCR JSON,
 * packed in one zip in a temp folder so testers can send both: the photo feeds the photo
 * regression test (which runs the whole pipeline, preprocessing included), the JSON the
 * parser fixtures. A zip because messaging apps (WhatsApp) recompress photos, even "HD",
 * but send a zip as a document, untouched.
 *
 * Tester tools only (BuildConfig.TESTER_TOOLS), through the app's FileProvider (main
 * manifest). Nothing else is kept: each folder ([LAB], [SCAN]) is overwritten on every
 * write and deleted when its screen is left.
 */
object OcrShareFiles {
    /** Must match res/xml/share_paths.xml. */
    private const val DIR = "tester-share"

    /** One folder per screen, so the lab and the scan review don't delete each other's. */
    const val LAB = "lab"
    const val SCAN = "scan"

    /**
     * Named after the store and date, see [OcrShareName]. Call it right after the scan: a
     * camera photo is replaced by the next one, and a gallery photo's read grant may not last.
     */
    suspend fun write(
        context: Context,
        folder: String,
        photo: Uri,
        json: String,
        parsed: ParsedReceipt?,
    ): List<File> = withContext(Dispatchers.IO) {
        val baseName = OcrShareName.of(storeName(context, parsed), parsed?.date, today())
        val dir = dir(context, folder).apply { deleteRecursively(); mkdirs() }
        val zip = File(dir, "$baseName.zip")
        val input = context.contentResolver.openInputStream(photo)
            ?: throw IllegalStateException("Can't open $photo")
        ZipOutputStream(zip.outputStream().buffered()).use { out ->
            out.putNextEntry(ZipEntry("$baseName.${extension(context, photo)}"))
            input.use { it.copyTo(out) }
            out.closeEntry()
            out.putNextEntry(ZipEntry("$baseName.json"))
            out.write(json.toByteArray())
            out.closeEntry()
        }
        listOf(zip)
    }

    /** "png" for PNG photos (screenshots), else "jpg": what cameras and galleries give. */
    private fun extension(context: Context, photo: Uri): String {
        val type = context.contentResolver.getType(photo)
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(MimeTypeMap.getFileExtensionFromUrl(photo.toString()))
        return if (type == "image/png") "png" else "jpg"
    }

    fun clear(context: Context, folder: String) {
        dir(context, folder).deleteRecursively()
    }

    /** Opens the share sheet with the zip written by [write]. */
    fun share(context: Context, files: List<File>) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", files.single())
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            // The ClipData carries the read grant through the chooser to the target app.
            clipData = ClipData.newRawUri(null, uri)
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
