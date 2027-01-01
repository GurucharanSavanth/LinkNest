package com.linknest.core.data.usecase

import com.linknest.core.common.time.TimeProvider
import com.linknest.core.data.repository.WebsiteRepository
import com.linknest.core.data.storage.IconStorageManager
import com.linknest.core.model.WebsiteListItem
import com.linknest.core.network.model.MetadataResult
import javax.inject.Inject

/** Fills missing icons and placeholder titles. Every link gets one attempt, recorded as an icon_cache row. */
class RefreshWebsiteMetadataUseCase @Inject constructor(
    private val websiteRepository: WebsiteRepository,
    private val iconStorageManager: IconStorageManager,
    private val timeProvider: TimeProvider,
) {
    /** True when no link is left to try; false when the network went away first. */
    suspend operator fun invoke(isOnline: () -> Boolean): Boolean {
        val staleBefore = timeProvider.now()
        while (isOnline()) {
            // ponytail: one link per round checks the network before each link, but every round scans the
            // library. Use a batch if libraries grow far past 5,000 links.
            val id = websiteRepository.refreshStaleMetadata(staleBefore, limit = 1).firstOrNull() ?: return true
            val website = websiteRepository.getWebsiteById(id) ?: continue
            val (source, icon) = iconStorageManager.resolveIcon(website.asMetadataResult(), timeProvider.now())
            // Losing the network is not the link's fault; keep its one attempt for the next run.
            if (icon == null && !isOnline()) return false
            websiteRepository.saveFetchedIcon(website, source, icon)
        }
        return false
    }

    private fun WebsiteListItem.asMetadataResult(): MetadataResult = MetadataResult(
        title = title,
        canonicalUrl = canonicalUrl,
        finalUrl = finalUrl ?: normalizedUrl,
        domain = domain,
        ogImageUrl = ogImageUrl,
        faviconUrl = faviconUrl,
        chosenIconSource = chosenIconSource,
    )
}
