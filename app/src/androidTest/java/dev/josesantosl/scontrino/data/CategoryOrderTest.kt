package dev.josesantosl.scontrino.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.josesantosl.scontrino.data.model.Category
import dev.josesantosl.scontrino.data.model.Item
import dev.josesantosl.scontrino.data.model.Product
import dev.josesantosl.scontrino.data.model.Receipt
import dev.josesantosl.scontrino.data.model.Store
import dev.josesantosl.scontrino.data.model.byIdOrOther
import dev.josesantosl.scontrino.ui.theme.CategoryIcons
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The category picker lists the most used categories first. That order must follow what is
 * bought, and changing it must never move a saved product or item to another category.
 */
@RunWith(AndroidJUnit4::class)
class CategoryOrderTest {

    private lateinit var db: AppDatabase
    private var storeId = 0

    @Before
    fun setUp() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        // Same defaults and ids as a fresh install.
        CategoryIcons.defaults.entries.forEachIndexed { index, (label, style) ->
            db.categoryDao().insert(
                Category(id = index + 1, label = label, iconName = style.iconName, color = style.color)
            )
        }
        storeId = db.storeDao().insert(Store(name = "Mercato")).toInt()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun mostUsedCategoriesComeFirstAndSavedItemsKeepTheirCategory() = runBlocking {
        // Nothing bought yet: plain alphabetical order of the labels.
        assertEquals("alcohol", labels().first())

        val dairy = categoryId("dairy")
        val bakery = categoryId("bakery")
        val oatMilk = product("LATTE AVENA", dairy)
        val bread = product("PANE", bakery)
        val focaccia = product("FOCACCIA", bakery)
        val firstReceipt = receipt(oatMilk, bread, focaccia)

        assertEquals(listOf("bakery", "dairy"), labels().take(2))
        val productsBefore = db.productDao().getAll()
        val itemsBefore = db.itemDao().getItemEntriesByReceipt(firstReceipt)
        val categoriesBefore = db.categoryDao().getAll()

        // More dairy than bakery from now on: the order flips.
        val soyMilk = product("LATTE SOIA", dairy)
        receipt(oatMilk, soyMilk, oatMilk)

        val categoriesAfter = db.categoryDao().getAll()
        assertEquals(listOf("dairy", "bakery"), categoriesAfter.take(2).map { it.label })

        // Old products and the old receipt are untouched...
        val productsAfter = db.productDao().getAll()
        assertEquals(productsBefore, productsAfter.filter { it.id in productsBefore.map(Product::id) })
        assertEquals(itemsBefore, db.itemDao().getItemEntriesByReceipt(firstReceipt))
        // ...and the card of each item still shows the same category with the new order.
        for (item in itemsBefore) {
            assertEquals(
                categoriesBefore.byIdOrOther(item.categoryId)?.label,
                categoriesAfter.byIdOrOther(item.categoryId)?.label,
            )
        }
    }

    private suspend fun labels() = db.categoryDao().getAll().map { it.label }

    private suspend fun categoryId(label: String) = db.categoryDao().getAll().first { it.label == label }.id

    private suspend fun product(name: String, categoryId: Int) =
        db.productDao().insert(Product(name = name, categoryId = categoryId)).toInt()

    private suspend fun receipt(vararg productIds: Int): Int {
        val receiptId = db.receiptDao().insert(Receipt(date = 0, total = 0.0, storeId = storeId)).toInt()
        db.itemDao().insertAll(productIds.map { Item(productId = it, price = 1.0, receiptId = receiptId) })
        return receiptId
    }
}
