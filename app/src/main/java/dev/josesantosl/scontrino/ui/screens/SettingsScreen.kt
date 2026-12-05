package dev.josesantosl.scontrino.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material.icons.filled.Contactless
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.josesantosl.scontrino.AppDestinations
import dev.josesantosl.scontrino.R
import dev.josesantosl.scontrino.data.settings.AppIcon
import dev.josesantosl.scontrino.data.settings.AppLocale
import dev.josesantosl.scontrino.data.settings.TaxRates
import dev.josesantosl.scontrino.ocr.OcrLanguage
import dev.josesantosl.scontrino.ocr.ReceiptScanner
import dev.josesantosl.scontrino.ui.components.Money
import dev.josesantosl.scontrino.ui.components.PaymentAppDialog
import dev.josesantosl.scontrino.ui.components.PaymentApps
import dev.josesantosl.scontrino.ui.components.ReceiptLanguagesDialog
import dev.josesantosl.scontrino.ui.components.displayName
import dev.josesantosl.scontrino.ui.viewmodel.BackupViewModel
import dev.josesantosl.scontrino.ui.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch

/**
 * App settings: language, currency, taxes, receipt languages, theme, the product aliases screen,
 * backups and the open source licenses.
 * [onLanguageChanged] must recreate the activity so that the new language is applied.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    backupViewModel: BackupViewModel,
    onLanguageChanged: () -> Unit,
    onBackupImported: () -> Unit,
    openBackups: Boolean = false,
    onBackupsOpened: () -> Unit = {},
    /** Shows the tutorial tips again; null hides the option (previews). */
    onReplayTutorial: (() -> Unit)? = null,
) {
    var showAliases by rememberSaveable { mutableStateOf(false) }
    var showLicenses by rememberSaveable { mutableStateOf(false) }
    var showBackups by rememberSaveable { mutableStateOf(false) }
    var showTaxes by rememberSaveable { mutableStateOf(false) }
    // A backup file opened from another app: straight to the backups screen.
    LaunchedEffect(openBackups) {
        if (openBackups) {
            showAliases = false
            showLicenses = false
            showTaxes = false
            showBackups = true
            onBackupsOpened()
        }
    }
    if (showAliases) {
        AliasesScreen(viewModel = viewModel, onNavigateBack = { showAliases = false })
        return
    }
    if (showLicenses) {
        LicensesScreen(onNavigateBack = { showLicenses = false })
        return
    }
    if (showTaxes) {
        TaxesScreen(viewModel = viewModel, onNavigateBack = { showTaxes = false })
        return
    }
    if (showBackups) {
        BackupScreen(
            viewModel = backupViewModel,
            onImported = onBackupImported,
            onNavigateBack = { showBackups = false },
        )
        return
    }

    val language by viewModel.language.collectAsState()
    val currency by viewModel.currency.collectAsState()
    val taxIncluded by viewModel.taxIncluded.collectAsState()
    val taxRates by viewModel.taxRates.collectAsState()
    val darkMode by viewModel.darkMode.collectAsState()
    val startScreenName by viewModel.startScreen.collectAsState()
    val startScreen = AppDestinations.startScreen(startScreenName)
    var showStartScreenDialog by remember { mutableStateOf(false) }
    val receiptLanguageCodes by viewModel.receiptLanguages.collectAsState()
    // What the scanner will use: the chosen languages, or its guess while none is chosen.
    val receiptLanguages = remember(receiptLanguageCodes) {
        OcrLanguage.fromCodes(receiptLanguageCodes, ReceiptScanner::defaultLanguages)
    }
    var showReceiptLanguagesDialog by remember { mutableStateOf(false) }
    val appContext = LocalContext.current.applicationContext
    val paymentPackage by viewModel.paymentApp.collectAsState()
    val paymentAppLabel = remember(paymentPackage) { PaymentApps.load(appContext, paymentPackage)?.label }
    var showPaymentAppDialog by remember { mutableStateOf(false) }
    // After a theme change, whether to offer the launcher icon that matches it (true = light icon).
    var offerLightIcon by remember { mutableStateOf<Boolean?>(null) }
    val scope = rememberCoroutineScope()

    var showLanguageDialog by remember { mutableStateOf(false) }
    var showCurrencyDialog by remember { mutableStateOf(false) }
    // Currency picked while receipts exist: asks whether they change too.
    var pendingCurrency by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title), fontWeight = FontWeight.Bold) }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
            ) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_language)) },
                    supportingContent = {
                        Text(
                            if (language.isEmpty()) stringResource(R.string.settings_language_system)
                            else AppLocale.displayName(language)
                        )
                    },
                    leadingContent = { Icon(Icons.Filled.Language, contentDescription = null) },
                    modifier = Modifier.clickable { showLanguageDialog = true }
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_currency)) },
                    supportingContent = { Text(Money.displayName(currency)) },
                    leadingContent = { Icon(Icons.Filled.Payments, contentDescription = null) },
                    modifier = Modifier.clickable { showCurrencyDialog = true }
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.taxes_title)) },
                    supportingContent = { Text(taxSummary(taxIncluded, taxRates)) },
                    leadingContent = { Icon(Icons.Filled.Percent, contentDescription = null) },
                    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    modifier = Modifier.clickable { showTaxes = true }
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_receipt_languages)) },
                    supportingContent = { Text(receiptLanguages.joinToString(", ") { it.displayName() }) },
                    leadingContent = { Icon(Icons.Filled.DocumentScanner, contentDescription = null) },
                    modifier = Modifier.clickable { showReceiptLanguagesDialog = true }
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_start_screen)) },
                    supportingContent = {
                        Text(stringResource(startScreen.label))
                    },
                    leadingContent = { Icon(Icons.Outlined.Home, contentDescription = null) },
                    modifier = Modifier.clickable { showStartScreenDialog = true }
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_dark_mode)) },
                    supportingContent = {
                        Text(
                            stringResource(R.string.settings_dark_mode_subtitle),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    },
                    leadingContent = { Icon(Icons.Filled.DarkMode, contentDescription = null) },
                    trailingContent = { Checkbox(checked = darkMode, onCheckedChange = null) },
                    modifier = Modifier.toggleable(
                        value = darkMode,
                        role = Role.Checkbox,
                        onValueChange = { dark ->
                            viewModel.setDarkMode(dark)
                            // Light icon with the dark theme, or the other way round.
                            if (AppIcon.isLight(appContext) == dark) offerLightIcon = !dark
                        },
                    )
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_payment_app)) },
                    supportingContent = {
                        Text(paymentAppLabel ?: stringResource(R.string.settings_payment_app_subtitle))
                    },
                    leadingContent = { Icon(Icons.Filled.Contactless, contentDescription = null) },
                    modifier = Modifier.clickable { showPaymentAppDialog = true }
                )
                HorizontalDivider()
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_aliases)) },
                    supportingContent = { Text(stringResource(R.string.settings_aliases_subtitle)) },
                    leadingContent = { Icon(Icons.AutoMirrored.Filled.Label, contentDescription = null) },
                    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    modifier = Modifier.clickable {
                        viewModel.loadAliases()
                        showAliases = true
                    }
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_backups)) },
                    supportingContent = { Text(stringResource(R.string.settings_backups_subtitle)) },
                    leadingContent = { Icon(Icons.Filled.SettingsBackupRestore, contentDescription = null) },
                    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    modifier = Modifier.clickable { showBackups = true }
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_licenses)) },
                    supportingContent = { Text(stringResource(R.string.settings_licenses_subtitle)) },
                    leadingContent = { Icon(Icons.Filled.Gavel, contentDescription = null) },
                    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    modifier = Modifier.clickable { showLicenses = true }
                )
                onReplayTutorial?.let { replay ->
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_replay_tutorial)) },
                        leadingContent = { Icon(Icons.Filled.School, contentDescription = null) },
                        modifier = Modifier.clickable(onClick = replay)
                    )
                }

                // Last item of the list, scrolling with it rather than pinned to the bottom.
                // Same style as "Made in Turin" in the wallet; tapping it opens the GitHub profile.
                val uriHandler = LocalUriHandler.current
                val creditColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                        .clickable(role = Role.Button) { uriHandler.openUri(GITHUB_PROFILE_URL) }
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Developed by José Santos L.",
                        style = MaterialTheme.typography.labelSmall,
                        color = creditColor,
                    )
                    Icon(
                        painter = painterResource(R.drawable.ic_github),
                        contentDescription = "GitHub",
                        modifier = Modifier.size(14.dp),
                        tint = creditColor,
                    )
                }
            }
        }
    }

    if (showLanguageDialog) {
        val options = listOf("") + AppLocale.supported
        OptionsDialog(
            title = stringResource(R.string.settings_language),
            options = options,
            selected = language,
            label = { if (it.isEmpty()) stringResource(R.string.settings_language_system) else AppLocale.displayName(it) },
            onSelect = { tag ->
                showLanguageDialog = false
                if (tag != language) {
                    viewModel.setLanguage(tag)
                    onLanguageChanged()
                }
            },
            onDismiss = { showLanguageDialog = false },
        )
    }

    if (showStartScreenDialog) {
        OptionsDialog(
            title = stringResource(R.string.settings_start_screen),
            options = AppDestinations.startScreens,
            selected = startScreen,
            label = { stringResource(it.label) },
            onSelect = { destination ->
                showStartScreenDialog = false
                viewModel.setStartScreen(destination.name)
            },
            onDismiss = { showStartScreenDialog = false },
        )
    }

    if (showPaymentAppDialog) {
        PaymentAppDialog(
            current = paymentPackage,
            onSelect = { packageName ->
                showPaymentAppDialog = false
                viewModel.setPaymentApp(packageName)
            },
            onDismiss = { showPaymentAppDialog = false },
        )
    }

    if (showReceiptLanguagesDialog) {
        ReceiptLanguagesDialog(
            current = receiptLanguages,
            onConfirm = { chosen ->
                showReceiptLanguagesDialog = false
                viewModel.setReceiptLanguages(chosen.map { it.tesseractCode })
            },
            onDismiss = { showReceiptLanguagesDialog = false },
        )
    }

    if (showCurrencyDialog) {
        CurrencyDialog(
            current = currency,
            onConfirm = { chosen ->
                showCurrencyDialog = false
                if (chosen != currency) {
                    scope.launch {
                        if (viewModel.hasReceipts()) {
                            pendingCurrency = chosen
                        } else {
                            viewModel.setCurrency(chosen, applyToExistingReceipts = false)
                        }
                    }
                }
            },
            onDismiss = { showCurrencyDialog = false },
        )
    }

    offerLightIcon?.let { light ->
        AlertDialog(
            onDismissRequest = { offerLightIcon = null },
            title = { Text(stringResource(R.string.settings_icon_title)) },
            text = {
                Text(
                    stringResource(
                        if (light) R.string.settings_icon_message_light else R.string.settings_icon_message_dark
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    AppIcon.setLight(appContext, light)
                    offerLightIcon = null
                }) { Text(stringResource(R.string.settings_icon_change)) }
            },
            dismissButton = {
                TextButton(onClick = { offerLightIcon = null }) {
                    Text(stringResource(R.string.settings_icon_keep))
                }
            },
        )
    }

    pendingCurrency?.let { chosen ->
        AlertDialog(
            onDismissRequest = { pendingCurrency = null },
            title = { Text(stringResource(R.string.settings_currency_scope_title)) },
            text = { Text(stringResource(R.string.settings_currency_scope_message, Money.symbol(chosen))) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setCurrency(chosen, applyToExistingReceipts = true)
                    pendingCurrency = null
                }) { Text(stringResource(R.string.settings_currency_scope_all)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { pendingCurrency = null }) {
                        Text(stringResource(R.string.delete_cancel))
                    }
                    TextButton(onClick = {
                        viewModel.setCurrency(chosen, applyToExistingReceipts = false)
                        pendingCurrency = null
                    }) { Text(stringResource(R.string.settings_currency_scope_new)) }
                }
            },
        )
    }
}

