package com.linknest.core.data.usecase

import com.linknest.core.data.repository.CategoryRepository
import com.linknest.core.data.repository.WebsiteRepository
import com.linknest.core.model.CategoryWidgetSnapshot
import com.linknest.core.model.WidgetLink
import javax.inject.Inject

class GetRecentWidgetLinksUseCase @Inject constructor(
    private val websiteRepository: WebsiteRepository,
) {
    suspend operator fun invoke(limit: Int = 4): List<WidgetLink> = websiteRepository.getRecentLinks(limit)
}

class GetCategoryWidgetSnapshotUseCase @Inject constructor(
    private val categoryRepository: CategoryRepository,
) {
    suspend operator fun invoke(limit: Int = 4): CategoryWidgetSnapshot =
        categoryRepository.getFirstCategoryLinks(limit)
}
