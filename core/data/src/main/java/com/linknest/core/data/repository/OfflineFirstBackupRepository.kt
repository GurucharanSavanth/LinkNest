package com.linknest.core.data.repository

import androidx.room.withTransaction
import com.linknest.core.data.backup.BACKUP_SCHEMA_VERSION
import com.linknest.core.data.backup.BackupMediaStore
import com.linknest.core.data.backup.BackupFileManager
import com.linknest.core.data.backup.BackupSerializer
import com.linknest.core.data.backup.validateBackup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.linknest.core.data.model.BackupCategory
import com.linknest.core.data.model.BackupIntegrityEvent
import com.linknest.core.data.model.BackupPreferences
import com.linknest.core.data.model.BackupRecentQuery
import com.linknest.core.data.model.BackupSavedFilter
import com.linknest.core.data.model.BackupSnapshot
import com.linknest.core.data.model.BackupTag
import com.linknest.core.data.model.BackupWebsite
import com.linknest.core.data.model.BackupWebsiteTag
import com.linknest.core.data.model.DomainCategoryMapping
import com.linknest.core.data.model.ImportSummary
import com.linknest.core.datastore.LinkNestPreferencesDataSource
import com.linknest.core.database.LinkNestDatabase
import com.linknest.core.database.dao.CategoryDao
import com.linknest.core.database.dao.DomainCategoryMappingDao
import com.linknest.core.database.dao.IconCacheDao
import com.linknest.core.database.dao.IntegrityEventDao
import com.linknest.core.database.dao.RecentQueryDao
import com.linknest.core.database.dao.SavedFilterDao
import com.linknest.core.database.dao.TagDao
import com.linknest.core.database.dao.WebsiteDao
import com.linknest.core.database.entity.CategoryEntity
import com.linknest.core.database.entity.DomainCategoryMappingEntity
import com.linknest.core.database.entity.IntegrityEventEntity
import com.linknest.core.database.entity.RecentQueryEntity
import com.linknest.core.database.entity.SavedFilterEntity
import com.linknest.core.database.entity.TagEntity
import com.linknest.core.database.entity.WebsiteEntryEntity
import com.linknest.core.database.entity.WebsiteTagCrossRefEntity
import com.linknest.core.model.LayoutMode
import com.linknest.core.model.TileDensityMode
import com.linknest.core.model.UserPreferences
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.flow.first

class BackupRestoreException(message: String, cause: Throwable? = null) : Exception(message, cause)

