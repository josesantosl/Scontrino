package dev.josesantosl.scontrino

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.josesantosl.scontrino.data.AppDatabase
import dev.josesantosl.scontrino.data.backup.BackupManager
import dev.josesantosl.scontrino.data.catalog.StoreCatalog
import dev.josesantosl.scontrino.data.repository.CategoryRepository
import dev.josesantosl.scontrino.data.repository.ItemRepository
import dev.josesantosl.scontrino.data.repository.LoyaltyCardRepository
import dev.josesantosl.scontrino.data.repository.ProductRepository
import dev.josesantosl.scontrino.data.repository.ReceiptRepository
import dev.josesantosl.scontrino.data.repository.StoreRepository
import dev.josesantosl.scontrino.data.settings.AppLocale
import dev.josesantosl.scontrino.data.settings.SettingsRepository
import dev.josesantosl.scontrino.ui.components.LocalCurrency
import dev.josesantosl.scontrino.ui.components.LocalTaxIncluded
import dev.josesantosl.scontrino.ui.components.LocalTaxRates
import dev.josesantosl.scontrino.ui.screens.ReceiptsScreen
import dev.josesantosl.scontrino.ui.screens.SettingsScreen
import dev.josesantosl.scontrino.ui.screens.StatsScreen
import dev.josesantosl.scontrino.ui.screens.WalletScreen
import dev.josesantosl.scontrino.ui.theme.ScontrinoTheme
import dev.josesantosl.scontrino.ui.tutorial.LocalTutorial
import dev.josesantosl.scontrino.ui.tutorial.TutorialController
import dev.josesantosl.scontrino.ui.tutorial.TutorialOverlay
import dev.josesantosl.scontrino.ui.tutorial.TutorialTarget
import dev.josesantosl.scontrino.ui.tutorial.tutorialTarget
import androidx.compose.ui.Modifier
import dev.josesantosl.scontrino.ui.viewmodel.ReceiptViewModel
import dev.josesantosl.scontrino.ui.viewmodel.ViewModelFactory
import dev.josesantosl.scontrino.ui.viewmodel.WalletViewModel

import dev.josesantosl.scontrino.ui.viewmodel.StatsViewModel
import dev.josesantosl.scontrino.ui.viewmodel.PriceComparisonViewModel
import dev.josesantosl.scontrino.ui.viewmodel.SettingsViewModel
import dev.josesantosl.scontrino.ui.viewmodel.BackupViewModel

private const val SPLASH_MIN_MILLIS = 500L

// Same scrims enableEdgeToEdge uses by default behind the 3-button navigation bar.
private const val NAV_BAR_LIGHT_SCRIM = 0xE6FFFFFF.toInt()
private const val NAV_BAR_DARK_SCRIM = 0x801B1B1B.toInt()

class MainActivity : ComponentActivity() {

    /** A backup file opened from another app ("Open with"), until the backups screen takes it. */
    private val openedBackup = mutableStateOf<Uri?>(null)

    private lateinit var tutorial: TutorialController

    // The language chosen in the settings, applied before any resource is read.
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onResume() {
        super.onResume()
        tutorial.onAppUsed()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Keep the logo up for at least half a second on a cold start.
        val splashShownAt = SystemClock.uptimeMillis()
        installSplashScreen().setKeepOnScreenCondition {
            SystemClock.uptimeMillis() - splashShownAt < SPLASH_MIN_MILLIS
        }
        super.onCreate(savedInstanceState)
        // Only a fresh start: a recreated activity (language change) has handled it already.
        if (savedInstanceState == null) handleIntent(intent)
        enableEdgeToEdge()
        val database = AppDatabase.getDatabase(applicationContext)
        val settingsRepository = SettingsRepository.getInstance(applicationContext)
        val factory = ViewModelFactory(
            receiptRepository = ReceiptRepository(database.receiptDao(), database.itemDao()),
            storeRepository = StoreRepository(database.storeDao()),
            productRepository = ProductRepository(database.productDao(), database.aliasDao()),
            loyaltyCardRepository = LoyaltyCardRepository(database.loyaltyCardDao()),
            itemRepository = ItemRepository(database.itemDao()),
            categoryRepository = CategoryRepository(database.categoryDao()),
            settingsRepository = settingsRepository,
            backupManager = BackupManager(applicationContext),
            storeCatalog = StoreCatalog.fromAssets(applicationContext),
        )
        // Read once: changing the setting doesn't move away from the screen on show.
        val startScreen = AppDestinations.startScreen(settingsRepository.startScreen.value)
        tutorial = TutorialController(settingsRepository)
        setContent {
            val currency by settingsRepository.currency.collectAsState()
            val taxIncluded by settingsRepository.taxIncluded.collectAsState()
            val taxRates by settingsRepository.taxRates.collectAsState()
            val darkMode by settingsRepository.darkMode.collectAsState()
            // System bar icons follow the app theme, not the system one.
            LaunchedEffect(darkMode) {
                if (darkMode) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.dark(NAV_BAR_DARK_SCRIM),
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.light(NAV_BAR_LIGHT_SCRIM, NAV_BAR_DARK_SCRIM),
                    )
                }
            }
            ScontrinoTheme(darkTheme = darkMode) {
                CompositionLocalProvider(
                    LocalCurrency provides currency,
                    LocalTaxIncluded provides taxIncluded,
                    LocalTaxRates provides taxRates,
                    LocalTutorial provides tutorial,
                ) {
                    ScontrinoApp(
                        factory = factory,
                        tutorial = tutorial,
                        startScreen = startScreen,
                        onLanguageChanged = { recreate() },
                        openedBackup = openedBackup.value,
                        onOpenedBackupHandled = { openedBackup.value = null },
                    )
                }
            }
        }
    }

    // singleTask: a file opened while the app is running arrives here.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) intent.data?.let { openedBackup.value = it }
    }
}

