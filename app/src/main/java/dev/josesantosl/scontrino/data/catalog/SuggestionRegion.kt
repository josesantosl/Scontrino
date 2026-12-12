package dev.josesantosl.scontrino.data.catalog

import dev.josesantosl.scontrino.data.model.Store
import dev.josesantosl.scontrino.data.settings.SettingsRepository
import java.util.Locale

/**
 * Where the user shops, to suggest that region's chains sooner ([StoreSuggestions]). Worked
 * out on the phone each time, never stored nor sent anywhere, and only from what the user did
 * in the app, strongest first:
 *
 * 1. Their stores named like a chain found in one country only (Bennet, Mercadona...; Lidl
 *    tells nothing).
 * 2. The tax ids of their stores, read from scanned receipts: each country's has its own format.
 * 3. With neither yet, the system region, but only if the currency in the settings is the one
 *    it would give: a user who corrected it is not second-guessed.
 *
 * Otherwise unknown (null): then no chain is suggested early, a wrong guess never is.
 */
object SuggestionRegion {

    fun of(stores: List<Store>, catalog: List<KnownStore>, systemRegion: String, currency: String): Set<String>? {
        val oneCountryChains = catalog
            .filter { it.countries.size == 1 }
            .associate { StoreSuggestions.normalize(it.name) to it.countries.single() }
        val found = stores.mapNotNullTo(HashSet()) { oneCountryChains[StoreSuggestions.normalize(it.name.trim())] }
        stores.mapNotNullTo(found) { store -> store.vatNumber?.let(::countryOfTaxId) }
        if (found.isNotEmpty()) return found

        val region = systemRegion.uppercase(Locale.ROOT)
        if (region.isEmpty() || SettingsRepository.currencyForRegion(region) != currency) return null
        return setOf(region)
    }

    /** Country of a tax id as the parser leaves it (ReceiptParser.parse, vatNumber). */
    fun countryOfTaxId(vat: String): String? = when {
        vat.length == 11 && vat.all(Char::isDigit) -> "IT" // Partita IVA
        vat.length == 9 && vat.all(Char::isDigit) -> "PT" // NIF / NIPC
        vat.length == 13 && vat.all(Char::isDigit) -> "EC" // RUC
        vat.length == 14 && vat.all(Char::isDigit) -> "BR" // CNPJ
        vat.length == 11 && vat.startsWith("DE") && vat.drop(2).all(Char::isDigit) -> "DE" // USt-IdNr
        vat.length == 9 && vat.first().isLetter() -> "ES" // CIF
        else -> null
    }
}
