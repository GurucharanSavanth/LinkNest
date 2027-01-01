package com.linknest.feature.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.linknest.core.data.usecase.queryTerms
import com.linknest.core.designsystem.component.GlassPanel
import com.linknest.core.designsystem.component.LinkNestGradientBackground
import com.linknest.core.designsystem.healthStatusColor
import com.linknest.core.designsystem.labelResource
import com.linknest.core.model.FollowUpStatus
import com.linknest.core.model.HealthStatus
import com.linknest.core.model.RecentQuery
import com.linknest.core.model.SavedFilter
import com.linknest.core.model.SavedFilterSpec
import com.linknest.core.model.WebsiteListItem
import com.linknest.core.model.WebsitePriority

@Composable
fun SearchRoute(
    onBack: () -> Unit,
    onOpenWebsite: (Long, String) -> Unit,
    onEditWebsite: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.userMessage) {
        uiState.userMessage?.let { message ->
            snackbarHostState.showSnackbar(message)
            viewModel.onMessageConsumed()
        }
    }

    SearchScreen(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        modifier = modifier,
        onBack = onBack,
        onSpec = viewModel::updateSpec,
        onQuerySubmitted = viewModel::onQuerySubmitted,
        onClearRecentQueries = viewModel::onClearRecentQueries,
        onSaveCurrentFilter = viewModel::onSaveCurrentFilter,
        onSelectSavedFilter = viewModel::onSavedFilterSelected,
        onDeleteSavedFilter = viewModel::onDeleteSavedFilter,
        onOpenWebsite = { website ->
            viewModel.onWebsiteOpened(website.id)
            onOpenWebsite(website.id, website.normalizedUrl)
        },
        onEditWebsite = onEditWebsite,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchScreen(
    uiState: SearchUiState,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
    onSpec: ((SavedFilterSpec) -> SavedFilterSpec) -> Unit,
    onQuerySubmitted: () -> Unit,
    onClearRecentQueries: () -> Unit,
    onSaveCurrentFilter: (String) -> Unit,
    onSelectSavedFilter: (Long) -> Unit,
    onDeleteSavedFilter: (Long) -> Unit,
    onOpenWebsite: (WebsiteListItem) -> Unit,
    onEditWebsite: (Long) -> Unit,
) {
    val spec = uiState.spec
    val queryFocusRequester = remember { FocusRequester() }
    var filtersExpanded by rememberSaveable { mutableStateOf(false) }
    var showSaveDialog by rememberSaveable { mutableStateOf(false) }
    // The keyboard opens once, and only for a blank search: never over shortcut results or after rotation.
    var autoFocus by rememberSaveable { mutableStateOf(!uiState.hasCriteria && uiState.selectedFilterId == null) }
    val categoryNames = remember(uiState.availableCategories) { uiState.availableCategories.associate { it.id to it.name } }
    val terms = remember(spec.query) { queryTerms(spec.query) }

    LaunchedEffect(Unit) {
        if (autoFocus) {
            queryFocusRequester.requestFocus()
            autoFocus = false
        }
    }

    if (showSaveDialog) {
        SaveFilterDialog(
            existingNames = uiState.savedFilters.mapTo(mutableSetOf()) { it.name },
            onDismiss = { showSaveDialog = false },
            onSave = { name ->
                onSaveCurrentFilter(name)
                showSaveDialog = false
            },
        )
    }

    LinkNestGradientBackground(
        modifier = modifier
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyUp) return@onPreviewKeyEvent false
                when {
                    event.isCtrlPressed && (event.key == Key.K || event.key == Key.L) -> {
                        queryFocusRequester.requestFocus()
                        true
                    }
                    event.isCtrlPressed && event.key == Key.S -> {
                        if (uiState.hasCriteria) showSaveDialog = true
                        true
                    }
                    event.key == Key.Escape -> {
                        onBack()
                        true
                    }
                    else -> false
                }
            },
    ) {
        BoxWithConstraints {
            val filtersAlwaysVisible = maxWidth >= 920.dp
            val filtersVisible = filtersExpanded || filtersAlwaysVisible
            Scaffold(
                modifier = Modifier.imePadding(),
                containerColor = Color.Transparent,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    TopAppBar(
                        title = { Text(stringResource(R.string.search_title)) },
                        navigationIcon = {
                            IconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.search_back))
                            }
                        },
                        actions = {
                            val filterState = stringResource(if (filtersVisible) R.string.search_expanded else R.string.search_collapsed)
                            IconButton(
                                enabled = !filtersAlwaysVisible,
                                modifier = Modifier.semantics {
                                    stateDescription = filterState
                                },
                                onClick = { filtersExpanded = !filtersExpanded },
                            ) {
                                Icon(
                                    Icons.Rounded.FilterAlt,
                                    contentDescription = stringResource(R.string.search_toggle_filters),
                                    tint = if (uiState.hasActiveFilters) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                                )
                            }
                        },
                    )
                },
            ) { innerPadding ->
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "search-criteria") {
                        Column {
                            QueryField(
                                query = spec.query,
                                onQueryChanged = { query -> onSpec { it.copy(query = query) } },
                                onQuerySubmitted = onQuerySubmitted,
                                modifier = Modifier.focusRequester(queryFocusRequester),
                            )
                            QuickFlagRow(spec = spec, onSpec = onSpec)
                            // A saved search without criteria still needs its delete action.
                            if (uiState.hasCriteria || uiState.activeSavedFilterId != null) {
                                CriteriaActions(
                                    activeSavedFilterId = uiState.activeSavedFilterId,
                                    onSave = { showSaveDialog = true },
                                    onDeleteSavedFilter = onDeleteSavedFilter,
                                    onClear = { onSpec { SavedFilterSpec() } },
                                )
                            }
                            AnimatedVisibility(visible = filtersVisible) {
                                SearchFilterPanel(uiState = uiState, onSpec = onSpec)
                            }
                        }
                    }

                    val results = uiState.results
                    if (!uiState.hasCriteria) {
                        if (uiState.savedFilters.isNotEmpty()) {
                            item(key = "search-saved") {
                                SavedFiltersPanel(
                                    savedFilters = uiState.savedFilters,
                                    activeSavedFilterId = uiState.activeSavedFilterId,
                                    onSelectSavedFilter = onSelectSavedFilter,
                                )
                            }
                        }
                        if (uiState.recentQueries.isNotEmpty()) {
                            item(key = "search-recent") {
                                RecentQueriesPanel(
                                    recentQueries = uiState.recentQueries,
                                    onRecentQuerySelected = { recent -> onSpec { it.copy(query = recent.query) } },
                                    onClearRecentQueries = onClearRecentQueries,
                                )
                            }
                        }
                        item(key = "search-intro") { MessagePanel(stringResource(R.string.search_empty_intro)) }
                    } else if (results != null && results.isEmpty()) {
                        item(key = "search-empty") { MessagePanel(stringResource(R.string.search_no_results)) }
                    } else if (results != null) {
                        items(results, key = { it.id }) { item ->
                            SearchResultRow(
                                item = item,
                                categoryName = categoryNames[item.categoryId],
                                terms = terms,
                                onOpen = { onOpenWebsite(item) },
                                onEdit = { onEditWebsite(item.id) },
                            )
                        }
                    } else {
                        item(key = "search-loading") {
                            val loadingLabel = stringResource(R.string.search_loading)
                            CircularProgressIndicator(Modifier.semantics { contentDescription = loadingLabel })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QueryField(
    query: String,
    onQueryChanged: (String) -> Unit,
    onQuerySubmitted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChanged,
        modifier = modifier.fillMaxWidth(),
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = if (query.isEmpty()) {
            null
        } else {
            {
                IconButton(onClick = { onQueryChanged("") }) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.search_clear_query))
                }
            }
        },
        label = { Text(stringResource(R.string.search_offline)) },
        placeholder = { Text(stringResource(R.string.search_hint)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(
            onSearch = {
                onQuerySubmitted()
                keyboardController?.hide()
            },
        ),
    )
}

