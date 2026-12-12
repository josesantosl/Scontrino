package dev.josesantosl.scontrino.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.WindowInsetsRulers
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.core.view.ViewCompat
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.josesantosl.scontrino.R
import dev.josesantosl.scontrino.data.alias.AliasRules
import dev.josesantosl.scontrino.data.model.Category
import dev.josesantosl.scontrino.data.model.ItemEntry
import dev.josesantosl.scontrino.data.model.Product
import dev.josesantosl.scontrino.data.model.ReceiptWithStoreName
import dev.josesantosl.scontrino.data.catalog.KnownStore
import dev.josesantosl.scontrino.data.catalog.StoreSuggestions
import dev.josesantosl.scontrino.data.model.Store
import dev.josesantosl.scontrino.data.model.byIdOrOther
import dev.josesantosl.scontrino.ocr.ScannedReceiptImage
import dev.josesantosl.scontrino.ocr.draft.ReceiptDraft
import dev.josesantosl.scontrino.ui.components.ReceiptLines
import dev.josesantosl.scontrino.ui.components.ReceiptPhotoViewer
import dev.josesantosl.scontrino.ui.components.LocalCurrency
import dev.josesantosl.scontrino.ui.components.LocalTaxIncluded
import dev.josesantosl.scontrino.ui.components.LocalTaxRates
import dev.josesantosl.scontrino.ui.components.Money
import dev.josesantosl.scontrino.ui.components.Dates
import dev.josesantosl.scontrino.ui.components.AliasDialog
import dev.josesantosl.scontrino.ui.components.CategoryPickerDialog
import dev.josesantosl.scontrino.ui.components.rememberSuggestionRegion
import dev.josesantosl.scontrino.ui.theme.CategoryIcons
import dev.josesantosl.scontrino.ui.theme.displayName
import dev.josesantosl.scontrino.ui.theme.displayColor
import dev.josesantosl.scontrino.ui.theme.icon
import dev.josesantosl.scontrino.ui.tutorial.ItemCardTarget
import dev.josesantosl.scontrino.ui.tutorial.ItemSizeTarget
import dev.josesantosl.scontrino.ui.tutorial.LocalTutorial
import dev.josesantosl.scontrino.ui.tutorial.ReceiptStep
import dev.josesantosl.scontrino.ui.tutorial.TutorialTarget
import dev.josesantosl.scontrino.ui.tutorial.tutorialTarget
import dev.josesantosl.scontrino.ui.viewmodel.AutoFilled
import dev.josesantosl.scontrino.ui.viewmodel.CategoryMatcher
import dev.josesantosl.scontrino.ui.viewmodel.PurchaseHistory
import dev.josesantosl.scontrino.ui.viewmodel.prefilledWith
import kotlinx.coroutines.delay