/** Subtitle of the taxes row: included in prices, or added at the till with the rates. */
@Composable
private fun taxSummary(taxIncluded: Boolean, rates: TaxRates): String = when {
    taxIncluded -> stringResource(R.string.settings_taxes_included)
    !rates.isSet -> stringResource(R.string.settings_tax_rates_unset)
    else -> stringResource(R.string.settings_tax_rates, formatRate(rates.general), formatRate(rates.reduced))
}

/** Single choice list in a dialog, applied on tap. */
@Composable
private fun <T> OptionsDialog(
    title: String,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { option ->
                    RadioRow(text = label(option), selected = option == selected, onClick = { onSelect(option) })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.delete_cancel)) }
        },
    )
}

/** One of [Money.presets], or a currency typed by the user (code or symbol). */
@Composable
private fun CurrencyDialog(
    current: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val isCustom = current !in Money.presets
    var choice by remember { mutableStateOf(if (isCustom) CUSTOM else current) }
    var custom by remember { mutableStateOf(if (isCustom) current else "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_currency)) },
        text = {
            Column {
                Money.presets.forEach { code ->
                    RadioRow(text = Money.displayName(code), selected = choice == code, onClick = { choice = code })
                }
                RadioRow(
                    text = stringResource(R.string.settings_currency_custom),
                    selected = choice == CUSTOM,
                    onClick = { choice = CUSTOM }
                )
                if (choice == CUSTOM) {
                    OutlinedTextField(
                        value = custom,
                        onValueChange = { if (it.length <= 5) custom = it },
                        label = { Text(stringResource(R.string.settings_currency_custom_hint)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                    )
                }
            }
        },
        confirmButton = {
            val value = if (choice == CUSTOM) custom.trim() else choice
            TextButton(onClick = { onConfirm(value) }, enabled = value.isNotEmpty()) {
                Text(stringResource(R.string.add_receipt_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.delete_cancel)) }
        },
    )
}

@Composable
private fun RadioRow(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(text)
    }
}

private const val CUSTOM = "\u0000custom"

private const val GITHUB_PROFILE_URL = "https://github.com/josesantosl"
