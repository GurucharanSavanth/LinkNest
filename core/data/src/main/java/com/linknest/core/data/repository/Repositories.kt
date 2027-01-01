package com.linknest.core.data.repository

import com.linknest.core.data.model.BackupSnapshot
import com.linknest.core.data.model.CategoryUpsertRequest
import com.linknest.core.data.model.ImportSummary
import com.linknest.core.data.model.PersistWebsiteRequest
import com.linknest.core.data.model.PersistedIconCache
import com.linknest.core.data.model.WebsiteHealthCandidate
import com.linknest.core.data.model.WebsiteHealthUpdate
import com.linknest.core.model.CategorySuggestion
import com.linknest.core.model.CategoryWidgetSnapshot
import com.linknest.core.model.DashboardCategory
import com.linknest.core.model.DuplicateCheckResult
import com.linknest.core.model.IconSource
import com.linknest.core.model.LayoutMode
import com.linknest.core.model.RecentQuery
import com.linknest.core.model.SavedFilter
import com.linknest.core.model.SavedFilterSpec
import com.linknest.core.model.SelectableCategory
import com.linknest.core.model.TagModel
import com.linknest.core.model.TileDensityMode
import com.linknest.core.model.UserPreferences
import com.linknest.core.model.WebsiteListItem
import com.linknest.core.model.WidgetLink
import kotlinx.coroutines.flow.Flow

interface CategoryRepository {
    fun observeArchivedCategories(): Flow<List<SelectableCategory>>
    fun observeDashboardCategories(): Flow<List<DashboardCategory>>

    /** Creates the default category first when there is none, so a link can always be saved. */
    fun observeSelectableCategories(): Flow<List<SelectableCategory>>
    suspend fun getCategoryById(categoryId: Long): SelectableCategory?
    suspend fun seedDefaultCategoryIfEmpty()
    suspend fun toggleCollapsed(categoryId: Long)
    suspend fun reorderCategories(orderedIds: List<Long>)
    suspend fun upsertCategory(request: CategoryUpsertRequest): SelectableCategory
    suspend fun archiveCategory(categoryId: Long, archived: Boolean)
    suspend fun deleteCategory(categoryId: Long)
    suspend fun getFirstCategoryLinks(limit: Int): CategoryWidgetSnapshot
}

interface WebsiteRepository {
    suspend fun addWebsite(request: PersistWebsiteRequest): Long
    suspend fun getNextSortOrder(categoryId: Long): Int
    suspend fun getAllWebsiteItems(): List<WebsiteListItem>
    suspend fun getWebsiteById(websiteId: Long): WebsiteListItem?

    /** Claims the returned links; [updateHealthStatuses] skips a link that was edited or restored since. */
    suspend fun getHealthCheckCandidates(staleBefore: Long, limit: Int = 20): List<WebsiteHealthCandidate>
    suspend fun updateHealthStatuses(updates: List<WebsiteHealthUpdate>)
    suspend fun trackOpen(websiteId: Long)
    suspend fun reorderWebsites(categoryId: Long, orderedIds: List<Long>)
    suspend fun moveWebsiteToCategory(websiteId: Long, targetCategoryId: Long)
    suspend fun deleteWebsite(websiteId: Long)
    suspend fun setPinned(websiteId: Long, pinned: Boolean)

    /** Fetches metadata for links that never had an icon attempt and returns the ids it processed. */
    suspend fun refreshStaleMetadata(staleBefore: Long, limit: Int): List<Long>

    /** Ends the one attempt for [website]; a null [cache] records that there is no icon to show. */
    suspend fun saveFetchedIcon(website: WebsiteListItem, source: IconSource, cache: PersistedIconCache?)
    suspend fun findDuplicates(
        normalizedUrl: String,
        finalUrl: String?,
        domain: String,
        title: String,
        excludeWebsiteId: Long? = null,
    ): DuplicateCheckResult

    suspend fun getPinnedLinks(limit: Int): List<WidgetLink>
    suspend fun getRecentLinks(limit: Int): List<WidgetLink>
}

interface TagRepository {
    /** Only tags that a link uses, the most used first. */
    fun observeTags(): Flow<List<TagModel>>
    suspend fun ensureTags(names: List<String>): List<TagModel>
}

interface DomainCategoryMappingRepository {
    suspend fun suggestCategory(
        domain: String,
        contextHint: String? = null,
    ): CategorySuggestion?

    suspend fun recordUsage(
        domain: String,
        categoryId: Long,
    )
}

interface BackupRepository {
    suspend fun exportSnapshot(): BackupSnapshot

    /**
     * Replaces the library after keeping a verified copy of it. Once started it cannot be cancelled.
     * A [BackupRestoreException] means that nothing was changed.
     */
    suspend fun importSnapshot(snapshot: BackupSnapshot): ImportSummary
}

interface SavedFilterRepository {
    fun observeSavedFilters(): Flow<List<SavedFilter>>
    suspend fun saveFilter(name: String, spec: SavedFilterSpec): SavedFilter
    suspend fun deleteSavedFilter(filterId: Long)
}

interface RecentQueryRepository {
    fun observeRecentQueries(limit: Int = 8): Flow<List<RecentQuery>>
    suspend fun saveQuery(query: String)
    suspend fun clearRecentQueries()
}

interface UserPreferencesRepository {
    fun observeUserPreferences(): Flow<UserPreferences>
    suspend fun setLayoutMode(layoutMode: LayoutMode)
    suspend fun setTileDensityMode(tileDensityMode: TileDensityMode)
    suspend fun setBackgroundHealthChecksEnabled(enabled: Boolean)
    suspend fun setBackupFolderUri(uri: String?)
}