/**
 * Screen for creating or editing a receipt.
 * Features automatic category detection, store/product autocompletion, a dynamic item list, and date selection.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddReceiptScreen(
    onNavigateBack: () -> Unit,
    /** [tax] is added on top of the items (US sales tax); 0 when prices include it. */
    onSave: (storeName: String, date: Long, note: String?, items: List<ItemEntry>, tax: Double) -> Unit,
    categories: List<Category> = emptyList(),
    existingReceipt: ReceiptWithStoreName? = null,
    existingItems: List<ItemEntry> = emptyList(),
    availableStores: List<Store> = emptyList(),
    /** Bundled chains, suggested after the user's own stores. */
    knownStores: List<KnownStore> = emptyList(),
    availableProducts: List<Product> = emptyList(),
    /** Data read from a receipt photo, to prefill a new receipt for review. */
    draft: ReceiptDraft? = null,
    /**
     * The photo [draft] was read from: each scanned card shows its lines, and the top bar
     * button opens the whole photo (where scanning again moves to).
     */
    scanImage: ScannedReceiptImage? = null,
    /** Past purchases in the store being typed, requested through [onStoreNameChange]. */
    purchaseHistory: PurchaseHistory = PurchaseHistory.EMPTY,
    onStoreNameChange: (String) -> Unit = {},
    /**
     * Fill this new receipt from a photo instead (top bar button); null hides it. Gets what
     * is typed above the items, to hand back through [typed]. The items are replaced, so it
     * asks first if there are any.
     */
    onScan: ((TypedHeader) -> Unit)? = null,
    /**
     * Store, date and note typed before scanning (or before cancelling the scan). The scan's
     * own store and date win when it finds them.
     */
    typed: TypedHeader? = null,
    /**
     * Opens the OCR lab (top bar button, tester tools only), with [scanImage]'s photo when
     * reviewing a scan; null hides it. This screen stays as it is underneath.
     */
    onOpenLab: (() -> Unit)? = null,
    /**
     * Shares [scanImage]'s image and OCR JSON (button above the note, tester tools only, with
     * the lab icon to tell it is part of testing); null hides it.
     */
    onShareScan: (() -> Unit)? = null,
) {
    val receiptId = existingReceipt?.receipt?.id ?: -1
    val isEditMode = existingReceipt != null
    // Rows read from the photo keep the receipt's own prices: only rows added by hand are prefilled.
    val scannedRowCount = if (isEditMode) 0 else draft?.items?.size ?: 0
    
    // State reset logic: when receiptId changes, reset storeName, note, and items.
    // Saveable, so what is typed survives leaving the receipts tab (and rotating).
    var storeName by rememberSaveable(receiptId) {
        mutableStateOf(
            existingReceipt?.storeName
                ?: draft?.storeName?.ifBlank { null }
                ?: typed?.storeName
                ?: ""
        )
    }
    var note by rememberSaveable(receiptId) { mutableStateOf(existingReceipt?.receipt?.note ?: typed?.note ?: "") }

    // Tax on top of the items. Shown when the settings say prices exclude it, and always
    // for a receipt that already has one (saved, or read from the photo).
    val initialTax = existingReceipt?.receipt?.tax ?: 0.0
    var taxInput by rememberSaveable(receiptId) {
        val start = if (isEditMode) initialTax else draft?.tax ?: 0.0
        mutableStateOf(if (start == 0.0) "" else start.toString())
    }
    val tax = taxInput.replace(',', '.').toDoubleOrNull() ?: 0.0
    val taxIncluded = LocalTaxIncluded.current
    val showTax = !taxIncluded || initialTax > 0.0 || (draft?.tax ?: 0.0) > 0.0
    val currency = existingReceipt?.receipt?.currency ?: LocalCurrency.current
    
    val items = rememberSaveable(receiptId, saver = ReceiptSavers.ItemRows) { mutableStateListOf<ItemEntry>() }

    // Tax from the rates in the settings. It fills the field of a new receipt until the user
    // types one; a saved receipt or a tax line read from the photo wins, and then it's only a check.
    val taxRates = LocalTaxRates.current
    val computedTax = if (taxIncluded || !taxRates.isSet) null else taxRates.taxOn(items, categories)
    var taxTyped by rememberSaveable(receiptId) { mutableStateOf(isEditMode || (draft?.tax ?: 0.0) > 0.0) }
    LaunchedEffect(computedTax, taxTyped) {
        if (!taxTyped && computedTax != null) {
            taxInput = if (computedTax == 0.0) "" else String.format(java.util.Locale.ROOT, "%.2f", computedTax)
        }
    }

    // Alias already given to each product, so that a known name shows its alias at once.
    val aliasByName = remember(availableProducts) {
        availableProducts.filter { it.alias != null }.associate { it.name.trim().lowercase() to it.alias }
    }
    fun knownAlias(name: String): String? = aliasByName[name.trim().lowercase()]

    fun detectedCategoryId(text: String): Int? =
        CategoryMatcher.detectCategoryLabel(text)?.let { label -> categories.find { it.label == label }?.id }

    /**
     * Category of a row: the one already used by its alias group wins (it was chosen or
     * confirmed by the user), then the one detected from the name, then from the alias,
     * and otherwise [current]. [products] may include rows not saved yet.
     */
    fun categoryFor(name: String, alias: String?, current: Int, products: List<Product> = availableProducts): Int =
        alias?.takeIf { it.isNotBlank() }?.let { AliasRules.groupCategoryId(it, products) }
            ?: detectedCategoryId(name)
            ?: alias?.takeIf { it.isNotBlank() }?.let { detectedCategoryId(it) }
            ?: current
    // Row whose alias is being edited (long press on its card).
    var aliasRowIndex by rememberSaveable { mutableStateOf<Int?>(null) }

    // The saved items last copied into [items]: coming back to this screen (from another tab)
    // keeps the edits instead of copying them again.
    var loadedItems by rememberSaveable(receiptId, stateSaver = ReceiptSavers.Items) {
        mutableStateOf(emptyList<ItemEntry>())
    }
    // Effect to populate items when loading from database (handles async loading)
    LaunchedEffect(receiptId, existingItems) {
        if (existingItems.isNotEmpty()) {
            if (existingItems != loadedItems) {
                items.clear()
                items.addAll(existingItems)
                items.add(ItemEntry(categoryId = 1)) // Add empty row for new additions
                loadedItems = existingItems
            }
        } else if (receiptId == -1 && items.isEmpty()) {
            draft?.let { d ->
                items.addAll(d.items.map { entry ->
                    val alias = entry.alias ?: knownAlias(entry.name)
                    // The draft already took the category of a known product or of its name:
                    // the alias group's category still wins, the alias text only fills "other".
                    val categoryId = alias?.let { AliasRules.groupCategoryId(it, availableProducts) }
                        ?: entry.categoryId.takeIf { it != 1 }
                        ?: alias?.let { detectedCategoryId(it) }
                        ?: entry.categoryId
                    entry.copy(alias = alias, categoryId = categoryId)
                })
            }
            items.add(ItemEntry(categoryId = 1))
        }
    }

    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showDiscardDialog by rememberSaveable { mutableStateOf(false) }
    var showScanReplaceDialog by rememberSaveable { mutableStateOf(false) }
    var showPhoto by rememberSaveable { mutableStateOf(false) }
    val receiptBitmap = remember(scanImage) { scanImage?.bitmap?.asImageBitmap() }

    val datePickerState = key(receiptId) {
        rememberDatePickerState(
            initialSelectedDateMillis = existingReceipt?.receipt?.date
                ?: draft?.dateMillis
                ?: typed?.dateMillis
                ?: System.currentTimeMillis()
        )
    }
    val selectedDate = datePickerState.selectedDateMillis?.let { Dates.full(it) } ?: ""
    val selectedDateMillis = datePickerState.selectedDateMillis

    // Ask for the store's purchase history once the user stops typing its name.
    val currentOnStoreNameChange by rememberUpdatedState(onStoreNameChange)
    LaunchedEffect(storeName) {
        delay(300)
        currentOnStoreNameChange(storeName)
    }
    // Drop it when leaving, so the next receipt doesn't briefly show this store's prices.
    DisposableEffect(Unit) {
        onDispose { currentOnStoreNameChange("") }
    }

    // Per row: which values came from the last purchase (and may be replaced or cleared).
    val autoFilled = rememberSaveable(receiptId, saver = ReceiptSavers.AutoFilledRows) { mutableStateMapOf<Int, AutoFilled>() }
    fun prefill(index: Int, entry: ItemEntry): ItemEntry {
        if (index < scannedRowCount) return entry
        val last = purchaseHistory.lastPurchase(entry.name, selectedDateMillis)
        val (filled, auto) = entry.prefilledWith(last, autoFilled[index] ?: AutoFilled())
        autoFilled[index] = auto
        return filled
    }

    // The store or the date may be set after the items: prefill again rows that are still
    // empty or were prefilled, never values the user typed.
    LaunchedEffect(purchaseHistory, selectedDateMillis) {
        for (index in items.indices) {
            val entry = items[index]
            val auto = autoFilled[index] ?: AutoFilled()
            val untouched = entry.price == 0.0 && entry.weight == null
            if (entry.name.isNotBlank() && (auto.price || auto.weight || untouched)) {
                items[index] = prefill(index, entry)
            }
        }
    }

    val initialStoreName = existingReceipt?.storeName ?: ""
    val initialNote = existingReceipt?.receipt?.note ?: ""
    val initialDate = existingReceipt?.receipt?.date

    val hasChanges = remember(
        storeName,
        note,
        tax,
        datePickerState.selectedDateMillis,
        items.toList(),
        existingReceipt,
        existingItems
    ) {
        val currentValidItems = items.filter { it.name.isNotBlank() || it.price > 0.0 || it.weight != null }
        if (isEditMode) {
            storeName != initialStoreName ||
                    note != initialNote ||
                    tax != initialTax ||
                    (initialDate != null && datePickerState.selectedDateMillis != initialDate) ||
                    currentValidItems != existingItems
        } else {
            storeName.isNotBlank() || note.isNotBlank() || currentValidItems.isNotEmpty()
        }
    }

    // What a scan would throw away: the store, date and note go along with it.
    val scanReplacesItems = items.any { it.name.isNotBlank() || it.price > 0.0 || it.weight != null }

    val handleBack = remember(hasChanges, onNavigateBack) {
        {
            if (hasChanges) {
                showDiscardDialog = true
            } else {
                onNavigateBack()
            }
        }
    }

    BackHandler(enabled = true, onBack = handleBack)

    // Enter on the keyboard goes to the next field (store → item name → price → weight → next item).
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    // Tutorial, first receipt: this screen moves it on, and its targets are marked below.
    val tutorial = LocalTutorial.current
    LaunchedEffect(Unit) {
        if (!isEditMode) {
            if (draft != null) tutorial?.onScanReviewOpened() else tutorial?.onNewReceiptOpened()
        }
    }
    // Choosing between scanning and typing: no keyboard in the way of the two bubbles.
    val tutorialStep = tutorial?.activeReceiptStep
    LaunchedEffect(tutorialStep) {
        if (tutorialStep == ReceiptStep.SCAN_OR_HAND) {
            focusManager.clearFocus()
            keyboard?.hide()
        }
    }
    // Item edit phase, shown on leaving the edited card: the keyboard goes away for it.
    val itemCardLeft = tutorial?.itemCardLeft == true
    LaunchedEffect(itemCardLeft) {
        if (itemCardLeft) {
            focusManager.clearFocus()
            keyboard?.hide()
        }
    }
    // The store field had the focus: leaving it with a store typed moves the tutorial on.
    var storeFocused by remember { mutableStateOf(false) }
    LaunchedEffect(storeName) { tutorial?.storeTyped = storeName.isNotBlank() }
    // Fields of the cards changed by hand here (row, field): each counts once for the tutorial.
    val editedFields = remember { mutableSetOf<Pair<Int, ItemField>>() }
    DisposableEffect(Unit) {
        onDispose { tutorial?.onReceiptScreenClosed() }
    }
    fun edited(index: Int, field: ItemField) {
        if (editedFields.add(index to field)) tutorial?.onItemFieldEdited(index)
    }

    // If a dialog stole the focus while the keyboard was closing, its animation gets cancelled
    // and Compose keeps the old keyboard height, so the screen opened next time looks squeezed
    // as if the keyboard were up. Asking for the current insets again on entry corrects it.
    val view = LocalView.current
    LaunchedEffect(Unit) { ViewCompat.requestApplyInsets(view) }

    // Leaves no field focused (nor keyboard open) behind when the scan takes over: a
    // review screen once came back with the save button raised as if above a keyboard.
    val startScan: (() -> Unit)? = onScan?.let { scan ->
        {
            focusManager.clearFocus()
            keyboard?.hide()
            scan(TypedHeader(storeName.trim(), selectedDateMillis, note))
        }
    }

    val aliasEntry = aliasRowIndex?.let { items.getOrNull(it) }?.takeIf { it.name.isNotBlank() }
    if (aliasEntry != null) {
        val entry = aliasEntry
        // Aliases given in this receipt (not saved yet) are suggested too.
        val unsaved = items
            .filter { !it.alias.isNullOrBlank() && !it.name.equals(entry.name, ignoreCase = true) }
            .mapIndexed { i, it -> Product(id = -1 - i, name = it.name, categoryId = it.categoryId, alias = it.alias) }
        val products = unsaved + availableProducts
        AliasDialog(
            productName = entry.name,
            currentAlias = entry.alias?.takeIf { it.isNotBlank() },
            products = products,
            onConfirm = { typed ->
                val selfId = availableProducts.firstOrNull { it.name.equals(entry.name, ignoreCase = true) }?.id
                val resolution = AliasRules.resolve(typed, products, selfId)
                val promotedName = resolution.promotedProductId?.let { id -> products.find { it.id == id }?.name }
                // Every row of the same product shares the alias (saved on the product).
                for (i in items.indices) {
                    val row = items[i]
                    if (row.name.equals(entry.name, ignoreCase = true)) {
                        // Blank (not null) so that saving removes the product's alias.
                        val alias = resolution.alias ?: ""
                        val groupProducts = products.filterNot { it.name.equals(entry.name, ignoreCase = true) }
                        items[i] = row.copy(
                            alias = alias,
                            categoryId = alias.takeIf { it.isNotBlank() }
                                ?.let { AliasRules.groupCategoryId(it, groupProducts) }
                                ?: row.categoryId.takeIf { it != 1 }
                                ?: alias.takeIf { it.isNotBlank() }?.let { detectedCategoryId(it) }
                                ?: row.categoryId
                        )
                    } else if (promotedName != null && row.alias == null && row.name.equals(promotedName, ignoreCase = true)) {
                        items[i] = row.copy(alias = promotedName)
                    }
                }
                aliasRowIndex = null
            },
            onDismiss = { aliasRowIndex = null },
        )
    }

    if (showPhoto && receiptBitmap != null) {
        ReceiptPhotoViewer(
            image = receiptBitmap,
            onDismiss = { showPhoto = false },
            onRescan = startScan?.let { scan ->
                {
                    showPhoto = false
                    if (scanReplacesItems) showScanReplaceDialog = true else scan()
                }
            },
        )
    }

    if (showScanReplaceDialog && startScan != null) {
        AlertDialog(
            onDismissRequest = { showScanReplaceDialog = false },
            title = { Text(stringResource(R.string.unsaved_changes_title)) },
            text = { Text(stringResource(R.string.scan_replace_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showScanReplaceDialog = false
                    startScan()
                }) {
                    Text(stringResource(R.string.receipt_scan))
                }
            },
            dismissButton = {
                TextButton(onClick = { showScanReplaceDialog = false }) {
                    Text(stringResource(R.string.delete_cancel))
                }
            }
        )
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text(stringResource(R.string.unsaved_changes_title)) },
            text = { Text(stringResource(R.string.unsaved_changes_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showDiscardDialog = false
                    onNavigateBack()
                }) {
                    Text(stringResource(R.string.unsaved_changes_leave))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) {
                    Text(stringResource(R.string.delete_cancel))
                }
            }
        )
    }

    Scaffold(
        // Fit the whole screen above the keyboard, so the save button rises with it and
        // never gets hidden. A ruler, unlike imePadding(), measures from where this screen
        // really ends (above the app's navigation bar), so there's no extra gap.
        modifier = Modifier.fitInside(WindowInsetsRulers.Ime.current),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (isEditMode) stringResource(R.string.edit_receipt_title)
                        else stringResource(R.string.add_receipt_title)
                    )
                },
                navigationIcon = {
                    IconButton(onClick = handleBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.add_receipt_back)
                        )
                    }
                },
                actions = {
                    if (onOpenLab != null) {
                        IconButton(onClick = {
                            focusManager.clearFocus()
                            onOpenLab()
                        }) {
                            Icon(
                                imageVector = Icons.Filled.Science,
                                contentDescription = stringResource(R.string.ocr_debug_open)
                            )
                        }
                    }
                    if (receiptBitmap != null) {
                        // A thumbnail of the receipt's top: the same image the crops use,
                        // drawn small, so it costs no extra memory.
                        IconButton(
                            onClick = { showPhoto = true },
                            modifier = Modifier.tutorialTarget(TutorialTarget.PHOTO_BUTTON),
                        ) {
                            Image(
                                bitmap = receiptBitmap,
                                contentDescription = stringResource(R.string.scan_photo_show),
                                contentScale = ContentScale.Crop,
                                alignment = Alignment.TopCenter,
                                filterQuality = FilterQuality.High,
                                modifier = Modifier
                                    .size(width = 30.dp, height = 36.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp))
                            )
                        }
                    } else if (onScan != null) {
                        IconButton(
                            onClick = { if (scanReplacesItems) showScanReplaceDialog = true else startScan?.invoke() },
                            modifier = Modifier.tutorialTarget(TutorialTarget.SCAN_BUTTON),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DocumentScanner,
                                contentDescription = stringResource(R.string.receipt_scan)
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Button(
                    onClick = {
                        onSave(
                            storeName,
                            datePickerState.selectedDateMillis ?: System.currentTimeMillis(),
                            note.ifBlank { null },
                            // Rows set to 0 are left out (see ItemRow).
                            items.filter { it.name.isNotBlank() && it.quantity > 0 },
                            tax,
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.add_receipt_save))
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(vertical = 16.dp)
        ) {
            if (draft != null) {
                item {
                    ScanReviewBanner(
                        draft = draft,
                        currentItemsTotal = items.sumOf { it.price * it.quantity } + tax,
                    )
                }
            }
            item {
                var storeExpanded by remember { mutableStateOf(false) }
                val region = rememberSuggestionRegion(availableStores, knownStores)
                val filteredStoreSuggestions = remember(storeName, availableStores, knownStores, region) {
                    StoreSuggestions.filter(storeName, availableStores.map { it.name }, knownStores, region)
                }

                ExposedDropdownMenuBox(
                    expanded = storeExpanded && filteredStoreSuggestions.isNotEmpty(),
                    onExpandedChange = { storeExpanded = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .tutorialTarget(TutorialTarget.STORE_FIELD)
                ) {
                    OutlinedTextField(
                        value = storeName,
                        onValueChange = {
                            storeName = it
                            storeExpanded = true
                        },
                        label = { Text(stringResource(R.string.add_receipt_store)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable, enabled = true)
                            .onFocusChanged { state ->
                                if (storeFocused && !state.isFocused && storeName.isNotBlank()) {
                                    tutorial?.onStoreEntered()
                                }
                                storeFocused = state.isFocused
                            },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = {
                            storeExpanded = false
                            focusManager.moveFocus(FocusDirection.Next)
                        })
                    )
                    if (filteredStoreSuggestions.isNotEmpty()) {
                        ExposedDropdownMenu(
                            expanded = storeExpanded,
                            onDismissRequest = { storeExpanded = false }
                        ) {
                            filteredStoreSuggestions.forEach { suggestion ->
                                DropdownMenuItem(
                                    text = { Text(suggestion) },
                                    onClick = {
                                        storeName = suggestion
                                        storeExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
            item {
                OutlinedTextField(
                    value = selectedDate,
                    onValueChange = {},
                    label = { Text(stringResource(R.string.add_receipt_date)) },
                    // Picked with the dialog: skipped when moving to the next field.
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusProperties { canFocus = false }
                        .tutorialTarget(TutorialTarget.DATE_FIELD),
                    readOnly = true,
                    trailingIcon = {
                        IconButton(onClick = { showDatePicker = true }) {
                            Icon(
                                Icons.Filled.DateRange,
                                contentDescription = stringResource(R.string.add_receipt_select_date)
                            )
                        }
                    }
                )
                if (showDatePicker) {
                    DatePickerDialog(
                        onDismissRequest = { showDatePicker = false },
                        confirmButton = {
                            TextButton(onClick = { showDatePicker = false }) {
                                Text(stringResource(R.string.add_receipt_ok))
                            }
                        }
                    ) {
                        DatePicker(state = datePickerState)
                    }
                }
            }
            // Tester tools, scan review only: near the top, so it is seen before saving.
            if (onShareScan != null) {
                item {
                    // Filled with the item cards' colour, so it stands out from the fields.
                    FilledTonalButton(
                        onClick = {
                            tutorial?.onScanShared()
                            onShareScan()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .tutorialTarget(TutorialTarget.SHARE_BUTTON),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    ) {
                        Icon(Icons.Filled.Science, contentDescription = null)
                        Text(stringResource(R.string.ocr_share), modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
            item {
                Text(
                    text = stringResource(R.string.add_receipt_items),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            itemsIndexed(items) { index, item ->
                // Rows read from the photo come first, in the draft's order.
                val lineCrops = remember(scanImage, draft, index) {
                    if (scanImage == null || index >= scannedRowCount) emptyList()
                    else draft?.itemRows?.getOrNull(index)?.let(scanImage::crops).orEmpty()
                }
                // What the scan corrected, shown while the field keeps the corrected value:
                // once the user edits it, it is theirs.
                val scanned = draft?.items?.getOrNull(index)?.takeIf { index < scannedRowCount }
                val correction = draft?.itemCorrections?.getOrNull(index)?.takeIf { scanned != null }
                ItemRow(
                    item = item,
                    // Every card is known to the tutorial from the start (it points at the
                    // first one, and later at whichever was edited).
                    modifier = Modifier
                        .then(if (index == 0) Modifier.tutorialTarget(TutorialTarget.FIRST_ITEM) else Modifier)
                        .tutorialTarget(ItemCardTarget(index))
                        // Done with this card (focus moved to another one, or none).
                        .onFocusChanged { if (!it.hasFocus) tutorial?.onItemCardLeft(index) },
                    sizeModifier = Modifier.tutorialTarget(ItemSizeTarget(index)),
                    receiptLines = if (receiptBitmap != null && lineCrops.isNotEmpty()) {
                        { ReceiptLines(receiptBitmap, lineCrops) }
                    } else null,
                    readName = correction?.readName?.takeIf { item.name == scanned?.name },
                    readPrice = correction?.readPriceCents
                        ?.takeIf { item.price == scanned?.price }
                        ?.let { Money.format(it / 100.0, currency) },
                    categories = categories,
                    availableProducts = availableProducts,
                    onNameChange = { name ->
                        edited(index, ItemField.NAME)
                        // Category from the alias group, else detected from the name or the alias
                        val alias = knownAlias(name)
                        val categoryId = categoryFor(name, alias, items[index].categoryId)
                        val updated = prefill(
                            index,
                            items[index].copy(name = name, categoryId = categoryId, alias = alias)
                        )
                        items[index] = updated
                        // Add new empty row if user started typing in the last one
                        if (index == items.lastIndex && updated.name.isNotBlank()) {
                            items.add(ItemEntry(categoryId = 1))
                        }
                    },
                    onProductSelect = { selectedProduct ->
                        edited(index, ItemField.NAME)
                        val updated = prefill(
                            index,
                            items[index].copy(
                                name = selectedProduct.name,
                                categoryId = selectedProduct.alias
                                    ?.let { AliasRules.groupCategoryId(it, availableProducts) }
                                    ?: selectedProduct.categoryId.takeIf { it != 1 }
                                    ?: categoryFor(selectedProduct.name, selectedProduct.alias, selectedProduct.categoryId),
                                alias = selectedProduct.alias
                            )
                        )
                        items[index] = updated
                        if (index == items.lastIndex && updated.name.isNotBlank()) {
                            items.add(ItemEntry(categoryId = 1))
                        }
                    },
                    onPriceChange = { price ->
                        edited(index, ItemField.PRICE)
                        autoFilled[index] = (autoFilled[index] ?: AutoFilled()).copy(price = false)
                        val updated = items[index].copy(price = price)
                        items[index] = updated
                        if (index == items.lastIndex && updated.price != 0.0) {
                            items.add(ItemEntry(categoryId = 1))
                        }
                    },
                    onWeightChange = { weight ->
                        edited(index, ItemField.SIZE)
                        tutorial?.onSizeExplained()
                        autoFilled[index] = (autoFilled[index] ?: AutoFilled()).copy(weight = false)
                        val updated = items[index].copy(weight = weight)
                        items[index] = updated
                        if (index == items.lastIndex && updated.weight != null) {
                            items.add(ItemEntry(categoryId = 1))
                        }
                    },
                    onQuantityChange = { quantity ->
                        val updated = items[index].copy(quantity = quantity)
                        items[index] = updated
                        if (index == items.lastIndex && updated.quantity > 1) {
                            items.add(ItemEntry(categoryId = 1))
                        }
                    },
                    onCategoryChange = { catId ->
                        edited(index, ItemField.CATEGORY)
                        // The category of a product with alias is the alias's: the whole
                        // group changes, here and (when saved) everywhere.
                        val alias = items[index].alias?.takeIf { it.isNotBlank() }
                        for (i in items.indices) {
                            val row = items[i]
                            if (i == index || (alias != null && row.alias.equals(alias, ignoreCase = true))) {
                                items[i] = row.copy(categoryId = catId)
                            }
                        }
                    },
                    onEditAlias = {
                        if (items[index].name.isNotBlank()) {
                            tutorial?.onAliasExplained()
                            aliasRowIndex = index
                        }
                    }
                )
            }
            if (showTax) {
                item {
                    TaxField(
                        taxInput = taxInput,
                        onTaxInputChange = {
                            taxInput = it
                            taxTyped = true
                        },
                        total = items.sumOf { it.price * it.quantity } + tax,
                        currency = currency,
                        // Rates applied to the items, when the field says something else.
                        expectedTax = computedTax?.takeIf { taxTyped && kotlin.math.abs(it - tax) >= 0.005 },
                    )
                }
            }
            item {
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(stringResource(R.string.add_receipt_note)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
            }
        }
    }
}

/**
 * Tax added on top of the items (US sales tax), as printed on the receipt, and the
 * resulting amount paid. [expectedTax] is what the rates in the settings give, shown
 * under the field when it differs.
 */
@Composable
private fun TaxField(
    taxInput: String,
    onTaxInputChange: (String) -> Unit,
    total: Double,
    currency: String,
    expectedTax: Double? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        OutlinedTextField(
            value = taxInput,
            onValueChange = { newValue ->
                if (newValue.isEmpty() || newValue.matches(Regex("""^\d*[.,]?\d*$"""))) {
                    onTaxInputChange(newValue)
                }
            },
            label = { Text(stringResource(R.string.add_receipt_tax)) },
            supportingText = expectedTax?.let {
                { Text(stringResource(R.string.add_receipt_tax_expected, Money.format(it, currency))) }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
            modifier = Modifier.weight(1f),
        )
        Text(
            stringResource(R.string.add_receipt_total_with_tax, Money.format(total, currency)),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * Shown when the receipt comes from a photo: asks the user to review it and compares,
 * live, the total printed on the receipt with the sum of the items being edited.
 */
@Composable
private fun ScanReviewBanner(draft: ReceiptDraft, currentItemsTotal: Double) {
    val locale = java.util.Locale.getDefault()
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.scan_review_notice),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            draft.receiptTotal?.let { receiptTotal ->
                Text(
                    stringResource(
                        R.string.scan_totals,
                        String.format(locale, "%.2f", receiptTotal),
                        String.format(locale, "%.2f", currentItemsTotal),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                // Compare in cents to avoid floating point noise.
                if (Math.round(receiptTotal * 100) != Math.round(currentItemsTotal * 100)) {
                    Text(
                        stringResource(R.string.scan_totals_mismatch),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

/** A value changed by the scan, as it was read: "Read: SOVADRINK". */
@Composable
private fun CorrectionNote(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.tertiary,
        modifier = modifier,
    )
}

/**
 * Individual row for a product entry.
 * Includes category selector, product name with autocomplete, price input, and quantity counter.
 *
 * A named row can go down to quantity 0: it stays on screen, dimmed and struck through,
 * out of the total, and is not saved. For lines the scan took for products by mistake,
 * undone with "+".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemRow(
    item: ItemEntry,
    categories: List<Category>,
    availableProducts: List<Product> = emptyList(),
    onNameChange: (String) -> Unit,
    onProductSelect: ((Product) -> Unit)? = null,
    onPriceChange: (Double) -> Unit,
    onWeightChange: (Double?) -> Unit,
    onQuantityChange: (Int) -> Unit,
    onCategoryChange: (Int) -> Unit,
    /** Long press on the card, or tap on the alias: add or change the product's alias. */
    onEditAlias: () -> Unit = {},
    /** The receipt lines this row was read from, shown at the top of the card. */
    receiptLines: (@Composable () -> Unit)? = null,
    /** Name as read on the receipt, when the scan replaced it with a known product's. */
    readName: String? = null,
    /** Price as read on the receipt, when the scan corrected it so the total adds up. */
    readPrice: String? = null,
    modifier: Modifier = Modifier,
    /** For the weight (or volume) field. */
    sizeModifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val currentOnEditAlias by rememberUpdatedState(onEditAlias)
    var showCategoryDialog by remember { mutableStateOf(false) }
    val currentCategory = categories.byIdOrOther(item.categoryId)
    val disabled = item.quantity == 0
    // A row without a name is not saved anyway (and the last one adds new rows).
    val minQuantity = if (item.name.isNotBlank()) 0 else 1

    // Local state for price text to handle intermediate states like dots or commas.
    // Reformat only when the price changes from outside (scan, total fix), not while typing.
    var priceInput by remember { mutableStateOf(priceText(item.price)) }
    LaunchedEffect(item.price) {
        if ((priceInput.replace(',', '.').toDoubleOrNull() ?: 0.0) != item.price) {
            priceInput = priceText(item.price)
        }
    }
    var weightInput by remember(item.weight) {
        mutableStateOf(
            item.weight?.let {
                if (it % 1.0 == 0.0) it.toLong().toString() else it.toString()
            } ?: ""
        )
    }

    val isBeverage = currentCategory?.label == "beverages" || currentCategory?.label == "alcohol"
    val weightOrVolumeLabel = if (isBeverage) {
        stringResource(R.string.add_receipt_volume)
    } else {
        stringResource(R.string.add_receipt_weight)
    }

    if (showCategoryDialog) {
        CategoryPickerDialog(
            categories = categories,
            onSelect = {
                onCategoryChange(it)
                showCategoryDialog = false
            },
            onDismiss = { showCategoryDialog = false },
        )
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (disabled) 0.5f else 1f)
            .pointerInput(Unit) {
                detectTapGestures(onLongPress = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    currentOnEditAlias()
                })
            },
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            receiptLines?.invoke()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Category button: triggers manual override dialog
                IconButton(onClick = { showCategoryDialog = true }) {
                    Icon(
                        imageVector = currentCategory?.icon() ?: CategoryIcons.getIcon("Help"),
                        contentDescription = currentCategory?.displayName() ?: stringResource(R.string.category_label),
                        tint = currentCategory?.displayColor() ?: MaterialTheme.colorScheme.primary
                    )
                }
                
                var productExpanded by remember { mutableStateOf(false) }
                val filteredProducts = remember(item.name, availableProducts) {
                    if (item.name.isBlank()) {
                        emptyList()
                    } else {
                        availableProducts
                            .distinctBy { it.name.lowercase() }
                            .filter {
                                it.name.contains(item.name, ignoreCase = true) &&
                                        !it.name.equals(item.name, ignoreCase = true)
                            }
                            .take(5)
                    }
                }

                // With an alias the field shows it (the name used in the statistics); the
                // name read on the receipt goes small below. Typing changes the product.
                val alias = item.alias?.takeIf { it.isNotBlank() }
                ExposedDropdownMenuBox(
                    expanded = productExpanded && filteredProducts.isNotEmpty(),
                    onExpandedChange = { productExpanded = it },
                    modifier = Modifier.weight(1f)
                ) {
                    OutlinedTextField(
                        value = alias ?: item.name,
                        onValueChange = {
                            onNameChange(it)
                            productExpanded = true
                        },
                        label = {
                            Text(stringResource(if (alias != null) R.string.alias_field else R.string.add_receipt_item_name))
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable, enabled = true),
                        textStyle = if (disabled) {
                            LocalTextStyle.current.copy(textDecoration = TextDecoration.LineThrough)
                        } else {
                            LocalTextStyle.current
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = {
                            productExpanded = false
                            focusManager.moveFocus(FocusDirection.Next)
                        })
                    )
                    if (filteredProducts.isNotEmpty()) {
                        ExposedDropdownMenu(
                            expanded = productExpanded,
                            onDismissRequest = { productExpanded = false }
                        ) {
                            filteredProducts.forEach { product ->
                                DropdownMenuItem(
                                    text = { Text(product.name) },
                                    onClick = {
                                        onProductSelect?.invoke(product) ?: onNameChange(product.name)
                                        productExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Original name (as on the receipt) when the field shows the alias.
            if (!item.alias.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .padding(start = 56.dp)
                        .clickable(onClickLabel = stringResource(R.string.alias_edit), onClick = onEditAlias),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ReceiptLong,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (readName != null) {
                CorrectionNote(
                    stringResource(R.string.scan_read_name, readName),
                    modifier = Modifier.padding(start = 56.dp)
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = priceInput,
                    onValueChange = { newValue ->
                        // Allow digits and a single optional decimal separator
                        if (newValue.isEmpty() || newValue.matches(Regex("""^\d*[.,]?\d*$"""))) {
                            priceInput = newValue
                            val parsedPrice = newValue.replace(',', '.').toDoubleOrNull() ?: 0.0
                            onPriceChange(parsedPrice)
                        }
                    },
                    label = { Text(stringResource(R.string.add_receipt_price)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                    modifier = Modifier.weight(1f)
                )

                OutlinedTextField(
                    value = weightInput,
                    onValueChange = { newValue ->
                        if (newValue.isEmpty() || newValue.matches(Regex("""^\d*[.,]?\d*$"""))) {
                            weightInput = newValue
                            val parsedWeight = newValue.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }
                            onWeightChange(parsedWeight)
                        }
                    },
                    label = { Text(weightOrVolumeLabel) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                    modifier = sizeModifier.weight(1f)
                )
                
                // Quantity Counter (+ / - buttons)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 8.dp)
                ) {
                    IconButton(
                        onClick = { if (item.quantity > minQuantity) onQuantityChange(item.quantity - 1) },
                        enabled = item.quantity > minQuantity,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Default.Remove, contentDescription = "Decrease")
                    }
                    
                    Text(
                        text = item.quantity.toString(),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    
                    IconButton(
                        onClick = { onQuantityChange(item.quantity + 1) },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Increase")
                    }
                }
            }

            if (readPrice != null) {
                CorrectionNote(stringResource(R.string.scan_read_price, readPrice))
            }
        }
    }
}

/**
 * What was typed above the items of a new receipt when a scan was started from it. It
 * survives the trip through the camera: a store the scan doesn't recognise (always the case
 * for the first receipt of a store) keeps the typed one, which then learns its VAT number.
 */
data class TypedHeader(val storeName: String, val dateMillis: Long?, val note: String)

/** The fields of an item card the user can change (for the tutorial's item edit phase). */
private enum class ItemField { NAME, PRICE, SIZE, CATEGORY }

/**
 * Price for the edit field: two decimals (5.70, not 5.7). A unit price kept with more
 * (6.722 = 33.61 / 5 from a scan) shows rounded up to the cent, 6.73; it stays exact
 * underneath until the user types another one.
 */
private fun priceText(price: Double): String {
    if (price == 0.0) return ""
    return Money.roundUpToCents(price).toBigDecimal().setScale(2, java.math.RoundingMode.HALF_UP).toPlainString()
}
