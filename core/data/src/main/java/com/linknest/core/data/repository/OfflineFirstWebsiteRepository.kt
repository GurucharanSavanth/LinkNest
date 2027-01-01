package com.linknest.core.data.repository

import androidx.room.withTransaction
import com.linknest.core.common.coroutine.DefaultDispatcher
import com.linknest.core.common.time.TimeProvider
import com.linknest.core.data.mapper.asWebsiteListItem
import com.linknest.core.data.model.PersistWebsiteRequest
import com.linknest.core.data.model.PersistedIconCache
import com.linknest.core.data.model.WebsiteHealthCandidate
import com.linknest.core.data.model.WebsiteHealthUpdate
import com.linknest.core.data.model.isPlaceholderTitle
import com.linknest.core.database.LinkNestDatabase
import com.linknest.core.database.dao.IconCacheDao
import com.linknest.core.database.dao.TagDao
import com.linknest.core.database.dao.WebsiteDao
import com.linknest.core.database.entity.IconCacheEntity
import com.linknest.core.database.entity.WebsiteEntryEntity
import com.linknest.core.database.entity.WebsiteTagCrossRefEntity
import com.linknest.core.model.DuplicateCheckResult
import com.linknest.core.model.DuplicateMatch
import com.linknest.core.model.DuplicateMatchType
import com.linknest.core.model.HealthStatus
import com.linknest.core.model.IconSource
import com.linknest.core.model.WebsiteListItem
import com.linknest.core.model.WidgetLink
import com.linknest.core.network.UrlMetadataFetcher
import com.linknest.core.network.model.MetadataResult
import com.linknest.core.network.model.NormalizedUrl
import java.net.URI
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class OfflineFirstWebsiteRepository @Inject constructor(
    private val database: LinkNestDatabase,
    private val websiteDao: WebsiteDao,
    private val iconCacheDao: IconCacheDao,
    private val tagDao: TagDao,
    private val metadataFetcher: UrlMetadataFetcher,
    private val timeProvider: TimeProvider,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : WebsiteRepository {
    override suspend fun getNextSortOrder(categoryId: Long): Int =
        websiteDao.maxSortOrderInCategory(categoryId) + 1

    override suspend fun addWebsite(request: PersistWebsiteRequest): Long =
        database.withTransaction {
            val persistedWebsiteId = if (request.existingWebsiteId != null) {
                val existing = websiteDao.getWebsiteById(request.existingWebsiteId)
                    ?: error("Website no longer exists.")
                // A new URL is unchecked and must not receive the result of a probe of the old one.
                val sameUrl = existing.normalizedUrl == request.normalizedUrl
                websiteDao.updateWebsite(
                    existing.copy(
                        categoryId = request.categoryId,
                        title = request.title,
                        canonicalUrl = request.canonicalUrl,
                        finalUrl = request.finalUrl,
                        normalizedUrl = request.normalizedUrl,
                        domain = request.domain,
                        ogImageUrl = request.ogImageUrl,
                        faviconUrl = request.faviconUrl,
                        chosenIconSource = request.chosenIconSource,
                        customIconUri = request.customIconUri,
                        emojiIcon = request.emojiIcon,
                        tileSizeDp = request.tileSizeDp,
                        sortOrder = request.sortOrder,
                        isPinned = request.isPinned,
                        lastCheckedAt = existing.lastCheckedAt.takeIf { sameUrl },
                        healthStatus = if (sameUrl) existing.healthStatus else HealthStatus.UNKNOWN,
                        healthCheckClaimed = existing.healthCheckClaimed && sameUrl,
                        note = request.note,
                        reasonSaved = request.reasonSaved,
                        priority = request.priority,
                        followUpStatus = request.followUpStatus,
                        revisitAt = request.revisitAt,
                        sourceLabel = request.sourceLabel,
                        customLabel = request.customLabel,
                        updatedAt = request.updatedAt,
                    ),
                )
                // Another site must not keep the old site's icon; a new path on the same site may.
                if (request.iconCache == null && existing.domain != request.domain &&
                    request.chosenIconSource != IconSource.CUSTOM
                ) {
                    iconCacheDao.deleteByWebsiteId(existing.id)
                }
                request.existingWebsiteId
            } else {
                websiteDao.insertWebsite(
                    WebsiteEntryEntity(
                        categoryId = request.categoryId,
                        title = request.title,
                        canonicalUrl = request.canonicalUrl,
                        finalUrl = request.finalUrl,
                        normalizedUrl = request.normalizedUrl,
                        domain = request.domain,
                        ogImageUrl = request.ogImageUrl,
                        faviconUrl = request.faviconUrl,
                        chosenIconSource = request.chosenIconSource,
                        customIconUri = request.customIconUri,
                        emojiIcon = request.emojiIcon,
                        tileSizeDp = request.tileSizeDp,
                        sortOrder = request.sortOrder,
                        isPinned = request.isPinned,
                        openCount = 0,
                        lastOpenedAt = null,
                        lastCheckedAt = null,
                        healthStatus = HealthStatus.UNKNOWN,
                        note = request.note,
                        reasonSaved = request.reasonSaved,
                        priority = request.priority,
                        followUpStatus = request.followUpStatus,
                        revisitAt = request.revisitAt,
                        sourceLabel = request.sourceLabel,
                        customLabel = request.customLabel,
                        createdAt = request.createdAt,
                        updatedAt = request.updatedAt,
                    ),
                )
            }

            tagDao.deleteTagsForWebsite(persistedWebsiteId)
            if (request.tagIds.isNotEmpty()) {
                tagDao.insertCrossRefs(
                    request.tagIds.map { tagId ->
                        WebsiteTagCrossRefEntity(
                            websiteId = persistedWebsiteId,
                            tagId = tagId,
                        )
                    },
                )
            }

            request.iconCache?.let { cache -> iconCacheDao.upsertIconCache(cache.asEntity(persistedWebsiteId)) }

            persistedWebsiteId
        }

    override suspend fun getAllWebsiteItems(): List<WebsiteListItem> = withContext(defaultDispatcher) {
        val entries = websiteDao.getAllWebsites()
        val icons = iconCacheDao.getAll().associateBy { it.websiteId }
        val tags = tagDao.getAllTags().associateBy { it.id }
        val assignments = tagDao.getAllCrossRefs().groupBy { it.websiteId }
        entries.map { entry ->
            entry.asWebsiteListItem(
                cachedIconUri = icons[entry.id]?.localUri,
                tagNames = assignments[entry.id].orEmpty().mapNotNull { tags[it.tagId]?.name },
            )
        }
    }

    override suspend fun getWebsiteById(websiteId: Long): WebsiteListItem? {
        val website = websiteDao.getWebsiteById(websiteId) ?: return null
        return website.asWebsiteListItem(
            cachedIconUri = iconCacheDao.getByWebsiteId(websiteId)?.localUri,
            tagNames = tagDao.getTagNamesForWebsite(websiteId),
        )
    }

    override suspend fun getHealthCheckCandidates(
        staleBefore: Long,
        limit: Int,
    ): List<WebsiteHealthCandidate> = database.withTransaction {
        // Claimed rows stay candidates, or a cancelled run would strand them.
        websiteDao.getEntriesForHealthCheck(staleBefore = staleBefore, limit = limit).also { entries ->
            if (entries.isNotEmpty()) websiteDao.claimForHealthCheck(entries.map { it.id })
        }
    }.map { entry ->
        WebsiteHealthCandidate(
            websiteId = entry.id,
            normalizedUrl = entry.normalizedUrl,
            domain = entry.domain,
            title = entry.title,
        )
    }

    override suspend fun updateHealthStatuses(updates: List<WebsiteHealthUpdate>) {
        database.withTransaction {
            updates.forEach { update ->
                websiteDao.updateHealthStatus(
                    websiteId = update.websiteId,
                    healthStatus = update.status,
                    lastCheckedAt = update.checkedAt,
                    updatedAt = update.checkedAt,
                )
            }
        }
    }

    override suspend fun trackOpen(websiteId: Long) {
        val now = timeProvider.now()
        websiteDao.incrementOpenCount(
            websiteId = websiteId,
            openedAt = now,
            updatedAt = now,
        )
    }

    override suspend fun reorderWebsites(categoryId: Long, orderedIds: List<Long>) {
        val now = timeProvider.now()
        database.withTransaction {
            orderedIds.forEachIndexed { index, websiteId ->
                websiteDao.updateSortOrder(
                    websiteId = websiteId,
                    categoryId = categoryId,
                    sortOrder = index,
                    updatedAt = now,
                )
            }
        }
    }

    override suspend fun moveWebsiteToCategory(websiteId: Long, targetCategoryId: Long) {
        database.withTransaction {
            val existing = websiteDao.getWebsiteById(websiteId) ?: error("Website no longer exists.")
            if (existing.categoryId != targetCategoryId) {
                websiteDao.updateSortOrder(
                    websiteId = websiteId,
                    categoryId = targetCategoryId,
                    sortOrder = getNextSortOrder(targetCategoryId),
                    updatedAt = timeProvider.now(),
                )
            }
        }
    }

    override suspend fun deleteWebsite(websiteId: Long) {
        database.withTransaction {
            iconCacheDao.deleteByWebsiteId(websiteId)
            tagDao.deleteTagsForWebsite(websiteId)
            websiteDao.deleteWebsite(websiteId)
        }
    }

    override suspend fun setPinned(websiteId: Long, pinned: Boolean) {
        websiteDao.updatePinned(
            websiteId = websiteId,
            pinned = pinned,
            updatedAt = timeProvider.now(),
        )
    }

    override suspend fun refreshStaleMetadata(staleBefore: Long, limit: Int): List<Long> =
        refreshStaleMetadata(staleBefore, limit, metadataFetcher::fetch)

    internal suspend fun refreshStaleMetadata(
        staleBefore: Long,
        limit: Int,
        fetchMetadata: suspend (NormalizedUrl) -> MetadataResult,
    ): List<Long> {
        val entries = websiteDao.getEntriesNeedingMetadataRefresh(
            staleBefore = staleBefore,
            limit = limit,
        )

        entries.forEach { entry ->
            currentCoroutineContext().ensureActive()
            val refreshed = fetchMetadata(
                NormalizedUrl(
                    rawInput = entry.normalizedUrl,
                    normalizedUrl = entry.normalizedUrl,
                    host = runCatching { URI(entry.normalizedUrl).host.orEmpty() }.getOrDefault(entry.domain),
                    domain = entry.domain,
                ),
            )
            // GENERATED means the page could not be read, so there is nothing to store.
            if (refreshed.chosenIconSource == IconSource.GENERATED) return@forEach

            database.withTransaction {
                val current = websiteDao.getWebsiteById(entry.id) ?: return@withTransaction
                // A concurrent edit, delete, or restore must not receive this older request's result.
                // Opening, pinning, moving or probing it meanwhile changes nothing that is written here.
                val unchanged = entry == current.copy(
                    lastCheckedAt = entry.lastCheckedAt,
                    healthStatus = entry.healthStatus,
                    healthCheckClaimed = entry.healthCheckClaimed,
                    openCount = entry.openCount,
                    lastOpenedAt = entry.lastOpenedAt,
                    isPinned = entry.isPinned,
                    categoryId = entry.categoryId,
                    sortOrder = entry.sortOrder,
                    updatedAt = entry.updatedAt,
                )
                if (!unchanged) return@withTransaction
                websiteDao.updateWebsite(
                    current.copy(
                        title = if (isPlaceholderTitle(current.title, current.domain)) refreshed.title else current.title,
                        canonicalUrl = refreshed.canonicalUrl,
                        finalUrl = refreshed.finalUrl,
                        ogImageUrl = refreshed.ogImageUrl,
                        faviconUrl = refreshed.faviconUrl,
                        chosenIconSource = if (current.hasPersonalIcon) current.chosenIconSource else refreshed.chosenIconSource,
                        updatedAt = timeProvider.now(),
                    ),
                )
            }
        }

        return entries.map { it.id }
    }

    override suspend fun saveFetchedIcon(
        website: WebsiteListItem,
        source: IconSource,
        cache: PersistedIconCache?,
    ) {
        database.withTransaction {
            // The link may have been edited, deleted or restored while its icon was downloading.
            val current = websiteDao.getWebsiteById(website.id) ?: return@withTransaction
            if (current.normalizedUrl != website.normalizedUrl) return@withTransaction
            if (iconCacheDao.getByWebsiteId(current.id) != null) return@withTransaction

            val now = timeProvider.now()
            val attempt = cache ?: PersistedIconCache(
                sourceUrl = null,
                localUri = null,
                contentHash = null,
                mimeType = null,
                fetchedAt = now,
                updatedAt = now,
            )
            iconCacheDao.upsertIconCache(attempt.asEntity(current.id))
            if (cache != null && !current.hasPersonalIcon) {
                websiteDao.updateWebsite(current.copy(chosenIconSource = source, updatedAt = now))
            }
        }
    }

    override suspend fun findDuplicates(
        normalizedUrl: String,
        finalUrl: String?,
        domain: String,
        title: String,
        excludeWebsiteId: Long?,
    ): DuplicateCheckResult {
        val matches = websiteDao.findDuplicateCandidates(
            normalizedUrl = normalizedUrl,
            finalUrl = finalUrl,
            domain = domain,
            title = title,
            excludeId = excludeWebsiteId,
        ).map { row ->
            DuplicateMatch(
                websiteId = row.websiteId,
                type = when {
                    row.normalizedUrl == normalizedUrl && row.finalUrl == finalUrl -> DuplicateMatchType.EXACT_URL
                    row.normalizedUrl == normalizedUrl -> DuplicateMatchType.NORMALIZED_URL
                    !finalUrl.isNullOrBlank() && row.finalUrl == finalUrl -> DuplicateMatchType.REDIRECTED_URL
                    row.domain == domain && row.title.equals(title, ignoreCase = true) -> DuplicateMatchType.TITLE_DOMAIN
                    else -> DuplicateMatchType.EFFECTIVE_DESTINATION
                },
                title = row.title,
                normalizedUrl = row.normalizedUrl,
                categoryId = row.categoryId,
                categoryName = row.categoryName,
            )
        }.sortedBy { it.type }
        return DuplicateCheckResult(
            hasDuplicates = matches.isNotEmpty(),
            matches = matches,
        )
    }

    override suspend fun getPinnedLinks(limit: Int): List<WidgetLink> = websiteDao.getPinnedLinks(limit)

    override suspend fun getRecentLinks(limit: Int): List<WidgetLink> = websiteDao.getRecentLinks(limit)

    private val WebsiteEntryEntity.hasPersonalIcon: Boolean
        get() = chosenIconSource == IconSource.CUSTOM || chosenIconSource == IconSource.EMOJI

    private fun PersistedIconCache.asEntity(websiteId: Long): IconCacheEntity = IconCacheEntity(
        websiteId = websiteId,
        sourceUrl = sourceUrl,
        localUri = localUri,
        contentHash = contentHash,
        mimeType = mimeType,
        etag = null,
        fetchedAt = fetchedAt,
        updatedAt = updatedAt,
    )
}
