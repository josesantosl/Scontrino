package dev.josesantosl.scontrino.ocr.draft

import dev.josesantosl.scontrino.ocr.draft.PackSize.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PackSizeTest {

    private fun grams(name: String) = (PackSize.find(name) as? Size.Grams)?.grams
    private fun litres(name: String) = (PackSize.find(name) as? Size.Litres)?.litres

    @Test
    fun `weights in the name`() {
        assertEquals(500.0, grams("PASTA 500G"))
        assertEquals(170.0, grams("YOGURT GRECO 170 G"))
        assertEquals(250.0, grams("CAFFE 250GR"))
        assertEquals(1000.0, grams("PATATA GUARN. 1 KG"))
        assertEquals(1500.0, grams("FARINA 1,5KG"))
        assertEquals(5000.0, grams("ARROZ TIPO 1 5KG"))
        assertEquals(453.6, grams("GROUND BEEF 1 LB")!!, 0.1)
        assertEquals(453.6, grams("CHEESE 16OZ")!!, 0.1)
    }

    @Test
    fun `volumes in the name`() {
        assertEquals(1.0, litres("LATTE 1L")!!, 1e-9)
        assertEquals(0.5, litres("ACQUA 0,5 LT")!!, 1e-9)
        assertEquals(0.75, litres("VINO ROSSO 75CL")!!, 1e-9)
        assertEquals(0.33, litres("BIRRA 330ML")!!, 1e-9)
        assertEquals(0.355, litres("SODA 12 FL OZ")!!, 0.001)
    }

    @Test
    fun `packs are multiplied`() {
        assertEquals(180.0, grams("TIRAMISU 2X90G"))
        assertEquals(500.0, grams("YOGURT 4 x 125G"))
        assertEquals(9.0, litres("ACQUA 6X1,5L")!!, 1e-9)
    }

    @Test
    fun `no size when unsure`() {
        assertNull(PackSize.find("BIRRA 1246"))
        assertNull(PackSize.find("SALSA 4 GUSTI"))
        assertNull(PackSize.find("PAN 2 LECHE"))
        assertNull(PackSize.find("SPAGHETTI N.5"))
        // Two different sizes.
        assertNull(PackSize.find("LATTE 1L 500G"))
    }

    @Test
    fun `the unit must fit the category`() {
        assertEquals(500.0, PackSize.weightField("PASTA 500G", isBeverage = false))
        assertNull(PackSize.weightField("PASTA 500G", isBeverage = true))
        assertEquals(1.5, PackSize.weightField("ACQUA 1,5L", isBeverage = true)!!, 1e-9)
        // A litre of oil is not compared per kg.
        assertNull(PackSize.weightField("OLIO 1L", isBeverage = false))
    }
}
