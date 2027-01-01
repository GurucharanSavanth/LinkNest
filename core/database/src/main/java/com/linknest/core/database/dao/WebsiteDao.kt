package com.linknest.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.linknest.core.database.entity.WebsiteEntryEntity
import com.linknest.core.database.model.DuplicateWebsiteRow
import com.linknest.core.model.HealthStatus
import com.linknest.core.model.WidgetLink

@Dao
interface WebsiteDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertWebsite(entity: WebsiteEntryEntity): Long

    @Update
    suspend fun updateWebsite(entity: WebsiteEntryEntity)

    @Query("SELECT * FROM website_entries WHERE id = :websiteId LIMIT 1")
    suspend fun getWebsiteById(websiteId: Long): WebsiteEntryEntity?

    @Query("SELECT * FROM website_entries ORDER BY created_at ASC")
    suspend fun getAllWebsites(): List<WebsiteEntryEntity>

    @Query(
        """
        SELECT w.id AS websiteId, w.title AS title, w.normalized_url AS normalizedUrl
        FROM website_entries w
        INNER JOIN categories c ON c.id = w.category_id
        WHERE c.is_archived = 0
          AND w.is_pinned = 1
        ORDER BY w.open_count DESC, c.sort_order ASC, w.sort_order ASC
        LIMIT :limit
        """,
    )
    suspend fun getPinnedLinks(limit: Int): List<WidgetLink>

    @Query(
        """
        SELECT w.id AS websiteId, w.title AS title, w.normalized_url AS normalizedUrl
        FROM website_entries w
        INNER JOIN categories c ON c.id = w.category_id
        WHERE c.is_archived = 0
          AND w.last_opened_at IS NOT NULL
        ORDER BY w.last_opened_at DESC
        LIMIT :limit
        """,
    )
    suspend fun getRecentLinks(limit: Int): List<WidgetLink>

    @Query("SELECT COALESCE(MAX(sort_order), -1) FROM website_entries WHERE category_id = :categoryId")
    suspend fun maxSortOrderInCategory(categoryId: Long): Int

    /** An icon_cache row, even one without a file, means the link already had its one attempt. */
    @Query(
        """
        SELECT * FROM website_entries
        WHERE updated_at < :staleBefore
          AND NOT EXISTS (SELECT 1 FROM icon_cache WHERE icon_cache.website_id = website_entries.id)
        ORDER BY updated_at ASC
        LIMIT :limit
        """,
    )
    suspend fun getEntriesNeedingMetadataRefresh(
        staleBefore: Long,
        limit: Int,
    ): List<WebsiteEntryEntity>

    @Query(
        """
        SELECT * FROM website_entries
        WHERE (
                last_checked_at IS NULL
                OR last_checked_at < :staleBefore
                OR health_status IN ('UNKNOWN', 'TIMEOUT', 'REDIRECTED', 'BLOCKED', 'LOGIN_REQUIRED', 'DNS_FAILED', 'SSL_ISSUE')
            )
            AND normalized_url LIKE 'https://%'
            AND category_id IN (SELECT id FROM categories WHERE is_archived = 0)
        ORDER BY COALESCE(last_checked_at, 0) ASC
        LIMIT :limit
        """,
    )
    suspend fun getEntriesForHealthCheck(
        staleBefore: Long,
        limit: Int,
    ): List<WebsiteEntryEntity>

    @Query("UPDATE website_entries SET health_check_claimed = 1 WHERE id IN (:websiteIds)")
    suspend fun claimForHealthCheck(websiteIds: List<Long>)

    /** Writes only to a row that is still claimed, see [WebsiteEntryEntity.healthCheckClaimed]. */
    @Query(
        """
        UPDATE website_entries
        SET health_status = :healthStatus,
            last_checked_at = :lastCheckedAt,
            health_check_claimed = 0,
            updated_at = :updatedAt
        WHERE id = :websiteId
          AND health_check_claimed = 1
        """,
    )
    suspend fun updateHealthStatus(
        websiteId: Long,
        healthStatus: HealthStatus,
        lastCheckedAt: Long,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE website_entries
        SET open_count = open_count + 1,
            last_opened_at = :openedAt,
            updated_at = :updatedAt
        WHERE id = :websiteId
        """,
    )
    suspend fun incrementOpenCount(
        websiteId: Long,
        openedAt: Long,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE website_entries
        SET sort_order = :sortOrder,
            category_id = :categoryId,
            updated_at = :updatedAt
        WHERE id = :websiteId
        """,
    )
    suspend fun updateSortOrder(
        websiteId: Long,
        categoryId: Long,
        sortOrder: Int,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE website_entries
        SET is_pinned = :pinned,
            updated_at = :updatedAt
        WHERE id = :websiteId
        """,
    )
    suspend fun updatePinned(
        websiteId: Long,
        pinned: Boolean,
        updatedAt: Long,
    )

    @Query("DELETE FROM website_entries WHERE id = :websiteId")
    suspend fun deleteWebsite(websiteId: Long)

    @Query("DELETE FROM website_entries")
    suspend fun deleteAllWebsites()

    /** A title that only repeats the domain is a placeholder, so it identifies nothing. */
    @Query(
        """
        SELECT
            w.id AS websiteId,
            w.category_id AS categoryId,
            c.name AS categoryName,
            w.title AS title,
            w.normalized_url AS normalizedUrl,
            w.final_url AS finalUrl,
            w.domain AS domain
        FROM website_entries w
        INNER JOIN categories c ON c.id = w.category_id
        WHERE (:excludeId IS NULL OR w.id != :excludeId)
          AND (
              w.normalized_url = :normalizedUrl
           OR (:finalUrl IS NOT NULL AND (
                w.final_url = :finalUrl OR
                w.canonical_url = :finalUrl OR
                w.normalized_url = :finalUrl
           ))
           OR (
                w.domain = :domain
                AND LOWER(w.title) = LOWER(:title)
                AND LOWER(:title) != LOWER(:domain)
           )
          )
        ORDER BY (w.normalized_url = :normalizedUrl) DESC, w.id DESC
        LIMIT 12
        """,
    )
    suspend fun findDuplicateCandidates(
        normalizedUrl: String,
        finalUrl: String?,
        domain: String,
        title: String,
        excludeId: Long? = null,
    ): List<DuplicateWebsiteRow>
}
