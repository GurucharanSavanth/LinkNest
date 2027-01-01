package com.linknest.core.data.usecase

import android.content.Context
import com.linknest.core.common.coroutine.IoDispatcher
import com.linknest.core.common.time.TimeProvider
import com.linknest.core.data.repository.CategoryRepository
import com.linknest.core.data.repository.SavedFilterRepository
import com.linknest.core.data.storage.LinkNestStorage
import com.linknest.core.model.HealthStatus
import com.linknest.core.model.LibraryHealth
import com.linknest.core.model.SavedFilter
import com.linknest.core.model.SavedFilterSpec
import com.linknest.core.model.WebsiteListItem
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

class SaveFilterUseCase @Inject constructor(
    private val savedFilterRepository: SavedFilterRepository,
) {
    suspend operator fun invoke(
        name: String,
        spec: SavedFilterSpec,
    ): SavedFilter = savedFilterRepository.saveFilter(name, spec)
}

class LoadSavedFiltersUseCase @Inject constructor(
    private val savedFilterRepository: SavedFilterRepository,
) {
    operator fun invoke(): Flow<List<SavedFilter>> = savedFilterRepository.observeSavedFilters()
}

class DeleteSavedFilterUseCase @Inject constructor(
    private val savedFilterRepository: SavedFilterRepository,
) {
    suspend operator fun invoke(filterId: Long) {
        savedFilterRepository.deleteSavedFilter(filterId)
    }
}

class ObserveLibraryHealthUseCase @Inject constructor(
    private val categoryRepository: CategoryRepository,
    private val timeProvider: TimeProvider,
    @param:ApplicationContext private val appContext: Context,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    /** Live, except for the two storage sizes: they are measured once, when collection starts. */
    operator fun invoke(): Flow<LibraryHealth> = flow {
        val databaseBytes = appContext.getDatabasePath("linknest.db").length()
        val iconBytes = LinkNestStorage.iconCacheDirectory(appContext).walkTopDown().filter(File::isFile).sumOf(File::length)
        emitAll(
            categoryRepository.observeDashboardCategories().map { categories ->
                libraryHealth(categories.flatMap { it.websites }, timeProvider.now())
                    .copy(databaseBytes = databaseBytes, iconBytes = iconBytes)
            },
        )
    }.flowOn(ioDispatcher)
}

/** Uses the links and the rules of [searchLibrary], so each count matches the search that lists its links. */
internal fun libraryHealth(websites: List<WebsiteListItem>, now: Long) = LibraryHealth(
    websiteCount = websites.size,
    uncheckedCount = websites.count { it.lastCheckedAt == null && it.normalizedUrl.startsWith("https://") },
    lastCheckedAt = websites.mapNotNull { it.lastCheckedAt }.maxOrNull(),
    brokenCount = websites.count { it.healthStatus.isBroken },
    needsAttentionCount = websites.count { it.needsAttention(now) },
    duplicateCount = duplicateIds(websites).size,
    unsortedCount = websites.count { it.isUnsorted },
    checkedLinks = websites
        .filter { it.lastCheckedAt != null || it.healthStatus != HealthStatus.UNKNOWN }
        .sortedWith(
            compareBy<WebsiteListItem>({ !it.healthStatus.isBroken }, { it.healthStatus == HealthStatus.OK })
                .thenByDescending { it.lastCheckedAt ?: 0L },
        ),
)
