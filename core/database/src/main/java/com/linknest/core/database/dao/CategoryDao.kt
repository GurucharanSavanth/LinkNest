package com.linknest.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.linknest.core.database.entity.CategoryEntity
import com.linknest.core.database.model.CategoryWithWebsitesEntity
import com.linknest.core.model.IconType
import com.linknest.core.model.WidgetLink
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories WHERE is_archived = 1 ORDER BY name COLLATE NOCASE")
    fun observeArchivedCategories(): Flow<List<CategoryEntity>>

    @Transaction
    @Query(
        """
        SELECT * FROM categories
        WHERE is_archived = 0
        ORDER BY sort_order ASC, name COLLATE NOCASE ASC
        """,
    )
    fun observeCategoryWithWebsites(): Flow<List<CategoryWithWebsitesEntity>>

    @Query(
        """
        SELECT * FROM categories
        WHERE is_archived = 0
        ORDER BY sort_order ASC, name COLLATE NOCASE ASC
        """,
    )
    fun observeCategories(): Flow<List<CategoryEntity>>

    @Query(
        """
        SELECT * FROM categories
        WHERE is_archived = 0
        ORDER BY sort_order ASC, name COLLATE NOCASE ASC
        """,
    )
    suspend fun getActiveCategories(): List<CategoryEntity>

    @Query(
        """
        SELECT * FROM categories
        WHERE is_archived = 0
          AND EXISTS (SELECT 1 FROM website_entries WHERE website_entries.category_id = categories.id)
        ORDER BY sort_order ASC, name COLLATE NOCASE ASC
        LIMIT 1
        """,
    )
    suspend fun getFirstCategoryWithLinks(): CategoryEntity?

    @Query(
        """
        SELECT id AS websiteId, title, normalized_url AS normalizedUrl
        FROM website_entries
        WHERE category_id = :categoryId
        ORDER BY sort_order ASC, title COLLATE NOCASE ASC
        LIMIT :limit
        """,
    )
    suspend fun getCategoryLinks(categoryId: Long, limit: Int): List<WidgetLink>

    @Query(
        """
        SELECT * FROM categories
        ORDER BY sort_order ASC, name COLLATE NOCASE ASC
        """,
    )
    suspend fun getAllCategories(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :categoryId LIMIT 1")
    suspend fun getCategoryById(categoryId: Long): CategoryEntity?

    /** Case-sensitive, exactly like the unique index on the name. */
    @Query("SELECT * FROM categories WHERE name = :name LIMIT 1")
    suspend fun getCategoryByName(name: String): CategoryEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCategory(entity: CategoryEntity): Long

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun countCategories(): Int

    @Query("SELECT COALESCE(MAX(sort_order), -1) FROM categories")
    suspend fun maxSortOrder(): Int

    @Query(
        """
        UPDATE categories
        SET sort_order = :sortOrder,
            updated_at = :updatedAt
        WHERE id = :categoryId
        """,
    )
    suspend fun updateSortOrder(
        categoryId: Long,
        sortOrder: Int,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE categories
        SET name = :name,
            color_hex = :colorHex,
            icon_type = :iconType,
            icon_value = :iconValue,
            updated_at = :updatedAt
        WHERE id = :categoryId
        """,
    )
    suspend fun updateCategory(
        categoryId: Long,
        name: String,
        colorHex: String,
        iconType: IconType,
        iconValue: String?,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE categories
        SET is_archived = :archived,
            updated_at = :updatedAt
        WHERE id = :categoryId
        """,
    )
    suspend fun setArchived(
        categoryId: Long,
        archived: Boolean,
        updatedAt: Long,
    )

    @Query("DELETE FROM categories WHERE id = :categoryId")
    suspend fun deleteCategory(categoryId: Long)

    @Query("DELETE FROM categories")
    suspend fun deleteAllCategories()

    @Query(
        """
        UPDATE categories
        SET is_collapsed = CASE WHEN is_collapsed = 1 THEN 0 ELSE 1 END,
            updated_at = :updatedAt
        WHERE id = :categoryId
        """,
    )
    suspend fun toggleCollapsed(categoryId: Long, updatedAt: Long)
}