/** Wraps instead of scrolling, so the filter that a shortcut or a Library health tile turned on is always in view. */
@Composable
private fun QuickFlagRow(
    spec: SavedFilterSpec,
    onSpec: ((SavedFilterSpec) -> SavedFilterSpec) -> Unit,
) {
    val brokenStatuses = SearchSmartCollection.BROKEN.spec.healthStatuses
    val brokenOnly = spec.healthStatuses.toSet() == brokenStatuses.toSet()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ToggleChip(stringResource(R.string.search_pinned), spec.pinnedOnly) { onSpec { it.copy(pinnedOnly = !it.pinnedOnly) } }
        ToggleChip(stringResource(R.string.search_recent), spec.recentOnly) { onSpec { it.copy(recentOnly = !it.recentOnly) } }
        ToggleChip(stringResource(R.string.search_duplicates), spec.duplicatesOnly) { onSpec { it.copy(duplicatesOnly = !it.duplicatesOnly) } }
        ToggleChip(stringResource(R.string.search_needs_attention), spec.includeNeedsAttention) {
            onSpec { it.copy(includeNeedsAttention = !it.includeNeedsAttention) }
        }
        ToggleChip(stringResource(R.string.search_broken), brokenOnly) {
            onSpec { it.copy(healthStatuses = if (brokenOnly) emptyList() else brokenStatuses) }
        }
        ToggleChip(stringResource(R.string.search_unsorted), spec.unsortedOnly) { onSpec { it.copy(unsortedOnly = !it.unsortedOnly) } }
    }
}

