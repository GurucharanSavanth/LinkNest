package com.linknest.feature.dashboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.core.graphics.toColorInt
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.linknest.core.designsystem.component.CategoryEditorSheet
import com.linknest.core.designsystem.healthStatusColor
import com.linknest.core.designsystem.labelResource
import com.linknest.core.model.DashboardCategory
import com.linknest.core.model.LayoutMode
import com.linknest.core.model.WebsiteListItem
import kotlinx.coroutines.launch

/** For text a tile's description already contains; a screen reader would say it twice. */
private val spokenByTile = Modifier.semantics { hideFromAccessibility() }

/** The one sheet or dialog that can be open; its target id belongs to a link or to a category, never both. */
private enum class DashboardSheet(val forWebsite: Boolean) {
    WEBSITE_ACTIONS(true),
    WEBSITE_REORDER(true),
    WEBSITE_DELETE(true),
    CATEGORY_ACTIONS(false),
    CATEGORY_REORDER(false),
    CATEGORY_EDIT(false),
    CATEGORY_DELETE(false),
}

@Composable
fun DashboardRoute(
    onAddWebsite: () -> Unit,
    onEditWebsite: (Long) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHealthReport: () -> Unit,
    onOpenWebsite: (Long, String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val openWebsite = { website: WebsiteListItem ->
        viewModel.onWebsiteOpened(website.id)
        onOpenWebsite(website.id, website.normalizedUrl)
    }

    LaunchedEffect(uiState.userMessage) {
        uiState.userMessage?.let { message ->
            snackbarHostState.showSnackbar(message)
            viewModel.onMessageConsumed()
        }
    }
    LaunchedEffect(uiState.isLoading) {
        if (!uiState.isLoading) viewModel.takeDeepLinkedWebsite()?.let(openWebsite)
    }

    DashboardScreen(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        modifier = modifier,
        onAddWebsite = onAddWebsite,
        onEditWebsite = onEditWebsite,
        onOpenSearch = onOpenSearch,
        onOpenSettings = onOpenSettings,
        onOpenHealthReport = onOpenHealthReport,
        onSearchQueryChanged = viewModel::onSearchQueryChanged,
        onLayoutModeChanged = viewModel::onLayoutModeChanged,
        onToggleCategory = viewModel::onToggleCategoryCollapsed,
        onOpenWebsite = openWebsite,
        onMoveCategoryToIndex = viewModel::onMoveCategoryToIndex,
        onMoveWebsiteToIndex = viewModel::onMoveWebsiteToIndex,
        onMoveWebsiteToCategory = viewModel::onMoveWebsiteToCategory,
        onDeleteWebsite = viewModel::onDeleteWebsite,
        onSetPinned = viewModel::onSetPinned,
        onUpdateCategory = viewModel::onUpdateCategory,
        onArchiveCategory = viewModel::onArchiveCategory,
        onDeleteCategory = viewModel::onDeleteCategory,
    )
}

@Composable
private fun DashboardScreen(
    uiState: DashboardUiState,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    onAddWebsite: () -> Unit,
    onEditWebsite: (Long) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHealthReport: () -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onLayoutModeChanged: (LayoutMode) -> Unit,
    onToggleCategory: (Long) -> Unit,
    onOpenWebsite: (WebsiteListItem) -> Unit,
    onMoveCategoryToIndex: (Long, Int) -> Unit,
    onMoveWebsiteToIndex: (Long, Long, Int) -> Unit,
    onMoveWebsiteToCategory: (Long, Long) -> Unit,
    onDeleteWebsite: (Long) -> Unit,
    onSetPinned: (Long, Boolean) -> Unit,
    onUpdateCategory: (Long, String, String, String?) -> Unit,
    onArchiveCategory: (Long) -> Unit,
    onDeleteCategory: (Long) -> Unit,
) {
    val categories = uiState.dashboard.categories
    val grid = uiState.dashboard.layoutMode == LayoutMode.GRID
    val searching = uiState.searchQuery.isNotBlank()
    val queryFocusRequester = remember { FocusRequester() }
    val gridState = rememberLazyGridState()
    val onToggleLayout = { onLayoutModeChanged(if (grid) LayoutMode.LIST else LayoutMode.GRID) }
    val changeQuery = { query: String ->
        gridState.requestScrollToItem(0)
        onSearchQueryChanged(query)
    }
    BackHandler(enabled = searching) { changeQuery("") }

    var sheet by rememberSaveable { mutableStateOf<DashboardSheet?>(null) }
    var sheetTargetId by rememberSaveable { mutableLongStateOf(0L) }
    val openSheet = { kind: DashboardSheet, targetId: Long ->
        sheetTargetId = targetId
        sheet = kind
    }
    val closeSheet = { sheet = null }
    val sheetWebsite = if (sheet?.forWebsite == true) {
        categories.firstNotNullOfOrNull { category -> category.websites.firstOrNull { it.id == sheetTargetId } }
    } else {
        null
    }
    val sheetCategory = if (sheet?.forWebsite == false) categories.firstOrNull { it.id == sheetTargetId } else null

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    LaunchedEffect(uiState.isLoading, categories) {
        if (!uiState.isLoading && sheet != null && sheetWebsite == null && sheetCategory == null) {
            sheet = null
            snackbarHostState.showSnackbar(resources.getString(R.string.dashboard_selection_unavailable))
        }
    }

    // A deep-linked category is opened and scrolled to once.
    var focusHandled by rememberSaveable { mutableStateOf(false) }
    val focusTarget = if (focusHandled) null else categories.firstOrNull { it.id == uiState.focusedCategoryId }
    LaunchedEffect(focusTarget?.id, focusTarget?.isCollapsed) {
        when {
            focusTarget == null -> Unit
            focusTarget.isCollapsed -> onToggleCategory(focusTarget.id) // Runs again once it is expanded.
            else -> {
                val leadingItems = if (uiState.dashboard.pinned.isEmpty()) 1 else 2
                gridState.requestScrollToItem(
                    leadingItems + categories.takeWhile { it.id != focusTarget.id }
                        .sumOf { 1 + if (it.isCollapsed) 0 else it.websites.size },
                )
                focusHandled = true
            }
        }
    }

    sheetWebsite?.let { website ->
        when (sheet) {
            DashboardSheet.WEBSITE_REORDER -> uiState.allCategories.firstOrNull { it.id == website.categoryId }?.let { category ->
                ReorderSheet(
                    title = stringResource(R.string.dashboard_place_name, website.title),
                    subtitle = category.name,
                    entries = category.websites.map { it.id to it.title },
                    selectedId = website.id,
                    onDismiss = closeSheet,
                    onMoveToIndex = { index -> closeSheet(); onMoveWebsiteToIndex(category.id, website.id, index) },
                )
            }
            DashboardSheet.WEBSITE_DELETE -> ConfirmDeleteDialog(
                title = stringResource(R.string.dashboard_delete_website),
                message = stringResource(R.string.dashboard_confirm_delete_website, website.title),
                onDismiss = closeSheet,
                onConfirm = { closeSheet(); onDeleteWebsite(website.id) },
            )
            else -> WebsiteActionsSheet(
                website = website,
                categories = uiState.allCategories,
                onDismiss = closeSheet,
                onEdit = { closeSheet(); onEditWebsite(website.id) },
                onShare = { closeSheet(); context.shareLink(website) },
                onCopyLink = {
                    closeSheet()
                    context.copyLink(website)
                    // Newer versions of Android show their own confirmation.
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        scope.launch { snackbarHostState.showSnackbar(resources.getString(R.string.dashboard_link_copied)) }
                    }
                },
                onReorderInCategory = { sheet = DashboardSheet.WEBSITE_REORDER },
                onRelocate = { categoryId -> closeSheet(); onMoveWebsiteToCategory(website.id, categoryId) },
                onPinToggle = { closeSheet(); onSetPinned(website.id, !website.isPinned) },
                onDelete = { sheet = DashboardSheet.WEBSITE_DELETE },
            )
        }
    }
    sheetCategory?.let { category ->
        when (sheet) {
            DashboardSheet.CATEGORY_REORDER -> ReorderSheet(
                title = stringResource(R.string.dashboard_place_name, category.name),
                subtitle = null,
                entries = uiState.allCategories.map { it.id to it.name },
                selectedId = category.id,
                onDismiss = closeSheet,
                onMoveToIndex = { index -> closeSheet(); onMoveCategoryToIndex(category.id, index) },
            )
            DashboardSheet.CATEGORY_EDIT -> CategoryEditorSheet(
                title = stringResource(R.string.dashboard_edit_category),
                submitLabel = stringResource(R.string.dashboard_save_category),
                initialName = category.name,
                initialColorHex = category.colorHex,
                initialIcon = category.iconValue,
                takenNames = uiState.allCategories.filter { it.id != category.id }.mapTo(mutableSetOf()) { it.name },
                onDismiss = closeSheet,
                onSubmit = { name, colorHex, iconValue ->
                    closeSheet()
                    onUpdateCategory(category.id, name, colorHex, iconValue)
                },
            )
            DashboardSheet.CATEGORY_DELETE -> {
                // While searching, the shown category holds only the matches, but every link in it is deleted.
                val total = (uiState.allCategories.firstOrNull { it.id == category.id } ?: category).websiteCount
                ConfirmDeleteDialog(
                    title = stringResource(R.string.dashboard_delete_category),
                    message = stringResource(
                        R.string.dashboard_confirm_delete_category,
                        category.name,
                        pluralStringResource(R.plurals.dashboard_website_count, total, total),
                    ),
                    onDismiss = closeSheet,
                    onConfirm = { closeSheet(); onDeleteCategory(category.id) },
                )
            }
            else -> CategoryActionsSheet(
                category = category,
                onDismiss = closeSheet,
                onEdit = { sheet = DashboardSheet.CATEGORY_EDIT },
                onReorder = { sheet = DashboardSheet.CATEGORY_REORDER },
                onArchive = { closeSheet(); onArchiveCategory(category.id) },
                onDelete = { sheet = DashboardSheet.CATEGORY_DELETE },
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyUp) return@onPreviewKeyEvent false
                when {
                    event.isCtrlPressed && event.key == Key.K -> {
                        onOpenSearch()
                        true
                    }
                    event.isCtrlPressed && event.key == Key.L -> {
                        queryFocusRequester.requestFocus()
                        true
                    }
                    event.isCtrlPressed && event.key == Key.N -> {
                        onAddWebsite()
                        true
                    }
                    event.isCtrlPressed && event.key == Key.G -> {
                        onToggleLayout()
                        true
                    }
                    event.isCtrlPressed && event.key == Key.H -> {
                        onOpenHealthReport()
                        true
                    }
                    else -> false
                }
            },
    ) {
        Scaffold(
            modifier = Modifier.imePadding(),
            containerColor = Color.Transparent,
            topBar = {
                // The layout toggle needs the loaded preference.
                if (!uiState.isLoading) {
                    DashboardTopBar(
                        searchQuery = uiState.searchQuery,
                        grid = grid,
                        queryFocusRequester = queryFocusRequester,
                        onSearchQueryChanged = changeQuery,
                        onToggleLayout = onToggleLayout,
                        onOpenSearch = onOpenSearch,
                        onOpenSettings = onOpenSettings,
                    )
                }
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = {
                val addLabel = stringResource(R.string.dashboard_add_website)
                ExtendedFloatingActionButton(
                    text = { Text(addLabel) },
                    icon = { Icon(Icons.Rounded.Add, contentDescription = addLabel) },
                    onClick = onAddWebsite,
                    // Spelled out only while there is nothing saved yet.
                    expanded = !uiState.isLoading && uiState.allCategories.all { it.websites.isEmpty() },
                )
            },
        ) { innerPadding ->
            if (uiState.isLoading) {
                Box(modifier = Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                    val loadingLabel = stringResource(R.string.dashboard_loading)
                    CircularProgressIndicator(modifier = Modifier.semantics { contentDescription = loadingLabel })
                }
            } else {
                val fallbackAccent = MaterialTheme.colorScheme.primary
                val emptyText = when {
                    categories.isEmpty() && searching -> R.string.dashboard_no_matches to R.string.dashboard_no_matches_hint
                    categories.isEmpty() -> R.string.dashboard_no_categories to R.string.dashboard_no_categories_hint
                    categories.all { it.websites.isEmpty() } -> R.string.dashboard_empty to R.string.dashboard_empty_hint
                    else -> null
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(if (grid) uiState.dashboard.adaptiveGridMinSizeDp.dp else 360.dp),
                    modifier = Modifier.fillMaxSize(),
                    state = gridState,
                    // The bottom space lets the last link scroll clear of the add button.
                    contentPadding = remember(innerPadding) {
                        innerPadding + PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp)
                    },
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // A constant first item keeps a grid at the top there when items are added, moved or filtered.
                    item(key = "top", span = { GridItemSpan(maxLineSpan) }, contentType = "top") { Spacer(Modifier) }
                    if (uiState.dashboard.pinned.isNotEmpty()) {
                        item(key = "pinned", span = { GridItemSpan(maxLineSpan) }, contentType = "pinned") {
                            PinnedSection(uiState.dashboard.pinned, onOpenWebsite, Modifier.animateItem())
                        }
                    }
                    categories.forEach { category ->
                        val accentColor = category.colorHex.toColorOr(fallbackAccent)
                        item(key = "category-${category.id}", span = { GridItemSpan(maxLineSpan) }, contentType = "category") {
                            CategoryHeader(
                                category = category,
                                accentColor = accentColor,
                                isFocused = uiState.focusedCategoryId == category.id,
                                canCollapse = !searching,
                                onToggleCategory = { onToggleCategory(category.id) },
                                onShowActions = { openSheet(DashboardSheet.CATEGORY_ACTIONS, category.id) },
                                modifier = Modifier.animateItem(),
                            )
                        }
                        if (!category.isCollapsed) {
                            items(category.websites, key = { it.id }, contentType = { uiState.dashboard.layoutMode }) { website ->
                                WebsiteTile(
                                    website = website,
                                    accentColor = accentColor,
                                    grid = grid,
                                    onOpenWebsite = { onOpenWebsite(website) },
                                    onShowActions = { openSheet(DashboardSheet.WEBSITE_ACTIONS, website.id) },
                                    modifier = Modifier.animateItem(),
                                )
                            }
                        }
                    }
                    emptyText?.let { (title, hint) ->
                        item(key = "empty", span = { GridItemSpan(maxLineSpan) }, contentType = "empty") {
                            EmptyState(stringResource(title), stringResource(hint), Modifier.animateItem())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardTopBar(
    searchQuery: String,
    grid: Boolean,
    queryFocusRequester: FocusRequester,
    onSearchQueryChanged: (String) -> Unit,
    onToggleLayout: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    // Opaque, because the links scroll beneath it.
    Surface(color = MaterialTheme.colorScheme.background) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(start = 16.dp, top = 8.dp, end = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChanged,
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(queryFocusRequester),
                // Merged into the field, this is its spoken name once the placeholder is gone.
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.dashboard_search)) },
                trailingIcon = {
                    if (searchQuery.isEmpty()) {
                        IconButton(onClick = onOpenSearch) {
                            Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.dashboard_open_search))
                        }
                    } else {
                        IconButton(onClick = { onSearchQueryChanged("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.dashboard_clear_search))
                        }
                    }
                },
                placeholder = { Text(stringResource(R.string.dashboard_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                ),
            )
            IconButton(onClick = onToggleLayout) {
                Icon(
                    if (grid) Icons.Rounded.ViewAgenda else Icons.Rounded.GridView,
                    contentDescription = stringResource(if (grid) R.string.dashboard_list_mode else R.string.dashboard_grid_mode),
                )
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.dashboard_settings))
            }
        }
    }
}

@Composable
private fun EmptyState(title: String, hint: String, modifier: Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(
            hint,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun PinnedSection(websites: List<WebsiteListItem>, onOpenWebsite: (WebsiteListItem) -> Unit, modifier: Modifier) {
    Column(modifier = modifier) {
        Text(
            stringResource(R.string.dashboard_pinned),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Without keys the row stays at its start when another link becomes the most opened one.
            items(websites) { website ->
                AssistChip(
                    onClick = { onOpenWebsite(website) },
                    label = { Text(website.title, modifier = Modifier.widthIn(max = 200.dp), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
    }
}

@Composable
private fun CategoryHeader(
    category: DashboardCategory,
    accentColor: Color,
    isFocused: Boolean,
    canCollapse: Boolean,
    onToggleCategory: () -> Unit,
    onShowActions: () -> Unit,
    modifier: Modifier,
) {
    val expandedState = stringResource(if (category.isCollapsed) R.string.dashboard_collapsed else R.string.dashboard_expanded)
    val toggleLabel = stringResource(if (category.isCollapsed) R.string.dashboard_expand_category else R.string.dashboard_collapse_category)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (isFocused) accentColor.copy(alpha = 0.16f) else Color.Transparent)
            .semantics {
                heading() // Screen readers jump from category to category instead of through every link.
                stateDescription = expandedState
            }
            .combinedClickable(
                onClick = onToggleCategory,
                onClickLabel = toggleLabel.takeIf { canCollapse },
                onLongClick = onShowActions,
                onLongClickLabel = stringResource(R.string.dashboard_category_actions),
            )
            .padding(start = 14.dp, top = 4.dp, end = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(42.dp).background(accentColor.copy(alpha = 0.16f), CircleShape).clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            Text(category.iconValue ?: category.name.take(1))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(category.name, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            SecondaryText(pluralStringResource(R.plurals.dashboard_website_count, category.websiteCount, category.websiteCount))
        }
        if (canCollapse) {
            Icon(
                if (category.isCollapsed) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        MoreActionsButton(name = category.name, onClick = onShowActions)
    }
}

@Composable
private fun WebsiteTile(
    website: WebsiteListItem,
    accentColor: Color,
    grid: Boolean,
    onOpenWebsite: () -> Unit,
    onShowActions: () -> Unit,
    modifier: Modifier,
) {
    val resources = LocalResources.current
    val healthLabel = stringResource(website.healthStatus.labelResource)
    val tile = modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(18.dp))
        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.46f))
        .semantics {
            contentDescription = resources.getString(
                if (website.isPinned) R.string.dashboard_tile_description_pinned else R.string.dashboard_tile_description,
                website.title, website.domain, healthLabel,
            )
        }
        .combinedClickable(
            onClickLabel = stringResource(R.string.dashboard_open_website, website.title),
            onLongClickLabel = stringResource(R.string.dashboard_website_actions),
            role = Role.Button,
            onClick = onOpenWebsite,
            onLongClick = onShowActions,
        )
    if (grid) {
        Column(
            modifier = tile.padding(start = 14.dp, top = 8.dp, end = 4.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WebsiteIcon(website, accentColor)
                Spacer(modifier = Modifier.weight(1f))
                TileActions(website, accentColor, onShowActions)
            }
            WebsiteDetails(website, healthLabel, modifier = Modifier.padding(end = 10.dp))
        }
    } else {
        Row(
            modifier = tile.padding(start = 14.dp, top = 10.dp, end = 4.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WebsiteIcon(website, accentColor)
            WebsiteDetails(website, healthLabel, modifier = Modifier.weight(1f).padding(start = 12.dp))
            TileActions(website, accentColor, onShowActions)
        }
    }
}

@Composable
private fun WebsiteDetails(website: WebsiteListItem, healthLabel: String, modifier: Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            website.title,
            modifier = spokenByTile,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        SecondaryText(website.domain, modifier = spokenByTile)
        website.dashboardMetadataSummary(LocalResources.current)?.let { SecondaryText(it, maxLines = 2) }
        // A healthy or unchecked link needs no status line; the tile still announces it.
        if (website.healthStatus.needsAttention) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Spacer(modifier = Modifier.size(8.dp).background(healthStatusColor(website.healthStatus), CircleShape))
                Text(healthLabel, modifier = spokenByTile, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (website.tagNames.isNotEmpty()) SecondaryText(website.tagNames.joinToString(" \u00b7 "))
    }
}

@Composable
private fun TileActions(website: WebsiteListItem, accentColor: Color, onShowActions: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (website.isPinned) {
            Icon(Icons.Rounded.PushPin, contentDescription = null, modifier = Modifier.size(16.dp), tint = accentColor)
        }
        MoreActionsButton(name = website.title, onClick = onShowActions)
    }
}

@Composable
private fun MoreActionsButton(name: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            Icons.Rounded.MoreVert,
            contentDescription = stringResource(R.string.dashboard_more_actions, name),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SecondaryText(text: String, modifier: Modifier = Modifier, maxLines: Int = 1) {
    Text(
        text,
        modifier = modifier,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun WebsiteIcon(website: WebsiteListItem, accentColor: Color) {
    val iconUrl = website.preferredIconUrl
    val emoji = website.emojiIcon
    var failed by remember(iconUrl) { mutableStateOf(false) }
    if (!iconUrl.isNullOrBlank() && !failed) {
        AsyncImage(
            model = iconUrl,
            onError = { failed = true },
            contentDescription = null,
            modifier = Modifier.size(42.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface),
            contentScale = ContentScale.Crop,
        )
    } else {
        Box(
            modifier = Modifier.size(42.dp).background(accentColor.copy(alpha = 0.2f), CircleShape).clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            if (!emoji.isNullOrBlank()) {
                Text(emoji)
            } else {
                Text(website.title.take(1).uppercase(LocalResources.current.configuration.locales[0]), fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun Context.shareLink(website: WebsiteListItem) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, website.normalizedUrl)
        // Mail apps read the subject, the share sheet itself shows the title.
        .putExtra(Intent.EXTRA_SUBJECT, website.title)
        .putExtra(Intent.EXTRA_TITLE, website.title)
    startActivity(Intent.createChooser(send, null))
}

private fun Context.copyLink(website: WebsiteListItem) =
    getSystemService(ClipboardManager::class.java)
        .setPrimaryClip(ClipData.newPlainText(website.title, website.normalizedUrl))

private fun String.toColorOr(fallback: Color): Color = runCatching { Color(this.toColorInt()) }.getOrDefault(fallback)
