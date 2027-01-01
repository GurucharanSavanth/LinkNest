package com.linknest.app.testing

import com.linknest.core.data.repository.WebsiteRepository
import com.linknest.core.data.usecase.*
import com.linknest.core.database.dao.RecentQueryDao
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Debug-only constructor dependencies let selection tests isolate recent-query writes. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface SelectionTestDependencies {
    fun queries(): RecentQueryDao
    fun search(): SearchLibraryUseCase
    fun websites(): WebsiteRepository
    fun filters(): LoadSavedFiltersUseCase
    fun saveFilter(): SaveFilterUseCase
    fun deleteFilter(): DeleteSavedFilterUseCase
    fun selectableCategories(): ObserveSelectableCategoriesUseCase
    fun tags(): ObserveTagsUseCase
    fun exportData(): ExportDataUseCase
}
