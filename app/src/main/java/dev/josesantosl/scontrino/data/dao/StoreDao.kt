package dev.josesantosl.scontrino.data.dao

import androidx.room.*
import dev.josesantosl.scontrino.data.model.Store

/**
 * Stores with the same name (any case) can exist; wherever one has to be picked, the one with
 * a loyalty card wins. Lists come in that order, so a stable sort keeps it.
 */
@Dao
interface StoreDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(store: Store): Long

    @Update
    suspend fun update(store: Store)

    @Delete
    suspend fun delete(store: Store)

    @Query("""
        SELECT * FROM Store
        ORDER BY name ASC, EXISTS(SELECT 1 FROM LoyaltyCard WHERE LoyaltyCard.storeId = Store.id) DESC
    """)
    suspend fun getAll(): List<Store>

    @Query("SELECT * FROM Store WHERE id = :id")
    suspend fun getById(id: Int): Store?

    @Query("""
        SELECT * FROM Store WHERE name LIKE :query
        ORDER BY EXISTS(SELECT 1 FROM LoyaltyCard WHERE LoyaltyCard.storeId = Store.id) DESC, id ASC
    """)
    suspend fun search(query: String): List<Store>

    @Query("UPDATE Store SET color = :color WHERE id = :id")
    suspend fun setColor(id: Int, color: Long)
}
