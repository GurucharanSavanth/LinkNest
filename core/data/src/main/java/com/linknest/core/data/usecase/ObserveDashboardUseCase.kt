package com.linknest.core.data.usecase

import com.linknest.core.common.coroutine.DefaultDispatcher
import com.linknest.core.data.repository.CategoryRepository
import com.linknest.core.data.repository.UserPreferencesRepository
import com.linknest.core.model.DashboardModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn

class ObserveDashboardUseCase @Inject constructor(
    private val categoryRepository: CategoryRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) {
    operator fun invoke(): Flow<DashboardModel> = combine(
        categoryRepository.observeDashboardCategories(),
        userPreferencesRepository.observeUserPreferences(),
    ) { categories, preferences ->
        DashboardModel(
            categories = categories,
            pinned = categories
                .flatMap { it.websites }
                .filter { it.isPinned }
                .sortedByDescending { it.openCount },
            layoutMode = preferences.layoutMode,
            adaptiveGridMinSizeDp = preferences.adaptiveGridMinSizeDp,
        )
    }.flowOn(defaultDispatcher)
}