@Composable
fun ScontrinoApp(
    factory: ViewModelFactory,
    tutorial: TutorialController,
    startScreen: AppDestinations = AppDestinations.SCONTRINI,
    onLanguageChanged: () -> Unit = {},
    openedBackup: Uri? = null,
    onOpenedBackupHandled: () -> Unit = {},
) {
    val receiptViewModel: ReceiptViewModel = viewModel(factory = factory)
    val walletViewModel: WalletViewModel = viewModel(factory = factory)
    val statsViewModel: StatsViewModel = viewModel(factory = factory)
    val priceComparisonViewModel: PriceComparisonViewModel = viewModel(factory = factory)
    val settingsViewModel: SettingsViewModel = viewModel(factory = factory)
    val backupViewModel: BackupViewModel = viewModel(factory = factory)

    // Only the first screen: changing the setting doesn't move away from the current one, and
    // after a language change (activity recreated) the saved screen wins.
    var currentDestination by rememberSaveable { mutableStateOf(startScreen) }
    val saveableStateHolder = rememberSaveableStateHolder()
    // A backup opened from another app: read it at once (the read grant comes with the
    // intent) and show the backups screen, which asks for its password or the import.
    var backupsRequested by remember { mutableStateOf(false) }
    // First launch: an app that already has receipts (an update) skips the tutorial.
    LaunchedEffect(Unit) { tutorial.decide(settingsViewModel::hasReceipts) }
    // Going to the wallet ends the first part of the tutorial (adding a receipt).
    LaunchedEffect(currentDestination) {
        if (currentDestination == AppDestinations.WALLET) tutorial.onWalletOpened()
    }
    LaunchedEffect(openedBackup) {
        openedBackup?.let { uri ->
            backupViewModel.open(uri)
            currentDestination = AppDestinations.SETTINGS
            backupsRequested = true
            onOpenedBackupHandled()
        }
    }
    // The tutorial's coach marks go over everything, the navigation bar included.
    Box {
        NavigationSuiteScaffold(
            navigationSuiteItems = {
                AppDestinations.entries.forEach {
                    item(
                        icon = {
                            Icon(
                                imageVector = it.icon,
                                contentDescription = stringResource(it.label)
                            )
                        },
                        label = { Text(stringResource(it.label)) },
                        modifier = if (it == AppDestinations.WALLET) {
                            Modifier.tutorialTarget(TutorialTarget.WALLET_TAB)
                        } else Modifier,
                        selected = it == currentDestination,
                        onClick = {
                            when (it) {
                                AppDestinations.STATS -> statsViewModel.loadStats()
                                // Currencies or aliases may have changed in the settings.
                                AppDestinations.SCONTRINI -> receiptViewModel.loadReceipts()
                                else -> Unit
                            }
                            currentDestination = it
                        }
                    )
                }
            }
        ) {
            // Each tab keeps its saved state while another one is shown: a receipt half typed is
            // still there when coming back to the receipts tab.
            saveableStateHolder.SaveableStateProvider(currentDestination) {
                when (currentDestination) {
                    AppDestinations.SCONTRINI -> ReceiptsScreen(viewModel = receiptViewModel)
                    AppDestinations.STATS -> StatsScreen(
                        viewModel = statsViewModel,
                        priceComparisonViewModel = priceComparisonViewModel
                    )
                    AppDestinations.WALLET -> WalletScreen(viewModel = walletViewModel)
                    AppDestinations.SETTINGS -> SettingsScreen(
                        viewModel = settingsViewModel,
                        backupViewModel = backupViewModel,
                        onLanguageChanged = onLanguageChanged,
                        // The wallet loads its cards once; the receipts list reloads when shown.
                        // Imported receipts make the app not new: no tutorial any more.
                        onBackupImported = {
                            walletViewModel.loadCards()
                            tutorial.markAllSeen()
                        },
                        openBackups = backupsRequested,
                        onBackupsOpened = { backupsRequested = false },
                        onReplayTutorial = {
                            tutorial.replay()
                            currentDestination = AppDestinations.SCONTRINI
                        },
                    )
                }
            }
        }
        TutorialOverlay(tutorial)
    }
}

enum class AppDestinations(
    @param:StringRes val label: Int,
    val icon: ImageVector,
) {
    SCONTRINI(R.string.nav_receipts, Icons.AutoMirrored.Filled.ListAlt),
    STATS(R.string.nav_stats, Icons.Filled.BarChart),
    WALLET(R.string.nav_wallet, Icons.Filled.CreditCard),
    SETTINGS(R.string.nav_settings, Icons.Filled.Settings);

    companion object {
        /** The screens the app can open on (see SettingsRepository.startScreen). */
        val startScreens = listOf(SCONTRINI, STATS, WALLET)

        /** The start screen stored by [name], the receipts if none (or an unknown one). */
        fun startScreen(name: String): AppDestinations =
            startScreens.firstOrNull { it.name == name } ?: SCONTRINI
    }
}
