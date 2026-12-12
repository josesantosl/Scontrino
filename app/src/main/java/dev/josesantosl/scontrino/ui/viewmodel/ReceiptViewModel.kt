package dev.josesantosl.scontrino.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.josesantosl.scontrino.data.catalog.KnownStore
import dev.josesantosl.scontrino.data.catalog.SuggestionRegion
import dev.josesantosl.scontrino.data.model.Item
import dev.josesantosl.scontrino.data.model.Product
import dev.josesantosl.scontrino.data.model.Receipt
import dev.josesantosl.scontrino.data.model.Store
import dev.josesantosl.scontrino.data.repository.ItemRepository
import dev.josesantosl.scontrino.data.repository.ProductRepository
import dev.josesantosl.scontrino.data.repository.ReceiptRepository
import dev.josesantosl.scontrino.data.repository.StoreRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import dev.josesantosl.scontrino.data.model.Category
import dev.josesantosl.scontrino.data.model.ItemEntry
import dev.josesantosl.scontrino.data.model.ReceiptWithStoreName
import dev.josesantosl.scontrino.data.repository.CategoryRepository
import dev.josesantosl.scontrino.ocr.draft.ReceiptDraft
import dev.josesantosl.scontrino.ocr.draft.ReceiptDraftBuilder
import dev.josesantosl.scontrino.ocr.parse.ParsedReceipt
import dev.josesantosl.scontrino.ocr.ScannedReceiptImage

/**
 * ViewModel responsible for managing receipts, their items, and related store/category data.
 */