/** Shown while any criteria apply, so they are never hidden behind a collapsed filter panel. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CriteriaActions(
    activeSavedFilterId: Long?,
    onSave: () -> Unit,
    onDeleteSavedFilter: (Long) -> Unit,
    onClear: () -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        if (activeSavedFilterId == null) {
            TextButton(onClick = onSave) { Text(stringResource(R.string.search_save_search)) }
        } else {
            TextButton(onClick = { onDeleteSavedFilter(activeSavedFilterId) }) { Text(stringResource(R.string.search_delete_filter)) }
        }
        TextButton(onClick = onClear) { Text(stringResource(R.string.search_clear)) }
    }
}

@Composable
private fun MessagePanel(text: String) {
    GlassPanel {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SavedFiltersPanel(
    savedFilters: List<SavedFilter>,
    activeSavedFilterId: Long?,
    onSelectSavedFilter: (Long) -> Unit,
) {
    GlassPanel {
        Text(
            text = stringResource(R.string.search_saved_searches),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            savedFilters.forEach { filter ->
                ToggleChip(filter.name, activeSavedFilterId == filter.id) { onSelectSavedFilter(filter.id) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecentQueriesPanel(
    recentQueries: List<RecentQuery>,
    onRecentQuerySelected: (RecentQuery) -> Unit,
    onClearRecentQueries: () -> Unit,
) {
    GlassPanel {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.search_recent_queries),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            TextButton(onClick = onClearRecentQueries) {
                Text(stringResource(R.string.search_clear_history))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            recentQueries.forEach { recentQuery ->
                AssistChip(
                    onClick = { onRecentQuerySelected(recentQuery) },
                    label = { Text(recentQuery.query) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                )
            }
        }
    }
}

@Composable
private fun SearchFilterPanel(
    uiState: SearchUiState,
    onSpec: ((SavedFilterSpec) -> SavedFilterSpec) -> Unit,
) {
    val spec = uiState.spec
    GlassPanel {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.search_filter_builder),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            TextButton(onClick = { onSpec { SavedFilterSpec(query = it.query) } }, enabled = uiState.hasActiveFilters) {
                Text(stringResource(R.string.search_clear_filters))
            }
        }
        FilterSection(
            title = stringResource(R.string.search_categories),
            options = uiState.availableCategories,
            label = { it.name },
            isSelected = { it.id in spec.categoryIds },
            onToggle = { category -> onSpec { it.copy(categoryIds = it.categoryIds.toggle(category.id)) } },
        )
        FilterSection(
            title = stringResource(R.string.search_tags),
            options = uiState.availableTags,
            label = { it.name },
            isSelected = { it.name in spec.tagNames },
            onToggle = { tag -> onSpec { it.copy(tagNames = it.tagNames.toggle(tag.name)) } },
        )
        FilterSection(
            title = stringResource(R.string.search_health),
            options = HealthStatus.entries - HealthStatus.UNKNOWN,
            label = { stringResource(it.labelResource) },
            isSelected = { it in spec.healthStatuses },
            onToggle = { status -> onSpec { it.copy(healthStatuses = it.healthStatuses.toggle(status)) } },
        )
        FilterSection(
            title = stringResource(R.string.search_priority),
            options = WebsitePriority.entries,
            label = { stringResource(it.labelResource) },
            isSelected = { it in spec.priorities },
            onToggle = { priority -> onSpec { it.copy(priorities = it.priorities.toggle(priority)) } },
        )
        FilterSection(
            title = stringResource(R.string.search_follow_up),
            options = FollowUpStatus.entries - FollowUpStatus.NONE,
            label = { stringResource(it.labelResource) },
            isSelected = { it in spec.followUpStatuses },
            onToggle = { status -> onSpec { it.copy(followUpStatuses = it.followUpStatuses.toggle(status)) } },
        )
    }
}

@Composable
private fun <T> FilterSection(
    title: String,
    options: List<T>,
    label: @Composable (T) -> String,
    isSelected: (T) -> Boolean,
    onToggle: (T) -> Unit,
) {
    if (options.isEmpty()) return
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(options) { option ->
            ToggleChip(label(option), isSelected(option)) { onToggle(option) }
        }
    }
}

@Composable
private fun ToggleChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
    )
}

@Composable
private fun SearchResultRow(
    item: WebsiteListItem,
    categoryName: String?,
    terms: List<String>,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
) {
    GlassPanel(contentPadding = PaddingValues(0.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onOpen)
                    .padding(start = 16.dp, top = 12.dp, bottom = 12.dp),
            ) {
                Text(
                    text = item.title,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.normalizedUrl,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(item.healthStatus.labelResource),
                        style = MaterialTheme.typography.labelSmall,
                        color = healthStatusColor(item.healthStatus),
                    )
                    Text(
                        text = (listOfNotNull(categoryName) + item.tagNames).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                // ponytail: terms are accent folded, the note is not, so an accented note match still lists the link without this line.
                item.note?.takeIf { note -> terms.any { note.contains(it, ignoreCase = true) } }?.let { note ->
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onEdit) {
                Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.search_edit_website, item.title))
            }
        }
    }
}

@Composable
private fun SaveFilterDialog(
    existingNames: Set<String>,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    val taken = name.trim() in existingNames
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.search_save_filter_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.search_filter_name)) },
                isError = taken,
                supportingText = if (taken) {
                    { Text(stringResource(R.string.search_name_taken)) }
                } else {
                    null
                },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(name) }, enabled = name.isNotBlank() && !taken) {
                Text(stringResource(R.string.search_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.search_cancel))
            }
        },
    )
}

private fun <T> List<T>.toggle(value: T): List<T> =
    if (value in this) this - value else this + value
