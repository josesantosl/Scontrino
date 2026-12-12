package dev.josesantosl.scontrino.ui.components

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dev.josesantosl.scontrino.data.catalog.KnownStore
import dev.josesantosl.scontrino.data.catalog.SuggestionRegion
import dev.josesantosl.scontrino.data.model.Store

/** [SuggestionRegion] for the store name fields, from the user's stores and settings. */
@Composable
fun rememberSuggestionRegion(stores: List<Store>, catalog: List<KnownStore>): Set<String>? {
    val currency = LocalCurrency.current
    return remember(stores, catalog, currency) {
        val systemRegion = Resources.getSystem().configuration.locales[0]?.country.orEmpty()
        SuggestionRegion.of(stores, catalog, systemRegion, currency)
    }
}