class ReceiptViewModel(
    private val receiptRepository: ReceiptRepository,
    private val storeRepository: StoreRepository,
    private val productRepository: ProductRepository,
    private val itemRepository: ItemRepository,
    private val categoryRepository: CategoryRepository,
    /** Currency chosen in the settings, given to new receipts. */
    private val currencyProvider: () -> String = { "EUR" },
    /** Bundled chains (StoreCatalog): store name suggestions and scanned tax ids. */
    private val storeCatalog: suspend () -> List<KnownStore> = { emptyList() },
    /** The system's region (ISO 3166), for the brand colour of chains named alike in two countries. */
    private val systemRegion: () -> String = { "" },
) : ViewModel() {

    private val _knownStores = MutableStateFlow<List<KnownStore>>(emptyList())
    val knownStores: StateFlow<List<KnownStore>> = _knownStores

    private val _categories = MutableStateFlow<List<Category>>(emptyList())
    val categories: StateFlow<List<Category>> = _categories

    private val _stores = MutableStateFlow<List<Store>>(emptyList())
    val stores: StateFlow<List<Store>> = _stores

    private val _products = MutableStateFlow<List<Product>>(emptyList())
    val products: StateFlow<List<Product>> = _products

    private val _receipts = MutableStateFlow<List<ReceiptWithStoreName>>(emptyList())
    val receipts: StateFlow<List<ReceiptWithStoreName>> = _receipts

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading

    private val _storeNames = MutableStateFlow<Map<Int, String>>(emptyMap())
    val storeNames: StateFlow<Map<Int, String>> = _storeNames

    private val _selectedReceipt = MutableStateFlow<ReceiptWithStoreName?>(null)
    val selectedReceipt: StateFlow<ReceiptWithStoreName?> = _selectedReceipt

    private val _selectedItems = MutableStateFlow<List<ItemEntry>>(emptyList())
    val selectedItems: StateFlow<List<ItemEntry>> = _selectedItems

    private val _purchaseHistory = MutableStateFlow(PurchaseHistory.EMPTY)
    /** Past purchases in the store of the receipt being edited, see [loadPurchaseHistory]. */
    val purchaseHistory: StateFlow<PurchaseHistory> = _purchaseHistory
    private var purchaseHistoryJob: Job? = null

    /**
     * Photo of the scan being reviewed (never saved). Kept here, not in the screen, so the
     * review finds it again after leaving the receipts tab: a bitmap can't go in saved state.
     */
    private val _scanImage = MutableStateFlow<ScannedReceiptImage?>(null)
    val scanImage: StateFlow<ScannedReceiptImage?> = _scanImage

    fun setScanImage(image: ScannedReceiptImage?) {
        _scanImage.value = image
    }

    init {
        loadReceipts()
        loadStoresAndProducts()
        viewModelScope.launch { _knownStores.value = storeCatalog() }
    }

    /**
     * Loads stores and products for autocomplete suggestions, and the categories (most used
     * first, so the order follows what has been saved since).
     */
    fun loadStoresAndProducts() {
        viewModelScope.launch {
            _stores.value = storeRepository.getAll()
            _products.value = productRepository.getAll()
            _categories.value = categoryRepository.getAll()
        }
    }

    /**
     * Fetches all receipts from the repository and sorts them chronologically (newest first).
     */
    fun loadReceipts() {
        viewModelScope.launch {
            _isLoading.value = true
            val receipts = receiptRepository.getAll()
            // Sort by date descending and ID descending to ensure consistent and correct order
            _receipts.value = receipts.sortedWith(
                compareByDescending<ReceiptWithStoreName> { it.receipt.date }
                    .thenByDescending { it.receipt.id }
            )

            // Cache store names for quick lookup in the UI
            val stores = storeRepository.getAll()
            _storeNames.value = stores.associate { it.id to it.name }

            _isLoading.value = false
        }
    }

    /**
     * Loads what was bought before in the store called [storeName], to prefill prices and
     * weights and show how they changed. [excludeReceiptId] is the receipt being edited
     * (or -1), so that it is not compared with itself.
     */
    fun loadPurchaseHistory(storeName: String, excludeReceiptId: Int) {
        val trimmedStoreName = storeName.trim()
        // Only the latest store name matters: drop a lookup still running for an older one.
        purchaseHistoryJob?.cancel()
        purchaseHistoryJob = viewModelScope.launch {
            _purchaseHistory.value = if (trimmedStoreName.isEmpty()) {
                PurchaseHistory.EMPTY
            } else {
                PurchaseHistory(itemRepository.getPurchasesInStore(trimmedStoreName, excludeReceiptId))
            }
        }
    }

    /**
     * Builds the prefilled data for the new receipt screen from a receipt read by
     * OCR, using the stores, products and categories already loaded. If the store is
     * recognised, its earlier purchases tell which price was misread where several could
     * be, and give the weights of items bought there at the same price.
     */
    suspend fun createDraft(parsed: ParsedReceipt): ReceiptDraft {
        val knownStores = storeCatalog()
        fun build(receipt: ParsedReceipt) = ReceiptDraftBuilder.build(
            receipt, _stores.value, _products.value, _categories.value, knownStores = knownStores,
        )
        val draft = build(parsed)
        if (draft.storeName.isBlank()) return draft
        val history = PurchaseHistory(itemRepository.getPurchasesInStore(draft.storeName, excludeReceiptId = -1))
        val checked = ReceiptDraftBuilder.withHistoryPrices(parsed, _products.value, history)
        return ReceiptDraftBuilder.withKnownWeights(if (checked === parsed) draft else build(checked), history)
    }

    /**
     * Saves a new receipt with its associated items.
     * Automatically matches or creates the store and products.
     *
     * @param storeName Name of the store (will be trimmed and matched case-insensitively).
     * @param date Timestamp of the receipt.
     * @param note Optional text note.
     * @param items List of items to be saved.
     * @param tax Tax added on top of the items (US sales tax), 0 if prices include it.
     * @param storeVatNumber VAT number read from a scanned receipt; remembered on the
     * store (if it has none yet) to recognise it on future scans.
     */
    fun saveReceipt(
        storeName: String,
        date: Long,
        note: String?,
        items: List<ItemEntry>,
        tax: Double = 0.0,
        storeVatNumber: String? = null,
    ) {
        viewModelScope.launch {
            // 1. Get or create store
            val store = storeFor(storeName)
            if (storeVatNumber != null && store.vatNumber == null) {
                storeRepository.update(store.copy(vatNumber = storeVatNumber))
            }

            // 2. Calculate total based on unit prices and quantities, plus the tax
            val total = receiptTotal(items, tax)

            // 3. Create receipt entity
            val receipt = Receipt(
                date = date,
                total = total,
                tax = tax,
                storeId = store.id,
                note = note?.ifBlank { null },
                currency = currencyProvider(),
            )

            // 4. Resolve products and build item entities
            val roomItems = toRoomItems(items, receiptId = 0) // Assigned in the repository level

            // 5. Atomic insertion
            receiptRepository.insert(receipt, roomItems)

            // 6. Refresh UI
            loadReceipts()
            loadStoresAndProducts()
        }
    }

    /**
     * The store called [name] (any case; one with a loyalty card wins), or a new one. A new
     * store of a bundled chain gets its brand colour, so nobody needs a card just for that.
     */
    private suspend fun storeFor(name: String): Store {
        val trimmed = name.trim()
        storeRepository.search(trimmed).firstOrNull { it.name.equals(trimmed, ignoreCase = true) }
            ?.let { return it }
        val catalog = storeCatalog()
        val color = catalog.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }?.let { chain ->
            if (chain.countryColors.isEmpty()) chain.color
            else chain.colorIn(SuggestionRegion.of(storeRepository.getAll(), catalog, systemRegion(), currencyProvider()))
        }
        val store = Store(name = trimmed, color = color)
        return store.copy(id = storeRepository.insert(store).toInt())
    }

    /** Colour of the store [storeId], on all its receipts and on its loyalty cards. */
    fun setStoreColor(storeId: Int, color: Long) {
        viewModelScope.launch {
            storeRepository.setColor(storeId, color)
            loadReceipts()
            loadStoresAndProducts()
        }
    }

    /** What was paid: the items at their unit prices and quantities, plus the tax. */
    private fun receiptTotal(items: List<ItemEntry>, tax: Double): Double =
        items.sumOf { it.price * it.quantity } + tax

    /**
     * Finds or creates the product of every named entry, saving the alias and category
     * given to it in the receipt screen (a category change on a product with alias moves
     * the whole group), and builds the items of receipt [receiptId].
     */
    private suspend fun toRoomItems(items: List<ItemEntry>, receiptId: Int): List<Item> =
        items
            // Rows set to 0 were taken for products by mistake: no item, and no product.
            .filter { it.name.isNotBlank() && it.quantity > 0 }
            .map { entry ->
                // A null alias means "not touched here": never wipe an alias set elsewhere.
                val product = productRepository.getOrCreate(entry.name, entry.categoryId, entry.alias)
                Item(
                    productId = product.id,
                    price = entry.price,
                    quantity = entry.quantity,
                    receiptId = receiptId,
                    weight = entry.weight
                )
            }

    /**
     * Loads a specific receipt and its items into the "selected" states for editing.
     */
    fun loadReceiptById(id: Int) {
        viewModelScope.launch {
            _selectedItems.value = emptyList() // Clear state to avoid visual glitches
            _selectedReceipt.value = receiptRepository.getById(id)
            _selectedItems.value = itemRepository.getItemEntriesByReceipt(id)
        }
    }

    /**
     * Deletes a receipt from the database and refreshes the list.
     */
    fun deleteReceipt(receipt: Receipt) {
        viewModelScope.launch {
            receiptRepository.delete(receipt)
            loadReceipts()
        }
    }

    /**
     * Updates an existing receipt and replaces its items.
     */
    fun updateReceipt(
        receipt: Receipt,
        storeName: String,
        date: Long,
        note: String?,
        items: List<ItemEntry>,
        tax: Double = 0.0,
    ) {
        viewModelScope.launch {
            val store = storeFor(storeName)

            val updatedReceipt = receipt.copy(
                date = date,
                total = receiptTotal(items, tax),
                tax = tax,
                storeId = store.id,
                note = note?.ifBlank { null }
            )
            receiptRepository.update(updatedReceipt)

            // Delete old items and insert new ones to handle removals/additions simply
            itemRepository.deleteByReceipt(receipt.id)
            itemRepository.insertAll(toRoomItems(items, receipt.id))

            loadReceipts()
            loadStoresAndProducts()
        }
    }
}
