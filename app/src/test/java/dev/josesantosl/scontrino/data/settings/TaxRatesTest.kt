package dev.josesantosl.scontrino.data.settings

import dev.josesantosl.scontrino.data.model.Category
import dev.josesantosl.scontrino.data.model.ItemEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaxRatesTest {

    private val other = Category(id = 1, label = "other", iconName = "", color = 0)
    private val dairy = Category(id = 5, label = "dairy", iconName = "", color = 0)
    private val household = Category(id = 15, label = "household", iconName = "", color = 0)
    private val custom = Category(id = 30, label = "Coffee", iconName = "", color = 0, isCustom = true)
    private val categories = listOf(other, dairy, household, custom)

    @Test
    fun `food categories take the reduced rate until the user picks`() {
        val rates = TaxRates(general = 8.875, reduced = 0.0)

        assertTrue(rates.isReduced(dairy))
        assertFalse(rates.isReduced(household))
        assertFalse(rates.isReduced(custom))
    }

    @Test
    fun `changing one category keeps the others as they were`() {
        val rates = TaxRates().withReduced(custom, reduced = true, categories)
            .withReduced(dairy, reduced = false, categories)

        assertEquals(setOf(custom.id), rates.reducedCategoryIds)
    }

    @Test
    fun `each rate applies to its own items, rounded to the cent`() {
        val rates = TaxRates(general = 8.875, reduced = 1.0)
        val items = listOf(
            ItemEntry(name = "MILK", price = 3.49, quantity = 2, categoryId = dairy.id), // 6.98 × 1%
            ItemEntry(name = "SOAP", price = 4.99, categoryId = household.id), // 4.99 × 8.875%
            ItemEntry(name = "THING", price = 1.00, categoryId = 99), // unknown category: general
        )

        // 0.0698 → 0.07; (4.99 + 1.00) × 8.875% = 0.5316 → 0.53
        assertEquals(0.60, rates.taxOn(items, categories), 1e-9)
    }

    @Test
    fun `only the US, Canada, Puerto Rico, Ecuador and Panama add taxes at the till`() {
        listOf("US", "CA", "PR", "EC", "PA", "us").forEach { assertTrue(it, SettingsRepository.regionAddsTaxAtTill(it)) }
        listOf("IT", "ES", "MX", "GB", "").forEach { assertFalse(it, SettingsRepository.regionAddsTaxAtTill(it)) }
    }

    @Test
    fun `the first currency follows the region, dollar elsewhere`() {
        listOf("IT", "es", "BG", "HR", "MC", "RE").forEach { assertEquals(it, "EUR", SettingsRepository.currencyForRegion(it)) }
        assertEquals("CNY", SettingsRepository.currencyForRegion("CN"))
        listOf("CH", "LI").forEach { assertEquals(it, "CHF", SettingsRepository.currencyForRegion(it)) }
        listOf("US", "MX", "GB", "BR", "HK", "").forEach { assertEquals(it, "USD", SettingsRepository.currencyForRegion(it)) }
    }

    @Test
    fun `no rates, no tax`() {
        val items = listOf(ItemEntry(name = "SOAP", price = 4.99, categoryId = household.id))

        assertFalse(TaxRates().isSet)
        assertEquals(0.0, TaxRates().taxOn(items, categories), 0.0)
    }
}
