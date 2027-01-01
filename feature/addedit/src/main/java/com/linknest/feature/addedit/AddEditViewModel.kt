package com.linknest.feature.addedit

import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import androidx.compose.runtime.Stable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.linknest.core.action.model.AddWebsitePipelineInput
import com.linknest.core.action.pipeline.AddWebsitePipeline
import com.linknest.core.data.usecase.CreateCategoryUseCase
import com.linknest.core.data.usecase.FetchMetadataPreviewUseCase
import com.linknest.core.data.usecase.GetWebsiteUseCase
import com.linknest.core.data.usecase.ObserveSelectableCategoriesUseCase
import com.linknest.core.data.usecase.ObserveTagsUseCase
import com.linknest.core.data.usecase.SuggestCategoryUseCase
import com.linknest.core.model.CategoryDraft
import com.linknest.core.model.CategorySuggestion
import com.linknest.core.model.DuplicateDecision
import com.linknest.core.model.DuplicateMatch
import com.linknest.core.model.FollowUpStatus
import com.linknest.core.model.MetadataPreview
import com.linknest.core.model.SelectableCategory
import com.linknest.core.model.TagModel
import com.linknest.core.model.WebsitePriority
import com.linknest.core.network.UrlNormalizer
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val DRAFT_KEY = "draft"
private const val URL_SETTLE_MILLIS = 1_000L
private const val MAX_OFFERED_TAGS = 12

// A started save must finish even when another share or a widget replaces the screen.
private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

@Stable
data class AddEditUiState(
    val existingWebsiteId: Long? = null,
    val rawUrl: String = "",
    /** The stored title or what the user typed. Null while the field simply follows the page title. */
    val title: String? = null,
    val categories: List<SelectableCategory> = emptyList(),
    val selectedCategoryId: Long? = null,
    val suggestedCategory: CategorySuggestion? = null,
    val metadataPreview: MetadataPreview? = null,
    /** The saved website a new link collides with, until the user decides how to continue. */
    val pendingDuplicate: DuplicateMatch? = null,
    val availableTags: List<TagModel> = emptyList(),
    val selectedTags: List<String> = emptyList(),
    val tagDraft: String = "",
    val note: String = "",
    val reasonSaved: String = "",
    val sourceLabel: String = "",
    val customLabel: String = "",
    val revisitAt: Long? = null,
    val priority: WebsitePriority = WebsitePriority.NORMAL,
    val followUpStatus: FollowUpStatus = FollowUpStatus.NONE,
    // Preserved from existing website — not editable in this screen, kept to prevent data loss on save
    val isPinned: Boolean = false,
    val emojiIcon: String? = null,
    val customIconUri: String? = null,
    val tileSizeDp: Int? = null,
    val isSubmitting: Boolean = false,
    val saveCompleted: Boolean = false,
    val userMessage: String? = null,
    val hasUnsavedChanges: Boolean = false,
) {
    val isEditMode: Boolean
        get() = existingWebsiteId != null

    /** A title equal to the domain only stands in for a page that could not be read. */
    val titleText: String
        get() = title ?: metadataPreview
            ?.takeUnless { it.title.equals(it.domain, ignoreCase = true) }
            ?.title.orEmpty()

    /** Existing tags that match the typed text, or the most used ones while nothing is typed. */
    val offeredTags: List<TagModel>
        get() = availableTags
            .filter { tag ->
                tag.name.contains(tagDraft.trim(), ignoreCase = true) &&
                    selectedTags.none { it.equals(tag.name, ignoreCase = true) }
            }
            .take(MAX_OFFERED_TAGS)

    val revisitDate: LocalDate?
        get() = revisitAt?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }

    /** True when any of the rarely used fields behind "More details" has a value. */
    val hasDetails: Boolean
        get() = reasonSaved.isNotBlank() ||
            sourceLabel.isNotBlank() ||
            customLabel.isNotBlank() ||
            priority != WebsitePriority.NORMAL ||
            followUpStatus != FollowUpStatus.NONE ||
            revisitAt != null
}

