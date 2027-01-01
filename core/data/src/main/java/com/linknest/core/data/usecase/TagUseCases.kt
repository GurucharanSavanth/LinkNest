package com.linknest.core.data.usecase

import com.linknest.core.data.repository.TagRepository
import com.linknest.core.model.TagModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

class ObserveTagsUseCase @Inject constructor(
    private val tagRepository: TagRepository,
) {
    operator fun invoke(): Flow<List<TagModel>> = tagRepository.observeTags()
}
