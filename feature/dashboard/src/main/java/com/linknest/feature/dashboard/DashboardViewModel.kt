package com.linknest.feature.dashboard

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Stable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.linknest.core.data.model.CategoryUpsertRequest
import com.linknest.core.data.repository.CategoryRepository
import com.linknest.core.data.repository.WebsiteRepository
import com.linknest.core.data.usecase.ObserveDashboardUseCase
import com.linknest.core.data.usecase.SeedDefaultCategoryUseCase
import com.linknest.core.data.usecase.ToggleCategoryCollapsedUseCase
import com.linknest.core.data.usecase.UpdateLayoutModeUseCase
import com.linknest.core.model.DashboardCategory
import com.linknest.core.model.DashboardModel
import com.linknest.core.model.IconType
import com.linknest.core.model.LayoutMode
import com.linknest.core.model.WebsiteListItem
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Stable
data class DashboardUiState(
    val isLoading: Boolean = true,
    /** What the grid shows; only the matches while searching. */
    val dashboard: DashboardModel = DashboardModel(),
    /** The unfiltered library, for moving and reordering. */
    val allCategories: List<DashboardCategory> = emptyList(),
    val searchQuery: String = "",
    val focusedCategoryId: Long? = null,
    val userMessage: String? = null,
)

@OptIn(FlowPreview::class)
@HiltViewModel
class DashboardViewModel @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val savedStateHandle: SavedStateHandle,
    observeDashboardUseCase: ObserveDashboardUseCase,
    private val seedDefaultCategoryUseCase: SeedDefaultCategoryUseCase,
    private val toggleCategoryCollapsedUseCase: ToggleCategoryCollapsedUseCase,
    private val updateLayoutModeUseCase: UpdateLayoutModeUseCase,
    private val websiteRepository: WebsiteRepository,
    private val categoryRepository: CategoryRepository,
) : ViewModel() {
    private val queryFlow = MutableStateFlow(savedStateHandle.get<String>("dashboardQuery").orEmpty())

    private val _uiState = MutableStateFlow(
        DashboardUiState(
            searchQuery = queryFlow.value,
            focusedCategoryId = savedStateHandle.get<Long>(DASHBOARD_CATEGORY_ID_ARG)?.takeIf { it > 0L },
        ),
    )
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    init {
        launchReporting { seedDefaultCategoryUseCase() }
        combine(
            observeDashboardUseCase(),
            queryFlow.debounce { if (it.isBlank()) 0L else 180L }.map { it.trim() }.distinctUntilChanged(),
        ) { source, query ->
            source.categories to if (query.isEmpty()) source else source.filteredBy(query)
        }
            .flowOn(Dispatchers.Default)
            .onEach { (all, shown) ->
                _uiState.update { it.copy(isLoading = false, allCategories = all, dashboard = shown) }
            }
            .catch { showMessage(R.string.dashboard_load_failed) }
            .launchIn(viewModelScope)
    }

    fun onSearchQueryChanged(query: String) {
        savedStateHandle["dashboardQuery"] = query
        _uiState.update { it.copy(searchQuery = query) }
        queryFlow.value = query
    }

    fun onLayoutModeChanged(layoutMode: LayoutMode) = launchReporting { updateLayoutModeUseCase(layoutMode) }

    fun onToggleCategoryCollapsed(categoryId: Long) {
        // Search shows every category open, so a toggle would silently change the saved state.
        if (uiState.value.searchQuery.isNotBlank()) return
        launchReporting { toggleCategoryCollapsedUseCase(categoryId) }
    }

    /** The link a home widget asked to open. Consumed on first read so rotation or Back never reopens it. */
    fun takeDeepLinkedWebsite(): WebsiteListItem? {
        val id = savedStateHandle.get<Long>(DASHBOARD_WEBSITE_ID_ARG)?.takeIf { it > 0L } ?: return null
        savedStateHandle[DASHBOARD_WEBSITE_ID_ARG] = -1L
        val website = uiState.value.allCategories.firstNotNullOfOrNull { category ->
            category.websites.firstOrNull { it.id == id }
        }
        if (website == null) showMessage(R.string.dashboard_selection_unavailable)
        return website
    }

    fun onWebsiteOpened(websiteId: Long) = launchReporting { websiteRepository.trackOpen(websiteId) }

    fun onMoveCategoryToIndex(categoryId: Long, targetIndex: Int) {
        val orderedIds = uiState.value.allCategories.map { it.id }.moved(categoryId, targetIndex) ?: return
        launchReporting { categoryRepository.reorderCategories(orderedIds) }
    }

    fun onMoveWebsiteToIndex(categoryId: Long, websiteId: Long, targetIndex: Int) {
        val category = uiState.value.allCategories.firstOrNull { it.id == categoryId } ?: return
        val orderedIds = category.websites.map { it.id }.moved(websiteId, targetIndex) ?: return
        launchReporting { websiteRepository.reorderWebsites(categoryId, orderedIds) }
    }

    fun onMoveWebsiteToCategory(websiteId: Long, targetCategoryId: Long) =
        launchReporting { websiteRepository.moveWebsiteToCategory(websiteId, targetCategoryId) }

    fun onDeleteWebsite(websiteId: Long) = launchReporting { websiteRepository.deleteWebsite(websiteId) }

    fun onSetPinned(websiteId: Long, pinned: Boolean) =
        launchReporting { websiteRepository.setPinned(websiteId, pinned) }

    fun onUpdateCategory(categoryId: Long, name: String, colorHex: String, iconValue: String?) = launchReporting {
        categoryRepository.upsertCategory(
            CategoryUpsertRequest(
                categoryId = categoryId,
                name = name,
                colorHex = colorHex,
                iconType = if (iconValue == null) IconType.AUTO else IconType.EMOJI,
                iconValue = iconValue,
            ),
        )
    }

    fun onArchiveCategory(categoryId: Long) = launchReporting {
        categoryRepository.archiveCategory(categoryId, archived = true)
        showMessage(R.string.dashboard_category_archived)
    }

    fun onDeleteCategory(categoryId: Long) = launchReporting { categoryRepository.deleteCategory(categoryId) }

    fun onMessageConsumed() {
        _uiState.update { it.copy(userMessage = null) }
    }

    private fun showMessage(@StringRes message: Int) {
        _uiState.update { it.copy(userMessage = appContext.getString(message)) }
    }

    private fun launchReporting(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(userMessage = error.message ?: appContext.getString(R.string.dashboard_save_failed))
                }
            }
        }
    }
}

/** The same ids with [id] at [targetIndex], or null when nothing would change. */
private fun List<Long>.moved(id: Long, targetIndex: Int): List<Long>? {
    val from = indexOf(id)
    val to = targetIndex.coerceIn(0, lastIndex.coerceAtLeast(0))
    if (from == -1 || from == to) return null
    return toMutableList().apply { add(to, removeAt(from)) }
}
