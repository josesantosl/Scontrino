package dev.josesantosl.scontrino.data.repository

import dev.josesantosl.scontrino.data.dao.CategoryDao
import dev.josesantosl.scontrino.data.model.Category

class CategoryRepository(private val categoryDao: CategoryDao) {

    suspend fun insert(category: Category) = categoryDao.insert(category)

    suspend fun update(category: Category) = categoryDao.update(category)

    suspend fun delete(category: Category) = categoryDao.delete(category)

    suspend fun getAll() = categoryDao.getAll()

    suspend fun getById(id: Int) = categoryDao.getById(id)

    suspend fun getCustom() = categoryDao.getCustom()
}