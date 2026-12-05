package dev.josesantosl.scontrino.ui.tutorial

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockedAreasTest {

    private fun area(rects: List<Rect>) = rects.sumOf { (it.width * it.height).toDouble() }

    private fun List<Rect>.covers(point: Offset) = any { it.contains(point) }

    @Test
    fun `no holes blocks the whole screen`() {
        assertEquals(listOf(Rect(0f, 0f, 100f, 200f)), blockedAreas(100f, 200f, emptyList()))
    }

    @Test
    fun `one hole leaves exactly its area free`() {
        val hole = Rect(20f, 50f, 60f, 80f)
        val areas = blockedAreas(100f, 200f, listOf(hole))

        assertEquals(100.0 * 200 - 40 * 30, area(areas), 0.001)
        assertFalse(areas.covers(hole.center))
        assertTrue(areas.covers(Offset(10f, 60f)))
        assertTrue(areas.covers(Offset(70f, 60f)))
        assertTrue(areas.covers(Offset(30f, 10f)))
        assertTrue(areas.covers(Offset(30f, 150f)))
    }

    @Test
    fun `two holes side by side and one below`() {
        val scan = Rect(80f, 0f, 100f, 20f)
        val card = Rect(10f, 100f, 90f, 160f)
        val areas = blockedAreas(100f, 200f, listOf(scan, card))

        assertEquals(100.0 * 200 - 20 * 20 - 80 * 60, area(areas), 0.001)
        assertFalse(areas.covers(scan.center))
        assertFalse(areas.covers(card.center))
        assertTrue(areas.covers(Offset(50f, 10f)))
        assertTrue(areas.covers(Offset(95f, 130f)))
    }

    @Test
    fun `holes reaching past the screen are clipped`() {
        val hole = Rect(-10f, 190f, 50f, 230f)
        val areas = blockedAreas(100f, 200f, listOf(hole))

        assertEquals(100.0 * 200 - 50 * 10, area(areas), 0.001)
        assertTrue(areas.all { it.left >= 0f && it.bottom <= 200f })
    }
}
