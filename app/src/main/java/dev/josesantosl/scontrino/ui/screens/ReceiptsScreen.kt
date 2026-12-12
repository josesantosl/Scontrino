package dev.josesantosl.scontrino.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.josesantosl.scontrino.BuildConfig
import dev.josesantosl.scontrino.R
import dev.josesantosl.scontrino.data.model.ReceiptWithStoreName
import dev.josesantosl.scontrino.ocr.OcrShareFiles
import dev.josesantosl.scontrino.ocr.draft.ReceiptDraft
import dev.josesantosl.scontrino.ui.components.Money
import dev.josesantosl.scontrino.ui.components.Dates
import dev.josesantosl.scontrino.ui.tutorial.LocalTutorial
import dev.josesantosl.scontrino.ui.tutorial.TutorialPhase
import dev.josesantosl.scontrino.ui.tutorial.TutorialTarget
import dev.josesantosl.scontrino.ui.tutorial.tutorialTarget
import dev.josesantosl.scontrino.ui.viewmodel.ReceiptViewModel
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

@Composable
fun ReceiptsScreen(viewModel: ReceiptViewModel) {
    // Saveable: a receipt being typed is still open when coming back from another tab.
    var showAddReceipt by rememberSaveable { mutableStateOf(false) }
    var editingReceipt by rememberSaveable(stateSaver = ReceiptSavers.EditingReceipt) {
        mutableStateOf<ReceiptWithStoreName?>(null)
    }
    var receiptToDelete by remember { mutableStateOf<ReceiptWithStoreName?>(null) }
    // Long press on a receipt: its store's colour, and the way to delete the receipt.
    var storeColorReceipt by remember { mutableStateOf<ReceiptWithStoreName?>(null) }
    // Opened from the list (main button) or from the new receipt screen (top bar button);
    // leaving it goes back to where it was opened from.
    var showScan by rememberSaveable { mutableStateOf(false) }
    var scanFromAddReceipt by rememberSaveable { mutableStateOf(false) }
    // A receipt read from a photo, being reviewed in the new receipt screen.
    var scanDraft by rememberSaveable(stateSaver = ReceiptSavers.Draft) { mutableStateOf<ReceiptDraft?>(null) }
    // The photo it was read from, only while reviewing (never saved).
    val scanImage by viewModel.scanImage.collectAsState()
    // Store, date and note typed in the new receipt screen before scanning: back to it if the
    // scan is cancelled, into the review where the scan didn't find them.
    var scanTyped by rememberSaveable(stateSaver = ReceiptSavers.Typed) { mutableStateOf<TypedHeader?>(null) }
    val context = LocalContext.current
    val tutorial = LocalTutorial.current
    fun clearScanReview() {
        scanDraft = null
        viewModel.setScanImage(null)
        scanTyped = null
        // Tester tools: the image + JSON written for sharing go with the review.
        if (BuildConfig.TESTER_TOOLS) OcrShareFiles.clear(context, OcrShareFiles.SCAN)
    }
    // Saved or left: the receipt is over (scanning again isn't leaving it).
    fun closeScanReview() {
        tutorial?.onReceiptLeft()
        clearScanReview()
    }
    // The OCR lab (every knob and intermediate step), tester tools only: opened from the
    // new receipt screen, on top of it, with the reviewed scan's photo if there is one.
    var showLab by rememberSaveable { mutableStateOf(false) }
    var labPhoto by rememberSaveable { mutableStateOf<Uri?>(null) }

    val receipts by viewModel.receipts.collectAsState()
    val selectedItems by viewModel.selectedItems.collectAsState()
    val categories by viewModel.categories.collectAsState()
    val stores by viewModel.stores.collectAsState()
    val knownStores by viewModel.knownStores.collectAsState()
    val products by viewModel.products.collectAsState()
    val purchaseHistory by viewModel.purchaseHistory.collectAsState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        viewModel.loadStoresAndProducts()
    }

    // Fresh stores and products for autocomplete and for recognising scanned receipts.
    LaunchedEffect(showAddReceipt, editingReceipt, showLab, showScan) {
        if (showAddReceipt || editingReceipt != null || showLab || showScan) {
            viewModel.loadStoresAndProducts()
        }
    }

    if (showLab) {
        // A dialog, so the receipt underneath (and what was typed in it) stays as it is.
        Dialog(
            onDismissRequest = { showLab = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            OcrDebugScreen(
                onNavigateBack = { showLab = false },
                onUseReceipt = { parsed, image ->
                    // Short database read (the store's past weights), then the review screen.
                    scope.launch {
                        scanDraft = viewModel.createDraft(parsed)
                        viewModel.setScanImage(image)
                        showAddReceipt = false
                        showLab = false
                    }
                },
                scanPhoto = labPhoto,
            )
        }
    }
    val openLab: ((Uri?) -> Unit)? = if (BuildConfig.TESTER_TOOLS) { photo ->
        labPhoto = photo
        showLab = true
    } else null

    when {
        showScan -> {
            ScanReceiptScreen(
                onNavigateBack = {
                    showScan = false
                    showAddReceipt = scanFromAddReceipt
                },
                onScanned = { parsed, image ->
                    // Short database read (the store's past weights), then the review screen.
                    scope.launch {
                        scanDraft = viewModel.createDraft(parsed)
                        viewModel.setScanImage(image)
                        showScan = false
                        showAddReceipt = false
                    }
                },
                onAddManually = {
                    showScan = false
                    showAddReceipt = true
                },
            )
        }
        scanDraft != null -> {
            val draft = scanDraft!!
            // A new reading from the lab starts the review over.
            key(draft) {
                AddReceiptScreen(
                    onNavigateBack = ::closeScanReview,
                    onSave = { storeName, date, note, items, tax ->
                        viewModel.saveReceipt(storeName, date, note, items, tax, storeVatNumber = draft.storeVatNumber)
                        closeScanReview()
                    },
                    categories = categories,
                    availableStores = stores,
                knownStores = knownStores,
                    availableProducts = products,
                    draft = draft,
                    scanImage = scanImage,
                    purchaseHistory = purchaseHistory,
                    onStoreNameChange = { viewModel.loadPurchaseHistory(it, excludeReceiptId = -1) },
                    typed = scanTyped,
                    // Another photo replaces this reading.
                    onScan = { typed ->
                        clearScanReview()
                        scanTyped = typed
                        scanFromAddReceipt = true
                        showScan = true
                    },
                    onOpenLab = openLab?.let { open -> { open(scanImage?.source) } },
                    onShareScan = scanImage?.testerShare?.let { files ->
                        {
                            scope.launch {
                                try {
                                    files()?.let { OcrShareFiles.share(context, it) }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.ocr_error, e.message ?: e.javaClass.simpleName),
                                        Toast.LENGTH_LONG,
                                    ).show()
                                }
                            }
                        }
                    },
                )
            }
        }
        showAddReceipt -> {
            AddReceiptScreen(
                onNavigateBack = {
                    tutorial?.onReceiptLeft()
                    showAddReceipt = false
                    scanTyped = null
                },
                onSave = { storeName, date, note, items, tax ->
                    tutorial?.onReceiptLeft()
                    viewModel.saveReceipt(storeName, date, note, items, tax)
                    showAddReceipt = false
                    scanTyped = null
                },
                categories = categories,
                availableStores = stores,
                knownStores = knownStores,
                availableProducts = products,
                purchaseHistory = purchaseHistory,
                onStoreNameChange = { viewModel.loadPurchaseHistory(it, excludeReceiptId = -1) },
                typed = scanTyped,
                onScan = { typed ->
                    scanTyped = typed
                    showAddReceipt = false
                    scanFromAddReceipt = true
                    showScan = true
                },
                // Empty lab: pick a photo from the gallery or take one there.
                onOpenLab = openLab?.let { open -> { open(null) } },
            )
        }
        editingReceipt != null -> {
            AddReceiptScreen(
                onNavigateBack = { editingReceipt = null },
                onSave = { storeName, date, note, items, tax ->
                    viewModel.updateReceipt(editingReceipt!!.receipt, storeName, date, note, items, tax)
                    editingReceipt = null
                },
                categories = categories,
                existingReceipt = editingReceipt,
                existingItems = selectedItems,
                availableStores = stores,
                knownStores = knownStores,
                availableProducts = products,
                purchaseHistory = purchaseHistory,
                onStoreNameChange = {
                    viewModel.loadPurchaseHistory(it, excludeReceiptId = editingReceipt?.receipt?.id ?: -1)
                },
            )
        }
        else -> {
            storeColorReceipt?.let { receipt ->
                StoreColorDialog(
                    storeName = receipt.storeName,
                    storeColor = receipt.storeColor,
                    onSave = { color ->
                        viewModel.setStoreColor(receipt.receipt.storeId, color)
                        storeColorReceipt = null
                    },
                    onDelete = {
                        storeColorReceipt = null
                        receiptToDelete = receipt
                    },
                    onDismiss = { storeColorReceipt = null },
                )
            }
            // Dialog de confirmación de borrado
            receiptToDelete?.let { receipt ->
                AlertDialog(
                    onDismissRequest = { receiptToDelete = null },
                    title = { Text(stringResource(R.string.delete_receipt_title)) },
                    text = { Text(stringResource(R.string.delete_receipt_message)) },
                    confirmButton = {
                        TextButton(onClick = {
                            viewModel.deleteReceipt(receipt.receipt)
                            receiptToDelete = null
                        }) {
                            Text(stringResource(R.string.delete_confirm))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { receiptToDelete = null }) {
                            Text(stringResource(R.string.delete_cancel))
                        }
                    }
                )
            }

            Scaffold(
                floatingActionButton = {
                    Column(
                        horizontalAlignment = androidx.compose.ui.Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Manual entry (also handy as a shopping list before going out).
                        // Neutral colours: they stand out on black and on white without
                        // competing with the store colours of the cards. The manual one is a
                        // shade towards the background, so the camera stays the main action.
                        SmallFloatingActionButton(
                            onClick = {
                                scanTyped = null
                                showAddReceipt = true
                            },
                            modifier = Modifier.tutorialTarget(TutorialTarget.NEW_RECEIPT_BUTTON),
                            containerColor = lerp(
                                MaterialTheme.colorScheme.inverseSurface,
                                MaterialTheme.colorScheme.surface,
                                0.005f
                            ),
                            contentColor = MaterialTheme.colorScheme.inverseOnSurface
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.outline_edit_square_24),
                                contentDescription = stringResource(R.string.add_receipt_fab)
                            )
                        }
                        FloatingActionButton(
                            onClick = {
                                scanTyped = null
                                scanFromAddReceipt = false
                                showScan = true
                            },
                            containerColor = MaterialTheme.colorScheme.inverseSurface,
                            contentColor = MaterialTheme.colorScheme.inverseOnSurface
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PhotoCamera,
                                contentDescription = stringResource(R.string.scan_fab)
                            )
                        }
                    }
                }
            ) { innerPadding ->
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 16.dp)
                ) {
                    if (tutorial?.showShoppingTip == true) {
                        item(key = "shopping_tip") {
                            ShoppingTipCard(onDismiss = { tutorial.skip(TutorialPhase.SHOPPING_TIP) })
                        }
                    }
                    items(receipts) { receiptWithStore ->
                        ReceiptCard(
                            storeName = receiptWithStore.storeName,
                            date = receiptWithStore.receipt.date,
                            total = receiptWithStore.receipt.total,
                            currency = receiptWithStore.receipt.currency,
                            storeColor = receiptWithStore.storeColor,
                            onClick = {
                                viewModel.loadReceiptById(receiptWithStore.receipt.id)
                                editingReceipt = receiptWithStore
                            },
                            onLongClick = {
                                storeColorReceipt = receiptWithStore
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Colour of a receipt's store, for people without a loyalty card there (a card sets it too).
 * The store name is the title, so it is clear the colour is the store's, not the receipt's.
 * The trash icon deletes the receipt, after the usual confirmation.
 */
@Composable
private fun StoreColorDialog(
    storeName: String,
    storeColor: Long?,
    onSave: (Long) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by remember { mutableStateOf(storeColor) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = storeName,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.store_color_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = stringResource(R.string.delete_receipt_title),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CardColorPicker(selected = selected, onSelect = { selected = it })
            }
        },
        confirmButton = {
            Button(
                onClick = { selected?.let(onSave) },
                enabled = selected != null && selected != storeColor,
            ) {
                Text(stringResource(R.string.wallet_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.wallet_cancel))
            }
        },
    )
}

/** The developer's own tip: a receipt typed before shopping works as the shopping list. */
@Composable
private fun ShoppingTipCard(onDismiss: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 4.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Lightbulb,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(top = 12.dp)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.shopping_tip_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = stringResource(R.string.shopping_tip_text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.shopping_tip_dismiss),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ReceiptCard(
    storeName: String,
    date: Long,
    total: Double,
    currency: String = "EUR",
    storeColor: Long? = null,
    onClick: () -> Unit = {},
    onLongClick: () -> Unit = {}
) {
    val formattedDate = remember(date) { Dates.full(date) }
    
    val cardColor = if (storeColor != null) Color(storeColor) else MaterialTheme.colorScheme.surfaceVariant
    val contentColor = if (storeColor != null) onCardColor(cardColor) else MaterialTheme.colorScheme.onSurface
    val secondaryColor = if (storeColor != null) {
        onCardColor(cardColor).copy(alpha = 0.7f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        colors = CardDefaults.cardColors(
            containerColor = cardColor
        )
    ) {
        Box {
            if (storeColor != null) {
                val stripeColor = Color(
                    red = (cardColor.red * 0.7f),
                    green = (cardColor.green * 0.7f),
                    blue = (cardColor.blue * 0.7f)
                ).copy(alpha = 0.3f)
                
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(stripeColor)
                )
            }
            
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = storeName,
                    style = MaterialTheme.typography.titleMedium,
                    color = contentColor,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formattedDate,
                        style = MaterialTheme.typography.bodyMedium,
                        color = secondaryColor
                    )
                    Text(
                        text = Money.format(total, currency),
                        style = MaterialTheme.typography.bodyMedium,
                        color = contentColor,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
