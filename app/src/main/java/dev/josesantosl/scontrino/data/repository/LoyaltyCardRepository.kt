package dev.josesantosl.scontrino.data.repository

import dev.josesantosl.scontrino.data.dao.LoyaltyCardDao
import dev.josesantosl.scontrino.data.model.LoyaltyCard

class LoyaltyCardRepository(private val loyaltyCardDao: LoyaltyCardDao) {

    suspend fun insert(card: LoyaltyCard) = loyaltyCardDao.insert(card)

    suspend fun update(card: LoyaltyCard) = loyaltyCardDao.update(card)

    suspend fun delete(card: LoyaltyCard) = loyaltyCardDao.delete(card)

    suspend fun getAll() = loyaltyCardDao.getAllWithStore()

    suspend fun getById(id: Int) = loyaltyCardDao.getById(id)

    suspend fun nextPosition() = loyaltyCardDao.nextPosition()

    suspend fun setPositions(positions: Map<Int, Int>) = loyaltyCardDao.setPositions(positions)
}
