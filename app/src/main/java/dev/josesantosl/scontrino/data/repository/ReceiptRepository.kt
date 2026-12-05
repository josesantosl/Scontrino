package dev.josesantosl.scontrino.data.repository

import dev.josesantosl.scontrino.data.dao.ItemDao
import dev.josesantosl.scontrino.data.dao.ReceiptDao
import dev.josesantosl.scontrino.data.model.Item
import dev.josesantosl.scontrino.data.model.Receipt

class ReceiptRepository(
    private val receiptDao: ReceiptDao,
    private val itemDao: ItemDao
) {
    suspend fun insert(receipt: Receipt, items: List<Item>) {
        val receiptId = receiptDao.insert(receipt)
        val itemsWithReceiptId = items.map { it.copy(receiptId = receiptId.toInt()) }
        itemDao.insertAll(itemsWithReceiptId)
    }

    suspend fun update(receipt: Receipt) = receiptDao.update(receipt)

    suspend fun delete(receipt: Receipt) = receiptDao.delete(receipt)

    suspend fun getAll() = receiptDao.getAllWithStoreName()

    suspend fun count() = receiptDao.count()

    suspend fun firstDate() = receiptDao.firstDate()

    suspend fun setCurrencyForAll(currency: String) = receiptDao.setCurrencyForAll(currency)

    //suspend fun getById(id: Int) = receiptDao.getById(id)
    suspend fun getById(id: Int) = receiptDao.getByIdWithStoreName(id)
    suspend fun getByStore(storeId: Int) = receiptDao.getByStore(storeId)

    suspend fun getByDateRange(from: Long, to: Long) = receiptDao.getByDateRange(from, to)

    suspend fun getReceiptsInRangeAsc(from: Long, to: Long) = receiptDao.getReceiptsInRangeAsc(from, to)

    suspend fun getTotalSpentInRange(from: Long, to: Long) = receiptDao.getTotalSpentInRange(from, to)

    suspend fun getStoreSpendingInRange(from: Long, to: Long) = receiptDao.getStoreSpendingInRange(from, to)
}