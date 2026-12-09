package dev.josesantosl.scontrino.data.settings

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Resources
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * App preferences: language, currency, theme, taxes and the languages
 * receipts are printed in. Kept in SharedPreferences because the language
 * has to be read synchronously before the activity is created (see [AppLocale]).
 */
class SettingsRepository private constructor(context: Context) {

    private val prefs: SharedPreferences = preferences(context)

    private val _language = MutableStateFlow(prefs.getString(KEY_LANGUAGE, null).orEmpty())
    /** BCP 47 tag ("es", "it"...), or empty to follow the system language. */
    val language: StateFlow<String> = _language.asStateFlow()

    private val _currency = MutableStateFlow(storedCurrency(prefs))
    /**
     * Currency of new receipts and of the statistics. Its first value comes from the
     * device's region (see [currencyForRegion]) and is stored at once.
     */
    val currency: StateFlow<String> = _currency.asStateFlow()

    private val _taxIncluded = MutableStateFlow(storedTaxIncluded(prefs))
    /**
     * Whether shelf prices already include taxes (VAT in Europe). When false (US sales
     * tax), receipts get a tax field added on top of the items. Its first value comes from
     * the device's region (see [regionAddsTaxAtTill]) and is stored at once.
     */
    val taxIncluded: StateFlow<Boolean> = _taxIncluded.asStateFlow()

    fun setTaxIncluded(included: Boolean) {
        prefs.edit { putBoolean(KEY_TAX_INCLUDED, included) }
        _taxIncluded.value = included
    }

    private val _taxRates = MutableStateFlow(storedTaxRates(prefs))
    /** Rates that fill in the tax of a receipt while [taxIncluded] is off. */
    val taxRates: StateFlow<TaxRates> = _taxRates.asStateFlow()

    fun setTaxRates(rates: TaxRates) {
        prefs.edit {
            putString(KEY_TAX_GENERAL, rates.general.toString())
            putString(KEY_TAX_REDUCED, rates.reduced.toString())
            val ids = rates.reducedCategoryIds
            if (ids == null) remove(KEY_TAX_REDUCED_CATEGORIES)
            else putStringSet(KEY_TAX_REDUCED_CATEGORIES, ids.map(Int::toString).toSet())
        }
        _taxRates.value = rates
    }

    private val _darkMode = MutableStateFlow(prefs.getBoolean(KEY_DARK_MODE, true))
    /** Dark theme (the default and the intended look) or light theme, regardless of the system setting. */
    val darkMode: StateFlow<Boolean> = _darkMode.asStateFlow()

