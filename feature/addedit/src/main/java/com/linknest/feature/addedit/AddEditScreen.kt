package com.linknest.feature.addedit

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.getSelectedDate
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.linknest.core.designsystem.component.CategoryEditorSheet
import com.linknest.core.designsystem.component.GlassPanel
import com.linknest.core.designsystem.component.LinkNestGradientBackground
import com.linknest.core.designsystem.component.rememberFullyExpandedSheetState
import com.linknest.core.designsystem.labelResource
import com.linknest.core.model.CategoryDraft
import com.linknest.core.model.DuplicateDecision
import com.linknest.core.model.DuplicateMatch
import com.linknest.core.model.DuplicateMatchType
import com.linknest.core.model.FollowUpStatus
import com.linknest.core.model.SelectableCategory
import com.linknest.core.model.WebsitePriority
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun AddEditRoute(
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AddEditViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showDiscardChangesDialog by rememberSaveable { mutableStateOf(false) }

    // Discarding cancels a running save, so it needs the same confirmation as unsaved changes.
    val confirmLeave = uiState.hasUnsavedChanges || uiState.isSubmitting
    val requestBackNavigation = {
        if (confirmLeave) {
            showDiscardChangesDialog = true
        } else {
            onDone()
        }
    }

    LaunchedEffect(uiState.userMessage) {
        uiState.userMessage?.let { message ->
            // The screen closes after a save and takes its snackbar with it.
            if (uiState.saveCompleted) {
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            } else {
                snackbarHostState.showSnackbar(message)
            }
            viewModel.onMessageConsumed()
        }
    }

    LaunchedEffect(uiState.saveCompleted) {
        if (uiState.saveCompleted) {
            showDiscardChangesDialog = false
            viewModel.onSaveCompletedConsumed()
            onDone()
        }
    }

    BackHandler(enabled = confirmLeave) {
        showDiscardChangesDialog = true
    }

    AddEditScreen(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        modifier = modifier,
        onBack = requestBackNavigation,
        onUrlChanged = viewModel::onUrlChanged,
        onPasteUrl = viewModel::onPasteUrl,
        onTitleChanged = viewModel::onTitleChanged,
        onCategorySelected = viewModel::onCategorySelected,
        onCreateCategory = viewModel::onCreateCategory,
        onTagDraftChanged = viewModel::onTagDraftChanged,
        onSelectTag = viewModel::onSelectTag,
        onRemoveTag = viewModel::onRemoveTag,
        onNoteChanged = viewModel::onNoteChanged,
        onReasonSavedChanged = viewModel::onReasonSavedChanged,
        onSourceLabelChanged = viewModel::onSourceLabelChanged,
        onCustomLabelChanged = viewModel::onCustomLabelChanged,
        onPrioritySelected = viewModel::onPrioritySelected,
        onFollowUpStatusSelected = viewModel::onFollowUpStatusSelected,
        onRevisitDateChanged = viewModel::onRevisitDateChanged,
        onSubmit = viewModel::onSubmit,
        onResolveDuplicate = viewModel::onResolveDuplicate,
    )

    if (showDiscardChangesDialog) {
        DiscardChangesDialog(
            onDismiss = { showDiscardChangesDialog = false },
            onDiscardChanges = {
                showDiscardChangesDialog = false
                viewModel.onDiscard()
                onDone()
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddEditScreen(
    uiState: AddEditUiState,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
    onUrlChanged: (String) -> Unit,
    onPasteUrl: () -> Unit,
    onTitleChanged: (String) -> Unit,
    onCategorySelected: (Long) -> Unit,
    onCreateCategory: (CategoryDraft) -> Unit,
    onTagDraftChanged: (String) -> Unit,
    onSelectTag: (String) -> Unit,
    onRemoveTag: (String) -> Unit,
    onNoteChanged: (String) -> Unit,
    onReasonSavedChanged: (String) -> Unit,
    onSourceLabelChanged: (String) -> Unit,
    onCustomLabelChanged: (String) -> Unit,
    onPrioritySelected: (WebsitePriority) -> Unit,
    onFollowUpStatusSelected: (FollowUpStatus) -> Unit,
    onRevisitDateChanged: (LocalDate?) -> Unit,
    onSubmit: () -> Unit,
    onResolveDuplicate: (DuplicateDecision) -> Unit,
) {
    var categorySheetOpen by rememberSaveable { mutableStateOf(false) }
    var detailsOpen by rememberSaveable { mutableStateOf(false) }

    // Only ever opens the section, so clearing its last field does not fold it away while typing.
    LaunchedEffect(uiState.hasDetails) {
        if (uiState.hasDetails) detailsOpen = true
    }

    if (categorySheetOpen) {
        CategoryEditorSheet(
            takenNames = uiState.categories.mapTo(mutableSetOf()) { it.name },
            title = stringResource(R.string.addedit_create_category_title),
            submitLabel = stringResource(R.string.addedit_create_category),
            onDismiss = { categorySheetOpen = false },
            onSubmit = { name, colorHex, iconValue ->
                onCreateCategory(CategoryDraft(name = name, colorHex = colorHex, iconValue = iconValue))
                categorySheetOpen = false
            },
        )
    }

    uiState.pendingDuplicate?.let { match ->
        DuplicateReviewSheet(match = match, onResolveDuplicate = onResolveDuplicate)
    }

    LinkNestGradientBackground(modifier = modifier) {
        Scaffold(
            modifier = Modifier.imePadding(),
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = { Text(if (uiState.isEditMode) stringResource(R.string.addedit_edit_title) else stringResource(R.string.addedit_add_title)) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.addedit_back))
                        }
                    },
                )
            },
            bottomBar = {
                Button(
                    onClick = onSubmit,
                    enabled = !uiState.isSubmitting && uiState.rawUrl.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    if (uiState.isSubmitting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.size(8.dp))
                    }
                    Text(
                        text = stringResource(
                            when {
                                uiState.isSubmitting -> R.string.addedit_fetching
                                uiState.isEditMode -> R.string.addedit_save_changes
                                else -> R.string.addedit_save
                            },
                        ),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            },
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    GlassPanel {
                        OutlinedTextField(
                            value = uiState.rawUrl,
                            onValueChange = onUrlChanged,
                            label = { Text(stringResource(R.string.addedit_url)) },
                            leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                            trailingIcon = if (uiState.rawUrl.isEmpty()) {
                                {
                                    IconButton(onClick = onPasteUrl) {
                                        Icon(Icons.Rounded.ContentPaste, contentDescription = stringResource(R.string.addedit_paste))
                                    }
                                }
                            } else {
                                null
                            },
                            modifier = Modifier.fillMaxWidth(),
                            // A running save belongs to the address it was started with.
                            readOnly = uiState.isSubmitting,
                            keyboardOptions = KeyboardOptions(
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Go,
                            ),
                            keyboardActions = KeyboardActions(onGo = { onSubmit() }),
                            singleLine = true,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        // A changed address gets the title of its own page, not the stored one.
                        val fallbackTitle = uiState.metadataPreview
                            ?.takeIf { !uiState.isEditMode || it.normalizedUrl == uiState.rawUrl.trim() }
                            ?.title
                        OutlinedTextField(
                            value = uiState.titleText,
                            onValueChange = onTitleChanged,
                            label = { Text(stringResource(R.string.addedit_title)) },
                            placeholder = fallbackTitle?.let { { Text(it, maxLines = 1) } },
                            supportingText = {
                                if (fallbackTitle != null && uiState.titleText.isBlank()) {
                                    Text(stringResource(R.string.addedit_title_fallback, fallbackTitle))
                                } else if (!uiState.isEditMode) {
                                    Text(stringResource(R.string.addedit_title_help))
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                    }
                }

                item {
                    GlassPanel {
                        Text(stringResource(R.string.addedit_category), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Spacer(modifier = Modifier.height(12.dp))
                        CategoryPicker(
                            categories = uiState.categories,
                            selectedCategoryId = uiState.selectedCategoryId,
                            onCategorySelected = onCategorySelected,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            TextButton(onClick = { categorySheetOpen = true }) {
                                Icon(Icons.Rounded.Add, contentDescription = null)
                                Spacer(modifier = Modifier.size(8.dp))
                                Text(stringResource(R.string.addedit_create_category))
                            }
                            uiState.suggestedCategory?.takeIf { it.categoryId != uiState.selectedCategoryId }?.let { suggestion ->
                                AssistChip(
                                    onClick = { onCategorySelected(suggestion.categoryId) },
                                    label = { Text(stringResource(R.string.addedit_suggested, suggestion.categoryName)) },
                                )
                            }
                        }
                    }
                }

                item {
                    GlassPanel {
                        Text(stringResource(R.string.addedit_tags), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedTextField(
                            value = uiState.tagDraft,
                            onValueChange = onTagDraftChanged,
                            modifier = Modifier.fillMaxWidth(),
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            label = { Text(stringResource(R.string.addedit_search_tags)) },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    if (uiState.tagDraft.isBlank()) defaultKeyboardAction(ImeAction.Done) else onSelectTag(uiState.tagDraft)
                                },
                            ),
                            singleLine = true,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        if (uiState.selectedTags.isNotEmpty()) {
                            Text(stringResource(R.string.addedit_selected_tags), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(modifier = Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                uiState.selectedTags.forEach { tag ->
                                    val removeTagLabel = stringResource(R.string.addedit_remove_tag, tag)
                                    FilterChip(
                                        selected = true,
                                        onClick = { onRemoveTag(tag) },
                                        modifier = Modifier.semantics { onClick(label = removeTagLabel, action = null) },
                                        label = { Text(tag) },
                                        trailingIcon = {
                                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))
                                        },
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                        val typedTag = uiState.tagDraft.trim()
                        val offeredTags = uiState.offeredTags
                        if (offeredTags.isNotEmpty()) {
                            Text(
                                text = stringResource(if (typedTag.isEmpty()) R.string.addedit_existing_tags else R.string.addedit_matching_tags),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                offeredTags.forEach { tag ->
                                    AssistChip(
                                        onClick = { onSelectTag(tag.name) },
                                        label = { Text(tag.name) },
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                        if (typedTag.isNotEmpty() &&
                            uiState.selectedTags.none { it.equals(typedTag, ignoreCase = true) } &&
                            uiState.availableTags.none { it.name.equals(typedTag, ignoreCase = true) }
                        ) {
                            TextButton(onClick = { onSelectTag(typedTag) }) {
                                Icon(Icons.Rounded.Add, contentDescription = null)
                                Spacer(modifier = Modifier.size(8.dp))
                                Text(stringResource(R.string.addedit_create_tag, typedTag))
                            }
                        }
                    }
                }

                item {
                    NoteAndDetailsCard(
                        uiState = uiState,
                        detailsOpen = detailsOpen,
                        onToggleDetails = { detailsOpen = !detailsOpen },
                        onNoteChanged = onNoteChanged,
                        onReasonSavedChanged = onReasonSavedChanged,
                        onSourceLabelChanged = onSourceLabelChanged,
                        onCustomLabelChanged = onCustomLabelChanged,
                        onPrioritySelected = onPrioritySelected,
                        onFollowUpStatusSelected = onFollowUpStatusSelected,
                        onRevisitDateChanged = onRevisitDateChanged,
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscardChangesDialog(
    onDismiss: () -> Unit,
    onDiscardChanges: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.addedit_discard_title)) },
        text = {
            Text(
                stringResource(R.string.addedit_discard_body),
            )
        },
        confirmButton = {
            TextButton(onClick = onDiscardChanges) {
                Text(stringResource(R.string.addedit_discard))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.addedit_keep_editing))
            }
        },
    )
}

@Composable
private fun NoteAndDetailsCard(
    uiState: AddEditUiState,
    detailsOpen: Boolean,
    onToggleDetails: () -> Unit,
    onNoteChanged: (String) -> Unit,
    onReasonSavedChanged: (String) -> Unit,
    onSourceLabelChanged: (String) -> Unit,
    onCustomLabelChanged: (String) -> Unit,
    onPrioritySelected: (WebsitePriority) -> Unit,
    onFollowUpStatusSelected: (FollowUpStatus) -> Unit,
    onRevisitDateChanged: (LocalDate?) -> Unit,
) {
    GlassPanel {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = uiState.note,
                onValueChange = onNoteChanged,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.addedit_note)) },
                minLines = 3,
            )
            val detailsState = stringResource(if (detailsOpen) R.string.addedit_expanded else R.string.addedit_collapsed)
            TextButton(
                onClick = onToggleDetails,
                modifier = Modifier.semantics { stateDescription = detailsState },
            ) {
                Text(stringResource(R.string.addedit_more_details))
                Spacer(modifier = Modifier.size(8.dp))
                Icon(if (detailsOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
            }
            if (detailsOpen) {
                OutlinedTextField(
                    value = uiState.reasonSaved,
                    onValueChange = onReasonSavedChanged,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.addedit_why_saved)) },
                    minLines = 2,
                )
                OutlinedTextField(
                    value = uiState.sourceLabel,
                    onValueChange = onSourceLabelChanged,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.addedit_source_label)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = uiState.customLabel,
                    onValueChange = onCustomLabelChanged,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.addedit_custom_label)) },
                    singleLine = true,
                )
                Text(stringResource(R.string.addedit_priority), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WebsitePriority.entries.forEach { priority ->
                        FilterChip(
                            selected = uiState.priority == priority,
                            onClick = { onPrioritySelected(priority) },
                            label = { Text(stringResource(priority.labelResource)) },
                        )
                    }
                }
                Text(stringResource(R.string.addedit_follow_up), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FollowUpStatus.entries.forEach { status ->
                        FilterChip(
                            selected = uiState.followUpStatus == status,
                            onClick = { onFollowUpStatusSelected(status) },
                            label = { Text(stringResource(status.labelResource)) },
                        )
                    }
                }
                RevisitDateField(date = uiState.revisitDate, onDateChanged = onRevisitDateChanged)
            }
        }
    }
}

