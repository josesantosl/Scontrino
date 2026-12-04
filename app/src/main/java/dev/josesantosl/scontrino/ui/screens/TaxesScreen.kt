package dev.josesantosl.scontrino.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.josesantosl.scontrino.R
import dev.josesantosl.scontrino.ui.theme.displayColor
import dev.josesantosl.scontrino.ui.theme.displayName
import dev.josesantosl.scontrino.ui.theme.icon
import dev.josesantosl.scontrino.ui.viewmodel.SettingsViewModel
import java.text.NumberFormat

/**
 * Whether prices include taxes (main switch at the top) and, when they don't (US sales tax),
 * the rates: a general one, a reduced one for food, and which categories take the reduced
 * one. New receipts get their tax filled in from them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaxesScreen(viewModel: SettingsViewModel, onNavigateBack: () -> Unit) {
    BackHandler(onBack = onNavigateBack)
    LaunchedEffect(Unit) { viewModel.loadCategories() }
    val taxIncluded by viewModel.taxIncluded.collectAsState()
    val rates by viewModel.taxRates.collectAsState()
    val categories by viewModel.categories.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.taxes_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.add_receipt_back)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(contentPadding = innerPadding, modifier = Modifier.fillMaxSize()) {
            item {
                MainSwitch(
                    text = stringResource(R.string.settings_tax_included),
                    checked = taxIncluded,
                    onCheckedChange = viewModel::setTaxIncluded,
                )
                Text(
                    stringResource(R.string.settings_tax_included_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            // Rates only matter where taxes are added at the till.
            if (taxIncluded) return@LazyColumn
            item {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Text(
                    stringResource(R.string.taxes_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    RateField(
                        label = stringResource(R.string.taxes_general),
                        rate = rates.general,
                        onRateChange = { viewModel.setTaxRates(rates.copy(general = it)) },
                        modifier = Modifier.weight(1f),
                    )
                    RateField(
                        label = stringResource(R.string.taxes_reduced),
                        rate = rates.reduced,
                        onRateChange = { viewModel.setTaxRates(rates.copy(reduced = it)) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            item {
                Text(
                    stringResource(R.string.taxes_reduced_categories),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                )
            }
            items(categories, key = { it.id }) { category ->
                val reduced = rates.isReduced(category)
                ListItem(
                    headlineContent = { Text(category.displayName()) },
                    leadingContent = {
                        Icon(category.icon(), contentDescription = null, tint = category.displayColor())
                    },
                    trailingContent = { Switch(checked = reduced, onCheckedChange = null) },
                    modifier = Modifier.toggleable(
                        value = reduced,
                        role = Role.Switch,
                        onValueChange = { viewModel.setTaxRates(rates.withReduced(category, it, categories)) },
                    )
                )
            }
        }
    }
}

/**
 * Switch that turns the whole screen on or off, set apart in a filled rounded row like the
 * main switches of the system settings.
 */
@Composable
private fun MainSwitch(text: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Surface(
        color = if (checked) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
                .padding(horizontal = 24.dp, vertical = 16.dp),
        ) {
            Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Switch(checked = checked, onCheckedChange = null)
        }
    }
}

/** A rate in percent; empty means 0. Accepts a comma or a dot. */
@Composable
private fun RateField(
    label: String,
    rate: Double,
    onRateChange: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    var text by rememberSaveable { mutableStateOf(if (rate == 0.0) "" else formatRate(rate)) }
    OutlinedTextField(
        value = text,
        onValueChange = { newValue ->
            if (newValue.matches(Regex("""^\d{0,2}([.,]\d{0,3})?$"""))) {
                text = newValue
                onRateChange(newValue.replace(',', '.').toDoubleOrNull() ?: 0.0)
            }
        },
        label = { Text(label) },
        suffix = { Text("%") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
        modifier = modifier,
    )
}

/** "8.875", "1", with the decimal separator of the app language. */
fun formatRate(rate: Double): String =
    NumberFormat.getNumberInstance().apply { maximumFractionDigits = 3 }.format(rate)
