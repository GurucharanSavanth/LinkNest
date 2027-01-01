package com.linknest.core.data.usecase

import com.linknest.core.common.time.TimeProvider
import com.linknest.core.data.model.WebsiteHealthCandidate
import com.linknest.core.data.model.WebsiteHealthUpdate
import com.linknest.core.data.repository.WebsiteRepository
import com.linknest.core.model.WebsiteListItem
import com.linknest.core.network.UrlHealthMonitor
import javax.inject.Inject

class GetWebsiteUseCase @Inject constructor(
    private val websiteRepository: WebsiteRepository,
) {
    suspend operator fun invoke(websiteId: Long): WebsiteListItem? =
        websiteRepository.getWebsiteById(websiteId)
}

class GetAllWebsiteItemsUseCase @Inject constructor(
    private val websiteRepository: WebsiteRepository,
) {
    suspend operator fun invoke(): List<WebsiteListItem> =
        websiteRepository.getAllWebsiteItems()
}

class CheckWebsiteHealthUseCase @Inject constructor(
    private val urlHealthMonitor: UrlHealthMonitor,
    private val timeProvider: TimeProvider,
) {
    suspend operator fun invoke(candidate: WebsiteHealthCandidate): WebsiteHealthUpdate = WebsiteHealthUpdate(
        websiteId = candidate.websiteId,
        status = urlHealthMonitor.probe(candidate.normalizedUrl),
        checkedAt = timeProvider.now(),
    )
}