private data class AddEditFormSnapshot(
    val rawUrl: String,
    val title: String,
    val selectedCategoryId: Long?,
    val selectedTags: List<String>,
    val tagDraft: String,
    val note: String,
    val reasonSaved: String,
    val sourceLabel: String,
    val customLabel: String,
    val revisitAt: Long?,
    val priority: WebsitePriority,
    val followUpStatus: FollowUpStatus,
)

@HiltViewModel
class AddEditViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    observeSelectableCategoriesUseCase: ObserveSelectableCategoriesUseCase,
    observeTagsUseCase: ObserveTagsUseCase,
    private val getWebsiteUseCase: GetWebsiteUseCase,
    private val createCategoryUseCase: CreateCategoryUseCase,
    private val suggestCategoryUseCase: SuggestCategoryUseCase,
    private val fetchMetadataPreviewUseCase: FetchMetadataPreviewUseCase,
    private val urlNormalizer: UrlNormalizer,
    private val addWebsitePipeline: AddWebsitePipeline,
    @param:ApplicationContext private val context: Context,
) : ViewModel() {
    private val existingWebsiteId = savedStateHandle.get<Long>(ADD_EDIT_WEBSITE_ID_ARG)?.takeIf { it > 0L }
    private val _uiState = MutableStateFlow(
        AddEditUiState(
            existingWebsiteId = existingWebsiteId,
            rawUrl = savedStateHandle.get<String>(ADD_EDIT_URL_ARG).orEmpty(),
        ),
    )
    private var baselineSnapshot = _uiState.value.toFormSnapshot()
    private var categoryChosen = savedStateHandle.get<Bundle>(DRAFT_KEY)?.containsKey("category") == true
    private var urlJob: Job? = null
    private var saveJob: Job? = null
    val uiState: StateFlow<AddEditUiState> = _uiState.asStateFlow()

    init {
        if (existingWebsiteId == null) {
            _uiState.update(::restoreDraft)
            inspectUrl()
        } else {
            viewModelScope.launch { loadWebsite(existingWebsiteId) }
        }

        viewModelScope.launch {
            observeSelectableCategoriesUseCase().collect { categories ->
                _uiState.update { it.copy(categories = categories) }
                if (existingWebsiteId == null && uiState.value.selectedCategoryId == null) {
                    autoSelectCategory(categories.firstOrNull()?.id)
                }
            }
        }

        viewModelScope.launch {
            observeTagsUseCase().collect { tags ->
                _uiState.update { it.copy(availableTags = tags) }
            }
        }
    }

    fun onUrlChanged(rawUrl: String) {
        updateFormState {
            // While editing, undoing a typo must not lose the stored title. Saving ignores a preview of another URL.
            it.copy(rawUrl = rawUrl, metadataPreview = if (it.isEditMode) it.metadataPreview else null)
        }
        inspectUrl(settleMillis = URL_SETTLE_MILLIS)
    }

    /** Android tells the user about every clipboard read, so this happens only on request. */
    fun onPasteUrl() {
        val line = context.getSystemService(ClipboardManager::class.java).primaryClip
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.text?.firstTextLine()
        if (line == null) {
            _uiState.update { it.copy(userMessage = context.getString(R.string.addedit_paste_empty)) }
        } else {
            onUrlChanged(line)
            inspectUrl() // A pasted address is complete, so there is no typing pause to wait for.
        }
    }

    fun onTitleChanged(title: String) {
        updateFormState { it.copy(title = title) }
    }

    fun onCategorySelected(categoryId: Long) {
        categoryChosen = true
        updateFormState { it.copy(selectedCategoryId = categoryId) }
    }

    fun onCreateCategory(draft: CategoryDraft) {
        viewModelScope.launch {
            try {
                val created = createCategoryUseCase(draft)
                onCategorySelected(created.id)
                _uiState.update { it.copy(userMessage = context.getString(R.string.addedit_category_created, created.name)) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(userMessage = exception.message ?: context.getString(R.string.addedit_category_failed))
                }
            }
        }
    }

    fun onTagDraftChanged(tagDraft: String) {
        updateFormState { it.copy(tagDraft = tagDraft) }
    }

    fun onSelectTag(tagName: String) {
        val normalizedTag = tagName.trim()
        if (normalizedTag.isBlank()) return
        updateFormState { state ->
            state.copy(
                selectedTags = (state.selectedTags + normalizedTag).distinctBy(String::lowercase),
                tagDraft = "",
            )
        }
    }

    fun onRemoveTag(tagName: String) {
        updateFormState { state ->
            state.copy(
                selectedTags = state.selectedTags.filterNot { it.equals(tagName, ignoreCase = true) },
            )
        }
    }

    fun onNoteChanged(note: String) {
        updateFormState { it.copy(note = note) }
    }

    fun onReasonSavedChanged(reason: String) {
        updateFormState { it.copy(reasonSaved = reason) }
    }

    fun onSourceLabelChanged(sourceLabel: String) {
        updateFormState { it.copy(sourceLabel = sourceLabel) }
    }

    fun onCustomLabelChanged(customLabel: String) {
        updateFormState { it.copy(customLabel = customLabel) }
    }

    fun onPrioritySelected(priority: WebsitePriority) {
        updateFormState { it.copy(priority = priority) }
    }

    fun onFollowUpStatusSelected(status: FollowUpStatus) {
        updateFormState { it.copy(followUpStatus = status) }
    }

    fun onRevisitDateChanged(date: LocalDate?) {
        updateFormState {
            it.copy(revisitAt = date?.atStartOfDay(ZoneId.systemDefault())?.toInstant()?.toEpochMilli())
        }
    }

    fun onSubmit() {
        submitWithDecision(null)
    }

    fun onResolveDuplicate(decision: DuplicateDecision) {
        _uiState.update { it.copy(pendingDuplicate = null) }
        if (decision != DuplicateDecision.CANCEL_SAVE) submitWithDecision(decision)
    }

    fun onDiscard() {
        saveJob?.cancel()
    }

    fun onSaveCompletedConsumed() {
        _uiState.update { it.copy(saveCompleted = false) }
    }

    fun onMessageConsumed() {
        _uiState.update { it.copy(userMessage = null) }
    }

    private suspend fun loadWebsite(websiteId: Long) {
        val website = getWebsiteUseCase(websiteId)
        if (website == null) {
            // The edit target was deleted (e.g. stale deep link / widget). Don't silently
            // fall back to a blank Add form — tell the user and close the screen.
            _uiState.update {
                it.copy(userMessage = context.getString(R.string.addedit_missing_website), saveCompleted = true)
            }
            return
        }
        val loadedState = _uiState.value.copy(
            rawUrl = website.normalizedUrl,
            title = website.title.takeUnless { it.equals(website.domain, ignoreCase = true) },
            selectedCategoryId = website.categoryId,
            selectedTags = website.tagNames,
            note = website.note.orEmpty(),
            reasonSaved = website.reasonSaved.orEmpty(),
            sourceLabel = website.sourceLabel.orEmpty(),
            customLabel = website.customLabel.orEmpty(),
            revisitAt = website.revisitAt,
            priority = website.priority,
            followUpStatus = website.followUpStatus,
            isPinned = website.isPinned,
            emojiIcon = website.emojiIcon,
            customIconUri = website.customIconUri,
            tileSizeDp = website.tileSizeDp,
            metadataPreview = MetadataPreview(
                title = website.title,
                normalizedUrl = website.normalizedUrl,
                canonicalUrl = website.canonicalUrl,
                finalUrl = website.finalUrl,
                domain = website.domain,
                ogImageUrl = website.ogImageUrl,
                faviconUrl = website.faviconUrl,
                chosenIconSource = website.chosenIconSource,
            ),
            hasUnsavedChanges = false,
        )
        baselineSnapshot = loadedState.toFormSnapshot()
        _uiState.value = restoreDraft(loadedState)
        inspectUrl()
    }

    /** Suggests a category and, for a new link, reads the page title, so both are visible before the user taps Save. */
    private fun inspectUrl(settleMillis: Long = 0L) {
        urlJob?.cancel()
        urlJob = viewModelScope.launch {
            delay(settleMillis)
            val rawUrl = uiState.value.rawUrl
            val domain = urlNormalizer.normalize(rawUrl).getOrNull()?.domain
            updateSuggestion(domain)
            if (domain == null || existingWebsiteId != null) return@launch
            val preview = fetchMetadataPreviewUseCase(rawUrl).getOrNull() ?: return@launch
            _uiState.update { it.copy(metadataPreview = preview) }
            updateSuggestion(domain, pageTitle = preview.title)
        }
    }

    private suspend fun updateSuggestion(domain: String?, pageTitle: String? = null) {
        val suggestion = try {
            domain?.let { suggestCategoryUseCase(it, pageTitle) }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null // Only a hint: the form works without it.
        }
        _uiState.update { it.copy(suggestedCategory = suggestion) }
        if (existingWebsiteId == null && !categoryChosen) {
            autoSelectCategory(
                suggestion?.takeIf { it.fromHistory }?.categoryId ?: uiState.value.categories.firstOrNull()?.id,
            )
        }
    }

    /** An automatic choice is never a user change, so the baseline moves with it. */
    private fun autoSelectCategory(categoryId: Long?) {
        baselineSnapshot = baselineSnapshot.copy(selectedCategoryId = categoryId)
        _uiState.update { it.copy(selectedCategoryId = categoryId).withUnsavedChanges() }
    }

    private fun submitWithDecision(decision: DuplicateDecision?) {
        if (uiState.value.isSubmitting) return
        if (uiState.value.rawUrl.isBlank()) {
            _uiState.update { it.copy(userMessage = context.getString(R.string.addedit_url_required)) }
            return
        }

        _uiState.update { it.copy(isSubmitting = true, userMessage = null) }
        saveJob = saveScope.launch {
            try {
                // The page is already on its way, so wait for it instead of fetching it twice.
                urlJob?.join()
                val state = uiState.value
                val output = addWebsitePipeline(
                    AddWebsitePipelineInput(
                        existingWebsiteId = state.existingWebsiteId,
                        rawUrl = state.rawUrl,
                        title = state.title?.trim()?.takeIf(String::isNotEmpty),
                        selectedCategoryId = state.selectedCategoryId,
                        preview = state.metadataPreview,
                        tagNames = state.selectedTags + state.tagDraft,
                        note = state.note.takeIf(String::isNotBlank),
                        reasonSaved = state.reasonSaved.takeIf(String::isNotBlank),
                        priority = state.priority,
                        followUpStatus = state.followUpStatus,
                        revisitAt = state.revisitAt,
                        sourceLabel = state.sourceLabel.takeIf(String::isNotBlank),
                        customLabel = state.customLabel.takeIf(String::isNotBlank),
                        isPinned = state.isPinned,
                        emojiIcon = state.emojiIcon,
                        customIconUri = state.customIconUri,
                        tileSizeDp = state.tileSizeDp,
                        duplicateDecision = decision,
                    ),
                )
                if (output.requiresDuplicateDecision) {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            metadataPreview = output.metadataPreview,
                            pendingDuplicate = output.duplicateCheck?.primaryMatch,
                        )
                    }
                } else {
                    savedStateHandle.remove<Bundle>(DRAFT_KEY)
                    // A merge leaves the saved link in its own category.
                    val categoryName = if (decision == DuplicateDecision.MERGE_METADATA) {
                        output.duplicateCheck?.primaryMatch?.categoryName
                    } else {
                        state.categories.firstOrNull { it.id == state.selectedCategoryId }?.name
                    }
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            hasUnsavedChanges = false,
                            saveCompleted = true,
                            // In a long library the new link is rarely on screen afterwards.
                            userMessage = output.warnings.joinToString("\n")
                                .ifBlank { categoryName?.let { context.getString(R.string.addedit_saved, it) } },
                        )
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        userMessage = exception.message ?: context.getString(R.string.addedit_save_failed),
                    )
                }
            }
        }
    }

    private fun updateFormState(transform: (AddEditUiState) -> AddEditUiState) {
        // A running save no longer sees changes. And until the stored website is loaded, a change here
        // would become a draft that blanks its fields.
        if (uiState.value.isSubmitting || (uiState.value.isEditMode && uiState.value.metadataPreview == null)) return
        _uiState.update { current -> transform(current).withUnsavedChanges() }
        val state = _uiState.value
        savedStateHandle[DRAFT_KEY] = Bundle().apply {
            putString("url", state.rawUrl)
            state.title?.let { putString("title", it) }
            // An automatic category is worked out again after a restore.
            if (categoryChosen) state.selectedCategoryId?.let { putLong("category", it) }
            putStringArrayList("tags", ArrayList(state.selectedTags))
            putString("tagDraft", state.tagDraft)
            putString("note", state.note); putString("reason", state.reasonSaved)
            putString("source", state.sourceLabel); putString("label", state.customLabel)
            state.revisitAt?.let { putLong("revisitAt", it) }
            putString("priority", state.priority.name); putString("followUp", state.followUpStatus.name)
        }
    }

    private fun restoreDraft(state: AddEditUiState): AddEditUiState {
        val draft = savedStateHandle.get<Bundle>(DRAFT_KEY) ?: return state
        return state.copy(
            rawUrl = draft.getString("url", state.rawUrl),
            title = draft.getString("title"),
            selectedCategoryId = if (draft.containsKey("category")) draft.getLong("category") else state.selectedCategoryId,
            selectedTags = draft.getStringArrayList("tags") ?: state.selectedTags,
            tagDraft = draft.getString("tagDraft", state.tagDraft),
            note = draft.getString("note", state.note), reasonSaved = draft.getString("reason", state.reasonSaved),
            sourceLabel = draft.getString("source", state.sourceLabel), customLabel = draft.getString("label", state.customLabel),
            revisitAt = if (draft.containsKey("revisitAt")) draft.getLong("revisitAt") else null,
            priority = runCatching { WebsitePriority.valueOf(draft.getString("priority").orEmpty()) }.getOrDefault(state.priority),
            followUpStatus = runCatching { FollowUpStatus.valueOf(draft.getString("followUp").orEmpty()) }.getOrDefault(state.followUpStatus),
            hasUnsavedChanges = true,
        )
    }

    private fun AddEditUiState.withUnsavedChanges(): AddEditUiState =
        copy(hasUnsavedChanges = toFormSnapshot() != baselineSnapshot)
}

internal fun CharSequence.firstTextLine(): String? = lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }

private fun AddEditUiState.toFormSnapshot(): AddEditFormSnapshot = AddEditFormSnapshot(
    rawUrl = rawUrl.trim(),
    title = title.orEmpty().trim(),
    selectedCategoryId = selectedCategoryId,
    selectedTags = selectedTags.sortedBy(String::lowercase),
    tagDraft = tagDraft.trim(),
    note = note.trim(),
    reasonSaved = reasonSaved.trim(),
    sourceLabel = sourceLabel.trim(),
    customLabel = customLabel.trim(),
    revisitAt = revisitAt,
    priority = priority,
    followUpStatus = followUpStatus,
)
