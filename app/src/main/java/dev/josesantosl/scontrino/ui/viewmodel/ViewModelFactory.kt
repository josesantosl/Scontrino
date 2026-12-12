package dev.josesantosl.scontrino.ui.viewmodel

import android.content.res.Resources
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import dev.josesantosl.scontrino.data.backup.BackupManager
import dev.josesantosl.scontrino.data.catalog.StoreCatalog
import dev.josesantosl.scontrino.data.repository.CategoryRepository
import dev.josesantosl.scontrino.data.repository.ItemRepository
import dev.josesantosl.scontrino.data.repository.LoyaltyCardRepository
import dev.josesantosl.scontrino.data.repository.ProductRepository
import dev.josesantosl.scontrino.data.repository.ReceiptRepository
import dev.josesantosl.scontrino.data.repository.StoreRepository
import dev.josesantosl.scontrino.data.settings.SettingsRepository

class ViewModelFactory(
    private val receiptRepository: ReceiptRepository,
    private val storeRepository: StoreRepository,
    private val productRepository: ProductRepository,
    private val loyaltyCardRepository: LoyaltyCardRepository,
    private val itemRepository: ItemRepository,
    private val categoryRepository: CategoryRepository,
    private val settingsRepository: SettingsRepository,
    private val backupManager: BackupManager,
    private val storeCatalog: StoreCatalog,
) : ViewModelProvider.Factory {

    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        val viewModel: ViewModel = when {
            modelClass.isAssignableFrom(ReceiptViewModel::class.java) ->
                ReceiptViewModel(
                    receiptRepository, storeRepository, productRepository, itemRepository, categoryRepository,
                    currencyProvider = { settingsRepository.currency.value },
                    storeCatalog = storeCatalog::stores,
                    systemRegion = { Resources.getSystem().configuration.locales[0]?.country.orEmpty() },
                )
            modelClass.isAssignableFrom(WalletViewModel::class.java) ->
                WalletViewModel(loyaltyCardRepository, storeRepository, settingsRepository, storeCatalog::stores)
            modelClass.isAssignableFrom(StatsViewModel::class.java) ->
                StatsViewModel(receiptRepository, itemRepository, settingsRepository)
            modelClass.isAssignableFrom(PriceComparisonViewModel::class.java) ->
                PriceComparisonViewModel(itemRepository)
            modelClass.isAssignableFrom(SettingsViewModel::class.java) ->
                SettingsViewModel(settingsRepository, productRepository, receiptRepository, categoryRepository)
            modelClass.isAssignableFrom(BackupViewModel::class.java) ->
                BackupViewModel(backupManager)
            else -> throw IllegalArgumentException("Unknown ViewModel: ${modelClass.name}")
        }
        return modelClass.cast(viewModel)!!
    }
}
