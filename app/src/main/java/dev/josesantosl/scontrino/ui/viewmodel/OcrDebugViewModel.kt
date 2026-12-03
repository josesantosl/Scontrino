package dev.josesantosl.scontrino.ui.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.josesantosl.scontrino.ocr.LayoutAttempt
import dev.josesantosl.scontrino.ocr.OcrJson
import dev.josesantosl.scontrino.ocr.OcrLanguage
import dev.josesantosl.scontrino.ocr.OcrPageSegMode
import dev.josesantosl.scontrino.ocr.OcrResult
import dev.josesantosl.scontrino.ocr.ReceiptImagePreprocessor
import dev.josesantosl.scontrino.ocr.ReceiptRow
import dev.josesantosl.scontrino.ocr.ReceiptScanner
import dev.josesantosl.scontrino.ocr.ScannedReceiptImage
import dev.josesantosl.scontrino.ocr.OcrShareFiles
import dev.josesantosl.scontrino.ocr.parse.ParsedReceipt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

private val DEFAULTS = ReceiptScanner.Options()

data class OcrDebugUiState(
    val sourceUri: Uri? = null,
    /** Ordered: the first language is Tesseract's primary one. */
    val languages: List<OcrLanguage> = DEFAULTS.languages,
    val detectDocument: Boolean = DEFAULTS.preprocessing.detectDocument,
    val deskew: Boolean = DEFAULTS.preprocessing.deskew,
    val removeLines: Boolean = DEFAULTS.preprocessing.removeLines,
    val binarize: Boolean = DEFAULTS.preprocessing.binarize,
    val pageSegMode: OcrPageSegMode = DEFAULTS.pageSegMode,
    /** If the chosen mode's reading does not add up, try the other modes too. */
    val tryOtherModes: Boolean = DEFAULTS.tryOtherModes,
    val isProcessing: Boolean = false,
    val processedImage: Bitmap? = null,
    val detection: ReceiptImagePreprocessor.Detection? = null,
    val skewAngle: Double? = null,
    val result: OcrResult? = null,
    val rows: List<ReceiptRow> = emptyList(),
    val parsed: ParsedReceipt? = null,
    /** The image and rows of [parsed], for the review screen. */
    val scanImage: ScannedReceiptImage? = null,
    /** Every mode tried on the last run, in order; the chosen one is [usedMode]. */
    val attempts: List<LayoutAttempt> = emptyList(),
    val usedMode: OcrPageSegMode? = null,
    /** The user's product names (normalized), to rank readings by names already known. */
    val knownNames: Set<String> = emptySet(),
    val error: String? = null,
) {
    val canRun: Boolean get() = sourceUri != null && languages.isNotEmpty() && !isProcessing

    fun toScanOptions() = ReceiptScanner.Options(
        languages = languages,
        preprocessing = ReceiptImagePreprocessor.Options(
            detectDocument = detectDocument,
            deskew = deskew,
            removeLines = removeLines,
            binarize = binarize,
        ),
        pageSegMode = pageSegMode,
        tryOtherModes = tryOtherModes,
    )
}

/**
 * Lab screen state for receipt scanning: the same pipeline as the scan feature
 * ([ReceiptScanner]), with every knob exposed and every intermediate step shown.
 * No data is persisted.
 */
class OcrDebugViewModel @JvmOverloads constructor(
    application: Application,
    private val scanner: ReceiptScanner = ReceiptScanner(application),
) : AndroidViewModel(application) {

    // Starts from the receipt languages in the settings, like the real scan.
    private val _uiState = MutableStateFlow(
        OcrDebugUiState(languages = ReceiptScanner.languagesFromSettings(application))
    )
    val uiState: StateFlow<OcrDebugUiState> = _uiState.asStateFlow()

    private var runJob: Job? = null

    fun onImageSelected(uri: Uri) {
        runJob?.cancel()
        _uiState.update {
            it.copy(
                sourceUri = uri, isProcessing = false, processedImage = null,
                detection = null, skewAngle = null, result = null, rows = emptyList(), parsed = null,
                scanImage = null, attempts = emptyList(), usedMode = null, error = null,
            )
        }
        run()
    }

    /**
     * A photo coming from the scan review: read again with the scan feature's own options
     * (default knobs, languages from the settings), so the lab shows that same reading.
     */
    fun openScan(uri: Uri) {
        runJob?.cancel()
        _uiState.update {
            OcrDebugUiState(
                sourceUri = uri,
                languages = ReceiptScanner.languagesFromSettings(getApplication()),
                knownNames = it.knownNames,
            )
        }
        run()
    }

    fun toggleLanguage(language: OcrLanguage) = _uiState.update {
        val languages = if (language in it.languages) it.languages - language else it.languages + language
        it.copy(languages = languages)
    }

    fun setDetectDocument(enabled: Boolean) = _uiState.update { it.copy(detectDocument = enabled) }
    fun setDeskew(enabled: Boolean) = _uiState.update { it.copy(deskew = enabled) }
    fun setRemoveLines(enabled: Boolean) = _uiState.update { it.copy(removeLines = enabled) }
    fun setBinarize(enabled: Boolean) = _uiState.update { it.copy(binarize = enabled) }
    fun setPageSegMode(mode: OcrPageSegMode) = _uiState.update { it.copy(pageSegMode = mode) }
    fun setTryOtherModes(enabled: Boolean) = _uiState.update { it.copy(tryOtherModes = enabled) }

    fun run() {
        val state = _uiState.value
        val uri = state.sourceUri ?: return
        if (!state.canRun) return

        runJob = viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, error = null) }
            try {
                val scan = scanner.scan(uri, state.toScanOptions()) { processed ->
                    _uiState.update {
                        it.copy(
                            processedImage = processed.bitmap,
                            detection = processed.detection,
                            skewAngle = processed.skewAngle,
                        )
                    }
                }
                val scanImage = withContext(Dispatchers.Default) {
                    ScannedReceiptImage.of(scan, uri, testerShare = ::shareFiles)
                }
                _uiState.update {
                    it.copy(
                        scanImage = scanImage,
                        result = scan.best.result,
                        rows = scan.best.rows,
                        parsed = scan.best.parsed,
                        attempts = scan.attempts,
                        usedMode = scan.best.mode,
                        knownNames = scan.knownNames,
                        isProcessing = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "OCR failed", e)
                _uiState.update { it.copy(isProcessing = false, error = e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    fun exportJson(): String? {
        val state = _uiState.value
        val result = state.result ?: return null
        return OcrJson.toJson(result, state.rows)
    }

    /** The preprocessed image and [exportJson] of the last run, see [OcrShareFiles]. */
    suspend fun shareFiles(): List<File>? {
        val state = _uiState.value
        val bitmap = state.processedImage ?: return null
        val json = exportJson() ?: return null
        return OcrShareFiles.write(getApplication(), OcrShareFiles.LAB, bitmap, json, state.parsed)
    }

    override fun onCleared() {
        OcrShareFiles.clear(getApplication(), OcrShareFiles.LAB)
    }

    private companion object {
        const val TAG = "OcrDebugViewModel"
    }
}
