package dev.josesantosl.scontrino.data.settings

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import java.util.Locale

/**
 * In-app language, applied by wrapping the activity's base context. Works on every
 * supported API level without AppCompat; the activity is recreated after a change.
 */
object AppLocale {

    /** Languages the app is translated to, as BCP 47 tags. Empty tag = system language. */
    val supported = listOf("en", "es", "it", "fr", "de", "pt", "zh-Hans")

    fun wrap(base: Context): Context {
        val tag = SettingsRepository.storedLanguage(base)
        // The device's language: the per-app one if set in the system settings.
        val deviceLocale = base.resources.configuration.locales[0] ?: systemLocale()
        val locale = if (tag.isEmpty()) deviceLocale else Locale.forLanguageTag(tag)
        // Dates and number formats use the default locale. A language picked here has
        // no region, so take the device's: English in the UK keeps 26/11, not 11/26.
        Locale.setDefault(withRegion(locale, deviceLocale.country))
        if (tag.isEmpty()) return base
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }

    /**
     * Name of a language in that same language, e.g. "Español". Tags with a script
     * keep it, so "zh-Hans" reads "中文 (简体)" and not just "中文".
     */
    fun displayName(tag: String): String {
        val locale = Locale.forLanguageTag(tag)
        val name = if (locale.script.isEmpty()) locale.getDisplayLanguage(locale) else locale.getDisplayName(locale)
        return name.replaceFirstChar { it.titlecase(locale) }
    }

    private fun systemLocale(): Locale = Resources.getSystem().configuration.locales[0]

    private fun withRegion(locale: Locale, region: String): Locale =
        if (locale.country.isNotEmpty() || region.isEmpty()) locale
        else runCatching { Locale.Builder().setLocale(locale).setRegion(region).build() }.getOrDefault(locale)
}
