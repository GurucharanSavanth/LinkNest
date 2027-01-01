package com.linknest.core.data.usecase

import com.linknest.core.data.model.CategoryUpsertRequest
import com.linknest.core.data.repository.CategoryRepository
import com.linknest.core.data.repository.DomainCategoryMappingRepository
import com.linknest.core.model.CategoryDraft
import com.linknest.core.model.CategorySuggestion
import com.linknest.core.model.SelectableCategory
import javax.inject.Inject

class SuggestCategoryUseCase @Inject constructor(
    private val mappingRepository: DomainCategoryMappingRepository,
) {
    suspend operator fun invoke(
        domain: String,
        contextHint: String? = null,
    ): CategorySuggestion? = mappingRepository.suggestCategory(
        domain = domain,
        contextHint = contextHint,
    )
}

class CreateCategoryUseCase @Inject constructor(
    private val categoryRepository: CategoryRepository,
) {
    suspend operator fun invoke(draft: CategoryDraft): SelectableCategory =
        categoryRepository.upsertCategory(
            CategoryUpsertRequest(
                name = draft.name,
                colorHex = draft.colorHex,
                iconType = draft.iconType,
                iconValue = draft.iconValue,
            ),
        )
}