@Composable
private fun RevisitDateField(
    date: LocalDate?,
    onDateChanged: (LocalDate?) -> Unit,
) {
    var pickerOpen by rememberSaveable { mutableStateOf(false) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { pickerOpen = true }, modifier = Modifier.weight(1f, fill = false)) {
            Icon(Icons.Rounded.Event, contentDescription = null)
            Spacer(modifier = Modifier.size(8.dp))
            Text(
                if (date == null) {
                    stringResource(R.string.addedit_revisit_set)
                } else {
                    stringResource(R.string.addedit_revisit_on, DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(date))
                },
            )
        }
        if (date != null) {
            IconButton(onClick = { onDateChanged(null) }) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.addedit_revisit_clear))
            }
        }
    }

    if (pickerOpen) {
        val pickerState = rememberDatePickerState(initialSelectedDate = date)
        val pickedDate = pickerState.getSelectedDate()
        DatePickerDialog(
            onDismissRequest = { pickerOpen = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDateChanged(pickedDate)
                        pickerOpen = false
                    },
                    enabled = pickedDate != null,
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { pickerOpen = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        ) {
            // Scrolls so the whole month stays reachable on short screens.
            DatePicker(state = pickerState, modifier = Modifier.verticalScroll(rememberScrollState()))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DuplicateReviewSheet(
    match: DuplicateMatch,
    onResolveDuplicate: (DuplicateDecision) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = { onResolveDuplicate(DuplicateDecision.CANCEL_SAVE) },
        sheetState = rememberFullyExpandedSheetState(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.addedit_possible_duplicate), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                text = stringResource(R.string.addedit_duplicate_help),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(match.title, fontWeight = FontWeight.SemiBold)
                    Text(match.normalizedUrl, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.addedit_duplicate_description, match.categoryName, stringResource(match.type.labelResource)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DuplicateDecision.entries.forEach { decision ->
                    AssistChip(
                        onClick = { onResolveDuplicate(decision) },
                        label = { Text(stringResource(decision.labelResource)) },
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun CategoryPicker(
    categories: List<SelectableCategory>,
    selectedCategoryId: Long?,
    onCategorySelected: (Long) -> Unit,
) {
    if (categories.isEmpty()) {
        Text(
            text = stringResource(R.string.addedit_new_category_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        categories.forEach { category ->
            FilterChip(
                selected = category.id == selectedCategoryId,
                onClick = { onCategorySelected(category.id) },
                label = { Text(category.name) },
                leadingIcon = { Text(category.iconValue ?: category.name.take(1), modifier = Modifier.clearAndSetSemantics {}) },
            )
        }
    }
}

@get:StringRes
private val DuplicateDecision.labelResource: Int
    get() = when (this) {
        DuplicateDecision.KEEP_BOTH -> R.string.addedit_duplicate_keep_both
        DuplicateDecision.CANCEL_SAVE -> R.string.addedit_duplicate_cancel_save
        DuplicateDecision.REPLACE_EXISTING -> R.string.addedit_duplicate_replace_existing
        DuplicateDecision.MERGE_METADATA -> R.string.addedit_duplicate_merge_metadata
        DuplicateDecision.MOVE_EXISTING -> R.string.addedit_duplicate_move_existing
    }

@get:StringRes
private val DuplicateMatchType.labelResource: Int
    get() = when (this) {
        DuplicateMatchType.EXACT_URL -> R.string.addedit_duplicate_exact_url
        DuplicateMatchType.NORMALIZED_URL -> R.string.addedit_duplicate_normalized_url
        DuplicateMatchType.REDIRECTED_URL -> R.string.addedit_duplicate_redirected_url
        DuplicateMatchType.EFFECTIVE_DESTINATION -> R.string.addedit_duplicate_effective_destination
        DuplicateMatchType.TITLE_DOMAIN -> R.string.addedit_duplicate_title_domain
    }
