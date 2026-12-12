package dev.josesantosl.scontrino.data.repository

import dev.josesantosl.scontrino.data.dao.StoreDao
import dev.josesantosl.scontrino.data.model.Store

class StoreRepository(private val storeDao: StoreDao) {

    suspend fun insert(store: Store) = storeDao.insert(store)

    suspend fun update(store: Store) = storeDao.update(store)

    suspend fun delete(store: Store) = storeDao.delete(store)

    suspend fun getAll() = storeDao.getAll()

    suspend fun getById(id: Int) = storeDao.getById(id)

    /** Stores whose name contains [query], the ones with a loyalty card first. */
    suspend fun search(query: String) = storeDao.search("%$query%")

    suspend fun setColor(id: Int, color: Long) = storeDao.setColor(id, color)
}
