package dev.josesantosl.scontrino.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import dev.josesantosl.scontrino.data.model.ProductAlias

@Dao
interface AliasDao {

    @Query("SELECT * FROM ProductAlias ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAll(): List<ProductAlias>

    @Query("SELECT * FROM ProductAlias WHERE name = :name")
    suspend fun get(name: String): ProductAlias?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(alias: ProductAlias)

    @Query("UPDATE ProductAlias SET categoryId = :categoryId WHERE name = :name")
    suspend fun setCategory(name: String, categoryId: Int)

    /** Aliases no product uses any more. */
    @Query("DELETE FROM ProductAlias WHERE name NOT IN (SELECT alias FROM Product WHERE alias IS NOT NULL)")
    suspend fun deleteUnused()

    @Query("UPDATE Product SET alias = :new WHERE alias = :old")
    suspend fun moveProducts(old: String, new: String)

    @Query("UPDATE Product SET alias = :alias WHERE id = :productId")
    suspend fun setProductAlias(productId: Int, alias: String)

    @Query("UPDATE Product SET categoryId = :categoryId WHERE alias = :alias")
    suspend fun setProductsCategory(alias: String, categoryId: Int)

    /**
     * Moves every product of alias [old] to [new] (an existing alias, to merge both
     * groups, or a new name) in [categoryId]; [promotedProductId] is a product without
     * alias called [new] that joins the group.
     */
    @Transaction
    suspend fun rename(old: String, new: String, categoryId: Int, promotedProductId: Int?) {
        upsert(ProductAlias(new, categoryId))
        moveProducts(old, new)
        promotedProductId?.let { setProductAlias(it, new) }
        setProductsCategory(new, categoryId)
        deleteUnused()
    }
}
