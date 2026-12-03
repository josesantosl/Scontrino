package dev.josesantosl.scontrino.data.model

import androidx.annotation.StringRes
import androidx.room.PrimaryKey
import androidx.room.Entity
import dev.josesantosl.scontrino.data.repository.ProductRepository
import dev.josesantosl.scontrino.ui.viewmodel.CategoryMatcher

@Entity
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val label: String,
    val iconName: String,
    val color: Long,
    val isCustom: Boolean = false,
) {
    @StringRes
    fun getStringRes(): Int? = CategoryMatcher.getCategoryStringRes(label)
}

/**
 * The category with this [id], looked up by id (never by position: the list is ordered by
 * use and that order changes). Falls back to "other" if it is missing, null if neither is there.
 */
fun List<Category>.byIdOrOther(id: Int): Category? =
    find { it.id == id } ?: find { it.id == ProductRepository.OTHER_CATEGORY_ID }
