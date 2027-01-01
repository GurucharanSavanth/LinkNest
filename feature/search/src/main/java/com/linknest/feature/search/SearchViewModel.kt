package com.linknest.feature.search

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Stable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.linknest.core.data.repository.WebsiteRepository
import com.linknest.core.data.repository.decodeSpec
import com.linknest.core.data.repository.encodeSpec
import com.linknest.core.data.usecase.ClearRecentQueriesUseCase
import com.linknest.core.data.usecase.DeleteSavedFilterUseCase
import com.linknest.core.data.usecase.LoadSavedFiltersUseCase
import com.linknest.core.data.usecase.ObserveRecentQueriesUseCase
import com.linknest.core.data.usecase.ObserveSelectableCategoriesUseCase
import com.linknest.core.data.usecase.ObserveTagsUseCase
import com.linknest.core.data.usecase.SaveFilterUseCase
import com.linknest.core.data.usecase.SaveRecentQueryUseCase
import com.linknest.core.data.usecase.SearchLibraryUseCase
import com.linknest.core.model.RecentQuery
import com.linknest.core.model.SavedFilter
import com.linknest.core.model.SavedFilterSpec
import com.linknest.core.model.SelectableCategory
import com.linknest.core.model.TagModel
import com.linknest.core.model.WebsiteListItem
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val SPEC_KEY = "searchSpec"
private const val ACTIVE_FILTER_KEY = "activeFilter"
private const val MAX_QUERY_LENGTH = 120

@Stable
data class SearchUiState(
    val spec: SavedFilterSpec = SavedFilterSpec(),
    /** Null while there are no criteria or the first result is still on its way. */
    val results: List<WebsiteListItem>? = null,
    val savedFilters: List<SavedFilter> = emptyList(),
    val recentQueries: List<RecentQuery> = emptyList(),
    val availableCategories: List<SelectableCategory> = emptyList(),
    val availableTags: List<TagModel> = emptyList(),
    val selectedFilterId: Long? = null,
    val userMessage: String? = null,
) {
    val hasActiveFilters: Boolean
        get() = spec.copy(query = "") != SavedFilterSpec()

    val hasCriteria: Boolean
        get() = spec.query.isNotBlank() || hasActiveFilters

    /** The saved search the user picked, for as long as it exists and its criteria are unchanged. */
    val activeSavedFilterId: Long?
        get() = savedFilters.firstOrNull { it.id == selectedFilterId && it.spec == spec }?.id
}

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    searchLibraryUseCase: SearchLibraryUseCase,
    private val websiteRepository: WebsiteRepository,
    loadSavedFiltersUseCase: LoadSavedFiltersUseCase,
    private val saveFilterUseCase: SaveFilterUseCase,
    private val deleteSavedFilterUseCase: DeleteSavedFilterUseCase,
    observeRecentQueriesUseCase: ObserveRecentQueriesUseCase,
    private val clearRecentQueriesUseCase: ClearRecentQueriesUseCase,
    private val saveRecentQueryUseCase: SaveRecentQueryUseCase,
    observeSelectableCategoriesUseCase: ObserveSelectableCategoriesUseCase,
    observeTagsUseCase: ObserveTagsUseCase,
    @param:ApplicationContext private val context: Context,
) : ViewModel() {
    private val restoredSpec = savedStateHandle.get<String>(SPEC_KEY)?.let(::decodeSpec)
    private var pendingFilterId = savedStateHandle
        .get<Long>(SEARCH_FILTER_ID_ARG)
        ?.takeIf { it > 0L && restoredSpec == null }

    private val _uiState = MutableStateFlow(
        SearchUiState(
            spec = restoredSpec
                ?: SearchSmartCollection.fromRouteValue(savedStateHandle.get<String>(SEARCH_COLLECTION_ARG))?.spec
                ?: SavedFilterSpec(query = savedStateHandle.get<String>(SEARCH_QUERY_ARG).orEmpty().take(MAX_QUERY_LENGTH)),
            selectedFilterId = savedStateHandle.get<Long>(ACTIVE_FILTER_KEY) ?: pendingFilterId,
        ),
    )
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    init {
        searchLibraryUseCase(_uiState.map { it.spec }.distinctUntilChanged())
            .collectSafely { results -> _uiState.update { it.copy(results = results) } }
        observeSelectableCategoriesUseCase()
            .collectSafely { categories -> _uiState.update { it.copy(availableCategories = categories) } }
        observeTagsUseCase()
            .collectSafely { tags -> _uiState.update { it.copy(availableTags = tags) } }
        observeRecentQueriesUseCase()
            .collectSafely { queries -> _uiState.update { it.copy(recentQueries = queries) } }
        loadSavedFiltersUseCase().collectSafely { filters ->
            _uiState.update { it.copy(savedFilters = filters) }
            pendingFilterId?.let { filterId ->
                pendingFilterId = null
                if (filters.any { it.id == filterId }) onSavedFilterSelected(filterId) else showMessage(R.string.search_missing_search)
            }
        }
    }

    fun updateSpec(change: (SavedFilterSpec) -> SavedFilterSpec) {
        val changed = change(uiState.value.spec)
        setSpec(changed.copy(query = changed.query.take(MAX_QUERY_LENGTH)), filterId = null)
    }

    fun onSavedFilterSelected(filterId: Long) {
        uiState.value.savedFilters.firstOrNull { it.id == filterId }?.let { setSpec(it.spec, it.id) }
    }

    fun onSaveCurrentFilter(name: String) {
        val spec = uiState.value.spec
        launchCatching(R.string.search_save_failed) {
            val filter = saveFilterUseCase(name = name.trim(), spec = spec)
            savedStateHandle[ACTIVE_FILTER_KEY] = filter.id
            _uiState.update { it.copy(selectedFilterId = filter.id) }
            showMessage(R.string.search_added)
        }
    }

    fun onDeleteSavedFilter(filterId: Long) {
        launchCatching(R.string.search_delete_failed) { deleteSavedFilterUseCase(filterId) }
    }

    fun onClearRecentQueries() {
        launchCatching(R.string.search_clear_queries_failed) { clearRecentQueriesUseCase() }
    }

    /** Recent queries hold only searches the user submitted or opened a result from. */
    fun onQuerySubmitted() {
        val query = uiState.value.spec.query
        launchCatching { saveRecentQueryUseCase(query) }
    }

    fun onWebsiteOpened(websiteId: Long) {
        launchCatching { websiteRepository.trackOpen(websiteId) }
        onQuerySubmitted()
    }

    fun onMessageConsumed() {
        _uiState.update { it.copy(userMessage = null) }
    }

    private fun setSpec(spec: SavedFilterSpec, filterId: Long?) {
        savedStateHandle[SPEC_KEY] = encodeSpec(spec)
        savedStateHandle[ACTIVE_FILTER_KEY] = filterId
        _uiState.update { it.copy(spec = spec, selectedFilterId = filterId) }
    }

    private fun showMessage(@StringRes message: Int) {
        _uiState.update { it.copy(userMessage = context.getString(message)) }
    }

    private fun <T> Flow<T>.collectSafely(onValue: (T) -> Unit) {
        onEach { onValue(it) }
            .catch { showMessage(R.string.search_load_failed) }
            .launchIn(viewModelScope)
    }

    /** Without a [failureMessage] the work is best effort: opening a link must not fail because its history did. */
    private fun launchCatching(@StringRes failureMessage: Int? = null, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                failureMessage?.let(::showMessage)
            }
        }
    }
}
