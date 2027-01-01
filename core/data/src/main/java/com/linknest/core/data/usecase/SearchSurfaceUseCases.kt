package com.linknest.core.data.usecase

import com.linknest.core.data.repository.RecentQueryRepository
import com.linknest.core.model.RecentQuery
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

class SaveRecentQueryUseCase @Inject constructor(
    private val recentQueryRepository: RecentQueryRepository,
) {
    suspend operator fun invoke(query: String) {
        recentQueryRepository.saveQuery(query)
    }
}

class ObserveRecentQueriesUseCase @Inject constructor(
    private val recentQueryRepository: RecentQueryRepository,
) {
    operator fun invoke(limit: Int = 8): Flow<List<RecentQuery>> =
        recentQueryRepository.observeRecentQueries(limit)
}

class ClearRecentQueriesUseCase @Inject constructor(
    private val recentQueryRepository: RecentQueryRepository,
) {
    suspend operator fun invoke() {
        recentQueryRepository.clearRecentQueries()
    }
}