    fun setDarkMode(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_DARK_MODE, enabled) }
        _darkMode.value = enabled
    }

    private val _startScreen = MutableStateFlow(prefs.getString(KEY_START_SCREEN, null).orEmpty())
    /**
     * Name of the AppDestinations entry the app opens on (e.g. the wallet, handy at the till),
     * or empty for the receipts.
     */
    val startScreen: StateFlow<String> = _startScreen.asStateFlow()

    fun setStartScreen(name: String) {
        prefs.edit { putString(KEY_START_SCREEN, name) }
        _startScreen.value = name
    }

    private val _collapsedStatsCards = MutableStateFlow(
        prefs.getStringSet(KEY_COLLAPSED_STATS_CARDS, null)?.toSet() ?: emptySet()
    )
    /** Keys of the statistics cards the user has collapsed. */
    val collapsedStatsCards: StateFlow<Set<String>> = _collapsedStatsCards.asStateFlow()

    fun setStatsCardCollapsed(key: String, collapsed: Boolean) {
        val updated = if (collapsed) _collapsedStatsCards.value + key else _collapsedStatsCards.value - key
        prefs.edit { putStringSet(KEY_COLLAPSED_STATS_CARDS, updated) }
        _collapsedStatsCards.value = updated
    }

    private val _statsChangeAsAmount = MutableStateFlow(prefs.getBoolean(KEY_STATS_CHANGE_AS_AMOUNT, false))
    /** Total spending card: change against the previous period as money instead of a percentage. */
    val statsChangeAsAmount: StateFlow<Boolean> = _statsChangeAsAmount.asStateFlow()

    fun setStatsChangeAsAmount(asAmount: Boolean) {
        prefs.edit { putBoolean(KEY_STATS_CHANGE_AS_AMOUNT, asAmount) }
        _statsChangeAsAmount.value = asAmount
    }

    fun setLanguage(tag: String) {
        prefs.edit { putString(KEY_LANGUAGE, tag) }
        _language.value = tag
    }

    fun setCurrency(currency: String) {
        prefs.edit { putString(KEY_CURRENCY, currency) }
        _currency.value = currency
    }

    private val _receiptLanguages = MutableStateFlow(storedReceiptLanguages(prefs))
    /**
     * Tesseract codes of the languages receipts are printed in, the main one first.
     * Empty until the user picks them: the scanner then guesses from the locales.
     */
    val receiptLanguages: StateFlow<List<String>> = _receiptLanguages.asStateFlow()

    fun setReceiptLanguages(codes: List<String>) {
        prefs.edit { putString(KEY_RECEIPT_LANGUAGES, codes.joinToString(",")) }
        _receiptLanguages.value = codes
    }

    private val _paymentApp = MutableStateFlow(prefs.getString(KEY_PAYMENT_APP, null).orEmpty())
    /** Package of the app opened from the top of the wallet to pay, or empty for none. */
    val paymentApp: StateFlow<String> = _paymentApp.asStateFlow()

    private val _paymentAppName = MutableStateFlow(prefs.getString(KEY_PAYMENT_APP_NAME, null).orEmpty())
    /** Name shown on the wallet's payment app card, or empty for the app's own label. */
    val paymentAppName: StateFlow<String> = _paymentAppName.asStateFlow()

    private val _paymentAppColor = MutableStateFlow(
        prefs.getLong(KEY_PAYMENT_APP_COLOR, NO_COLOR).takeIf { it != NO_COLOR }
    )
    /** Colour (ARGB) of the wallet's payment app card, or null for the default one. */
    val paymentAppColor: StateFlow<Long?> = _paymentAppColor.asStateFlow()

    private val _paymentAppPosition = MutableStateFlow(prefs.getInt(KEY_PAYMENT_APP_POSITION, 0))
    /**
     * Place of the payment app card in the wallet, numbered together with LoyaltyCard.position;
     * on a tie it goes first, so the default 0 keeps it at the top.
     */
    val paymentAppPosition: StateFlow<Int> = _paymentAppPosition.asStateFlow()

    fun setPaymentAppPosition(position: Int) {
        prefs.edit { putInt(KEY_PAYMENT_APP_POSITION, position) }
        _paymentAppPosition.value = position
    }

    /**
     * Changes the app; its custom name, colour and place are for the previous app, so they're
     * reset (a new app starts at the top of the wallet).
     */
    fun setPaymentApp(packageName: String) {
        if (packageName != _paymentApp.value) {
            setPaymentAppCard(name = "", color = null)
            setPaymentAppPosition(0)
        }
        prefs.edit { putString(KEY_PAYMENT_APP, packageName) }
        _paymentApp.value = packageName
    }

    fun setPaymentAppCard(name: String, color: Long?) {
        prefs.edit {
            putString(KEY_PAYMENT_APP_NAME, name)
            if (color == null) remove(KEY_PAYMENT_APP_COLOR) else putLong(KEY_PAYMENT_APP_COLOR, color)
        }
        _paymentAppName.value = name
        _paymentAppColor.value = color
    }

    private val _tutorialSeen = MutableStateFlow(prefs.getStringSet(KEY_TUTORIAL_SEEN, null)?.toSet())
    /**
     * Names of the tutorial phases already shown (see TutorialPhase), or null until the first
     * launch decides whether the app is new (an app that already has receipts skips them all).
     */
    val tutorialSeen: StateFlow<Set<String>?> = _tutorialSeen.asStateFlow()

    fun setTutorialSeen(phases: Set<String>) {
        prefs.edit { putStringSet(KEY_TUTORIAL_SEEN, phases) }
        _tutorialSeen.value = phases
    }

    private val _useDays = MutableStateFlow(prefs.getInt(KEY_USE_DAYS, 0))
    /**
     * Distinct days the app was opened on. Days rather than launches: Android decides when
     * the app really restarts, and opening it three times while shopping counts once.
     */
    val useDays: StateFlow<Int> = _useDays.asStateFlow()

    /** Counts [epochDay] (local days since 1970) as a day of use, once. */
    fun registerUseDay(epochDay: Long) {
        if (prefs.getLong(KEY_LAST_USE_DAY, -1L) == epochDay) return
        val days = _useDays.value + 1
        prefs.edit {
            putLong(KEY_LAST_USE_DAY, epochDay)
            putInt(KEY_USE_DAYS, days)
        }
        _useDays.value = days
    }

    companion object {
        /** Currency of the regions not listed in [currencyForRegion]. */
        const val DEFAULT_CURRENCY = "USD"
        private const val FILE = "settings"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_CURRENCY = "currency"
        private const val KEY_TAX_INCLUDED = "tax_included"
        private const val KEY_TAX_GENERAL = "tax_general"
        private const val KEY_TAX_REDUCED = "tax_reduced"
        private const val KEY_TAX_REDUCED_CATEGORIES = "tax_reduced_categories"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_START_SCREEN = "start_screen"
        private const val KEY_COLLAPSED_STATS_CARDS = "collapsed_stats_cards"
        private const val KEY_STATS_CHANGE_AS_AMOUNT = "stats_change_as_amount"
        private const val KEY_RECEIPT_LANGUAGES = "receipt_languages"
        private const val KEY_PAYMENT_APP = "payment_app"
        private const val KEY_PAYMENT_APP_NAME = "payment_app_name"
        private const val KEY_PAYMENT_APP_COLOR = "payment_app_color"
        private const val KEY_PAYMENT_APP_POSITION = "payment_app_position"
        private const val KEY_TUTORIAL_SEEN = "tutorial_seen"
        private const val KEY_USE_DAYS = "use_days"
        private const val KEY_LAST_USE_DAY = "last_use_day"
        private const val NO_COLOR = 0L

        @Volatile
        private var instance: SettingsRepository? = null

        /**
         * The single instance, so that every screen sees a change at once (each instance
         * keeps its own copy of the values).
         */
        fun getInstance(context: Context): SettingsRepository =
            instance ?: synchronized(this) {
                instance ?: SettingsRepository(context.applicationContext).also { instance = it }
            }

        private fun preferences(context: Context): SharedPreferences =
            context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

        /** Language tag stored, readable before any repository exists. */
        fun storedLanguage(context: Context): String =
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY_LANGUAGE, null).orEmpty()

        /** Receipt languages stored (see [receiptLanguages]), read fresh at each scan. */
        fun storedReceiptLanguages(context: Context): List<String> = storedReceiptLanguages(preferences(context))

        /**
         * Regions where receipts list the items without taxes and add them at the bottom: the
         * United States, Canada, Puerto Rico and Panama (shelf prices exclude them too; Panama's
         * Law 473 will change its shelves from 2027, not its fiscal receipts) and Ecuador (shelf
         * prices include IVA, but receipts print "Subtotal sin IVA" + IVA). Only used for the
         * first value of [taxIncluded].
         */
        private val TAX_AT_TILL_REGIONS = setOf("US", "CA", "PR", "EC", "PA")

        /** Whether the device's region (not the app language's) adds taxes at the till. */
        fun regionAddsTaxAtTill(region: String): Boolean = region.uppercase(Locale.ROOT) in TAX_AT_TILL_REGIONS

        /**
         * The stored setting or, the first time, a guess from the system region, stored so that
         * changing the region later doesn't change it behind the user's back.
         */
        private fun storedTaxIncluded(prefs: SharedPreferences): Boolean {
            if (prefs.contains(KEY_TAX_INCLUDED)) return prefs.getBoolean(KEY_TAX_INCLUDED, true)
            val region = Resources.getSystem().configuration.locales[0]?.country.orEmpty()
            val included = !regionAddsTaxAtTill(region)
            prefs.edit { putBoolean(KEY_TAX_INCLUDED, included) }
            return included
        }

        /** Euro area members, plus the microstates, territories and countries that use the euro. */
        private val EURO_REGIONS = setOf(
            "AT", "BE", "BG", "CY", "DE", "EE", "ES", "FI", "FR", "GR", "HR", "IE", "IT",
            "LT", "LU", "LV", "MT", "NL", "PT", "SI", "SK",
            "AD", "MC", "SM", "VA", "ME", "XK",
            "AX", "BL", "GF", "GP", "MF", "MQ", "PM", "RE", "YT",
        )

        /** Euro in the euro area, yuan in China, franc in Switzerland and Liechtenstein, else dollar. */
        fun currencyForRegion(region: String): String = when (region.uppercase(Locale.ROOT)) {
            in EURO_REGIONS -> "EUR"
            "CN" -> "CNY"
            "CH", "LI" -> "CHF"
            else -> DEFAULT_CURRENCY
        }

        /**
         * The stored setting or, the first time, a guess from the system region, stored so that
         * changing the region later doesn't change it behind the user's back.
         */
        private fun storedCurrency(prefs: SharedPreferences): String {
            prefs.getString(KEY_CURRENCY, null)?.let { return it }
            val region = Resources.getSystem().configuration.locales[0]?.country.orEmpty()
            val currency = currencyForRegion(region)
            prefs.edit { putString(KEY_CURRENCY, currency) }
            return currency
        }

        private fun storedTaxRates(prefs: SharedPreferences) = TaxRates(
            general = prefs.getString(KEY_TAX_GENERAL, null)?.toDoubleOrNull() ?: 0.0,
            reduced = prefs.getString(KEY_TAX_REDUCED, null)?.toDoubleOrNull() ?: 0.0,
            reducedCategoryIds = prefs.getStringSet(KEY_TAX_REDUCED_CATEGORIES, null)
                ?.mapNotNull(String::toIntOrNull)?.toSet(),
        )

        private fun storedReceiptLanguages(prefs: SharedPreferences): List<String> =
            prefs.getString(KEY_RECEIPT_LANGUAGES, null).orEmpty().split(',').filter { it.isNotBlank() }
    }
}