class OfflineFirstBackupRepository @Inject constructor(
    private val database: LinkNestDatabase,
    private val categoryDao: CategoryDao,
    private val websiteDao: WebsiteDao,
    private val tagDao: TagDao,
    private val mappingDao: DomainCategoryMappingDao,
    private val iconCacheDao: IconCacheDao,
    private val savedFilterDao: SavedFilterDao,
    private val integrityEventDao: IntegrityEventDao,
    private val recentQueryDao: RecentQueryDao,
    private val preferencesDataSource: LinkNestPreferencesDataSource,
    private val backupMediaStore: BackupMediaStore,
    private val backupFileManager: BackupFileManager,
) : BackupRepository {
    private val backupMutex = Mutex()

    override suspend fun exportSnapshot(): BackupSnapshot = backupMutex.withLock {
        val preferences = preferencesDataSource.userPreferences.first()
        val snapshot = database.withTransaction { readLibrary(preferences) }
        removeUnreferencedMedia(snapshot.websites.map { it.customIconUri })
        backupMediaStore.attach(snapshot)
    }

    /** Call inside a transaction, so all tables belong to the same moment. */
    private suspend fun readLibrary(preferences: UserPreferences): BackupSnapshot {
        val categories = categoryDao.getAllCategories()
        val websites = websiteDao.getAllWebsites()
        val tags = tagDao.getAllTags()
        val crossRefs = tagDao.getAllCrossRefs()
        val mappings = mappingDao.getAllMappings()
        val savedFilters = savedFilterDao.getSavedFilters()
        val events = integrityEventDao.getAllEvents()
        val recentQueries = recentQueryDao.getAllRecentQueries()

        return BackupSnapshot(
            schemaVersion = BACKUP_SCHEMA_VERSION,
            appVersion = backupFileManager.appVersion,
            exportedAt = System.currentTimeMillis(),
            categories = categories.map { entity ->
                BackupCategory(
                    id = entity.id,
                    name = entity.name,
                    colorHex = entity.colorHex,
                    iconType = entity.iconType,
                    iconValue = entity.iconValue,
                    sortOrder = entity.sortOrder,
                    isCollapsed = entity.isCollapsed,
                    isArchived = entity.isArchived,
                    createdAt = entity.createdAt,
                    updatedAt = entity.updatedAt,
                )
            },
            websites = websites.map { entity ->
                BackupWebsite(
                    id = entity.id,
                    categoryId = entity.categoryId,
                    title = entity.title,
                    canonicalUrl = entity.canonicalUrl,
                    finalUrl = entity.finalUrl,
                    normalizedUrl = entity.normalizedUrl,
                    domain = entity.domain,
                    ogImageUrl = entity.ogImageUrl,
                    faviconUrl = entity.faviconUrl,
                    chosenIconSource = entity.chosenIconSource,
                    customIconUri = entity.customIconUri,
                    emojiIcon = entity.emojiIcon,
                    tileSizeDp = entity.tileSizeDp,
                    sortOrder = entity.sortOrder,
                    isPinned = entity.isPinned,
                    openCount = entity.openCount,
                    lastOpenedAt = entity.lastOpenedAt,
                    lastCheckedAt = entity.lastCheckedAt,
                    healthStatus = entity.healthStatus,
                    note = entity.note,
                    reasonSaved = entity.reasonSaved,
                    priority = entity.priority,
                    followUpStatus = entity.followUpStatus,
                    revisitAt = entity.revisitAt,
                    sourceLabel = entity.sourceLabel,
                    customLabel = entity.customLabel,
                    createdAt = entity.createdAt,
                    updatedAt = entity.updatedAt,
                )
            },
            tags = tags.map { entity -> BackupTag(id = entity.id, name = entity.name) },
            websiteTags = crossRefs.map { crossRef ->
                BackupWebsiteTag(
                    websiteId = crossRef.websiteId,
                    tagId = crossRef.tagId,
                )
            },
            mappings = mappings.map { entity ->
                DomainCategoryMapping(
                    domain = entity.domain,
                    categoryId = entity.categoryId,
                    usageCount = entity.usageCount,
                    lastUsedAt = entity.lastUsedAt,
                )
            },
            savedFilters = savedFilters.map { filter ->
                BackupSavedFilter(
                    id = filter.id,
                    name = filter.name,
                    specJson = filter.specJson,
                    createdAt = filter.createdAt,
                    updatedAt = filter.updatedAt,
                )
            },
            events = events.map { event ->
                BackupIntegrityEvent(
                    id = event.id,
                    type = event.type,
                    title = event.title,
                    summary = event.summary,
                    successful = event.successful,
                    createdAt = event.createdAt,
                )
            },
            recentQueries = recentQueries.map { recentQuery ->
                BackupRecentQuery(
                    id = recentQuery.id,
                    query = recentQuery.query,
                    useCount = recentQuery.useCount,
                    lastUsedAt = recentQuery.lastUsedAt,
                )
            },
            preferences = BackupPreferences(
                layoutMode = preferences.layoutMode.name,
                tileSizeDp = preferences.tileSizeDp,
                tileDensityMode = preferences.tileDensityMode.name,
                backgroundHealthChecksEnabled = preferences.backgroundHealthChecksEnabled,
            ),
        )
    }

    override suspend fun importSnapshot(snapshot: BackupSnapshot): ImportSummary = backupMutex.withLock {
        validateBackup(snapshot)
        // Room returns from a cancelled transaction before it has ended, so it might still commit after the
        // recovery copy was discarded. A restore that has started therefore always runs to its end.
        withContext(NonCancellable) { replaceLibrary(snapshot) }
    }

    private suspend fun replaceLibrary(snapshot: BackupSnapshot): ImportSummary {
        val warnings = mutableListOf<String>()
        if (snapshot.schemaVersion < BACKUP_SCHEMA_VERSION) {
            warnings.add("Backup schema is older than current database; compatible restore was attempted.")
        }
        if (snapshot.omittedCustomImages > 0) warnings.add("${snapshot.omittedCustomImages} custom images were unavailable when exported.")
        if (snapshot.websites.any { it.customIconUri != null && it.customIconAssetId == null }) {
            warnings.add("Device-local images were omitted; remote icons can be fetched again.")
        }

        var recoveryCopy: File? = null
        try {
            val currentPreferences = preferencesDataSource.userPreferences.first()
            val assetUris = backupMediaStore.publish(snapshot)
            database.withTransaction {
                // In the same transaction as the replacement, so no other write can fall between copy and deletion.
                recoveryCopy = stageRecovery(backupMediaStore.attach(readLibrary(currentPreferences)))
                clearForRestore()
                restoreCategories(snapshot.categories)
                restoreTags(snapshot.tags)
                restoreWebsites(snapshot.websites, assetUris)
                restoreWebsiteTags(snapshot.websiteTags)
                restoreMappings(snapshot.mappings)
                restoreSavedFilters(snapshot.savedFilters)
                restoreEvents(snapshot.events)
                // Cache paths and content grants are local to the exporting installation.
                restoreRecentQueries(snapshot.recentQueries)
                // A row over Android's 2 MB cursor window can be written but never read again, not even to undo this
                // restore. Reading everything back here rolls such a restore back instead.
                readLibrary(currentPreferences)
            }
        } catch (failure: Exception) {
            recoveryCopy?.let(backupFileManager::discardRecovery)
            try { removeUnreferencedMedia(websiteDao.getAllWebsites().map { it.customIconUri }) }
            catch (cleanup: Exception) { failure.addSuppressed(cleanup) }
            if (failure is CancellationException) throw failure
            throw BackupRestoreException("${failure.message?.trimEnd('.') ?: "Restore failed"}. Original data was preserved.", failure)
        }

        // A third copy left behind only takes up space; the next restore removes it.
        runCatching { backupFileManager.pruneRecovery() }
        try { removeUnreferencedMedia(websiteDao.getAllWebsites().map { it.customIconUri }) }
        catch (failure: Exception) { warnings.add("Library replaced; temporary image cleanup needs retry: ${failure.message}") }

        snapshot.preferences?.let { preferences ->
            try {
                preferencesDataSource.replaceUserPreferences(preferences.toUserPreferences())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                warnings.add("Library replaced, but preferences could not be restored: ${e.message}")
            }
        } ?: warnings.add("Backup did not include preferences; existing preferences were preserved.")

        return ImportSummary(
            importedCategories = snapshot.categories.size,
            importedWebsites = snapshot.websites.size,
            warnings = warnings,
        )
    }

    /** Returns the new copy, or null when the newest kept copy already holds this library. */
    private fun stageRecovery(library: BackupSnapshot): File? = try {
        backupFileManager.stageRecovery(BackupSerializer().serialize(library))
    } catch (failure: Exception) {
        throw IOException("A copy of the current library could not be saved first: ${failure.message}", failure)
    }

    /** Deletes app-owned image files that neither a link nor the icon cache still references. */
    private suspend fun removeUnreferencedMedia(customIconUris: List<String?>) =
        backupMediaStore.removeUnreferenced((customIconUris + iconCacheDao.getAll().map { it.localUri }).filterNotNull().toSet())

    private suspend fun clearForRestore() {
        recentQueryDao.clearAll()
        integrityEventDao.deleteAllEvents()
        savedFilterDao.deleteAllSavedFilters()
        iconCacheDao.deleteAll()
        tagDao.deleteAllCrossRefs()
        mappingDao.deleteAllMappings()
        websiteDao.deleteAllWebsites()
        tagDao.deleteAllTags()
        categoryDao.deleteAllCategories()
    }

    private suspend fun restoreCategories(categories: List<BackupCategory>) {
        categories.sortedBy { it.id }.forEach { category ->
            categoryDao.insertCategory(
                CategoryEntity(
                    id = category.id,
                    name = category.name,
                    colorHex = category.colorHex,
                    iconType = category.iconType,
                    iconValue = category.iconValue,
                    sortOrder = category.sortOrder,
                    isCollapsed = category.isCollapsed,
                    isArchived = category.isArchived,
                    createdAt = category.createdAt,
                    updatedAt = category.updatedAt,
                ),
            )
        }
    }

    private suspend fun restoreTags(tags: List<BackupTag>) {
        tags.sortedBy { it.id }.forEach { tag ->
            tagDao.insertTag(TagEntity(id = tag.id, name = tag.name))
        }
    }

    private suspend fun restoreWebsites(websites: List<BackupWebsite>, assetUris: Map<String, String>) {
        websites.sortedBy { it.id }.forEach { website ->
            websiteDao.insertWebsite(
                WebsiteEntryEntity(
                    id = website.id,
                    categoryId = website.categoryId,
                    title = website.title,
                    canonicalUrl = website.canonicalUrl,
                    finalUrl = website.finalUrl,
                    normalizedUrl = website.normalizedUrl,
                    domain = website.domain,
                    ogImageUrl = website.ogImageUrl,
                    faviconUrl = website.faviconUrl,
                    chosenIconSource = website.chosenIconSource,
                    customIconUri = website.customIconAssetId?.let(assetUris::get),
                    emojiIcon = website.emojiIcon,
                    tileSizeDp = website.tileSizeDp,
                    sortOrder = website.sortOrder,
                    isPinned = website.isPinned,
                    openCount = website.openCount,
                    lastOpenedAt = website.lastOpenedAt,
                    lastCheckedAt = website.lastCheckedAt,
                    healthStatus = website.healthStatus,
                    note = website.note,
                    reasonSaved = website.reasonSaved,
                    priority = website.priority,
                    followUpStatus = website.followUpStatus,
                    revisitAt = website.revisitAt,
                    sourceLabel = website.sourceLabel,
                    customLabel = website.customLabel,
                    createdAt = website.createdAt,
                    updatedAt = website.updatedAt,
                ),
            )
        }
    }

    private suspend fun restoreWebsiteTags(websiteTags: List<BackupWebsiteTag>) {
        if (websiteTags.isNotEmpty()) {
            tagDao.insertCrossRefs(
                websiteTags.map { ref ->
                    WebsiteTagCrossRefEntity(
                        websiteId = ref.websiteId,
                        tagId = ref.tagId,
                    )
                },
            )
        }
    }

    private suspend fun restoreMappings(mappings: List<DomainCategoryMapping>) {
        mappings.forEach { mapping ->
            mappingDao.upsertMapping(
                DomainCategoryMappingEntity(
                    domain = mapping.domain,
                    categoryId = mapping.categoryId,
                    usageCount = mapping.usageCount,
                    lastUsedAt = mapping.lastUsedAt,
                ),
            )
        }
    }

    private suspend fun restoreSavedFilters(savedFilters: List<BackupSavedFilter>) {
        savedFilters.sortedBy { it.id }.forEach { filter ->
            savedFilterDao.insertSavedFilter(
                SavedFilterEntity(
                    id = filter.id,
                    name = filter.name,
                    specJson = filter.specJson,
                    createdAt = filter.createdAt,
                    updatedAt = filter.updatedAt,
                ),
            )
        }
    }

    private suspend fun restoreEvents(events: List<BackupIntegrityEvent>) {
        events.sortedBy { it.id }.forEach { event ->
            integrityEventDao.insertEvent(
                IntegrityEventEntity(
                    id = event.id,
                    type = event.type,
                    title = event.title,
                    summary = event.summary,
                    successful = event.successful,
                    createdAt = event.createdAt,
                ),
            )
        }
    }

    private suspend fun restoreRecentQueries(recentQueries: List<BackupRecentQuery>) {
        recentQueries.sortedBy { it.id }.forEach { recentQuery ->
            recentQueryDao.insertRecentQuery(
                RecentQueryEntity(
                    id = recentQuery.id,
                    query = recentQuery.query,
                    useCount = recentQuery.useCount,
                    lastUsedAt = recentQuery.lastUsedAt,
                ),
            )
        }
    }

    private fun BackupPreferences.toUserPreferences(): UserPreferences =
        UserPreferences(
            layoutMode = runCatching { LayoutMode.valueOf(layoutMode) }.getOrDefault(LayoutMode.LIST),
            tileSizeDp = tileSizeDp,
            tileDensityMode = runCatching { TileDensityMode.valueOf(tileDensityMode) }.getOrDefault(TileDensityMode.ADAPTIVE),
            backgroundHealthChecksEnabled = backgroundHealthChecksEnabled,
        )
}
