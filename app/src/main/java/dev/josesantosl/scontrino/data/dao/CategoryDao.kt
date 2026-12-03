package dev.josesantosl.scontrino.data.dao

import androidx.room.*
import dev.josesantosl.scontrino.data.model.Category

@Dao
interface CategoryDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(category: Category): Long

    @Update
    suspend fun update(category: Category)

    @Delete
    suspend fun delete(category: Category)

    /**
     * Most used first (number of items bought in each category), so that pickers start with
     * what this user buys; categories never used keep alphabetical order at the end.
     */
    @Query("""
    SELECT Category.* FROM Category
    LEFT JOIN Product ON Product.categoryId = Category.id
    LEFT JOIN Item ON Item.productId = Product.id
    GROUP BY Category.id
    ORDER BY COUNT(Item.id) DESC, Category.label ASC
""")
    suspend fun getAll(): List<Category>

    @Query("SELECT * FROM Category WHERE id = :id")
    suspend fun getById(id: Int): Category?

    @Query("SELECT * FROM Category WHERE isCustom = 1 ORDER BY label ASC")
    suspend fun getCustom(): List<Category>
}