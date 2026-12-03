package dev.josesantosl.scontrino.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CategoryByIdTest {

    private val other = Category(id = 1, label = "other", iconName = "MoreHoriz", color = 0)
    private val meat = Category(id = 3, label = "meat", iconName = "KebabDining", color = 0)
    private val dairy = Category(id = 5, label = "dairy", iconName = "LocalDrink", color = 0)
    private val alcohol = Category(id = 14, label = "alcohol", iconName = "WineBar", color = 0)

    @Test
    fun `an item keeps its category whatever the order of the list`() {
        val before = listOf(alcohol, dairy, meat, other)
        val after = listOf(dairy, other, meat, alcohol)

        for (category in before) {
            assertEquals(category, before.byIdOrOther(category.id))
            assertEquals(category, after.byIdOrOther(category.id))
        }
    }

    @Test
    fun `a missing category falls back to other, not to the first of the list`() {
        val categories = listOf(dairy, alcohol, other)

        assertEquals(other, categories.byIdOrOther(99))
    }

    @Test
    fun `nothing to show while the categories are not loaded`() {
        assertNull(emptyList<Category>().byIdOrOther(3))
    }
}
