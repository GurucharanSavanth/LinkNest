package com.linknest.core.action.model

import com.linknest.core.model.DuplicateCheckResult
import com.linknest.core.model.DuplicateDecision
import com.linknest.core.model.FollowUpStatus
import com.linknest.core.model.MetadataPreview
import com.linknest.core.model.WebsiteListItem
import com.linknest.core.model.WebsitePriority

data class AddWebsitePipelineInput(
    val existingWebsiteId: Long? = null,
    val rawUrl: String,
    val title: String? = null,
    val selectedCategoryId: Long?,
    val customIconUri: String? = null,
    val emojiIcon: String? = null,
    val tileSizeDp: Int? = null,
    val isPinned: Boolean = false,
    val preview: MetadataPreview? = null,
    val tagNames: List<String> = emptyList(),
    val note: String? = null,
    val reasonSaved: String? = null,
    val priority: WebsitePriority = WebsitePriority.NORMAL,
    val followUpStatus: FollowUpStatus = FollowUpStatus.NONE,
    val revisitAt: Long? = null,
    val sourceLabel: String? = null,
    val customLabel: String? = null,
    val duplicateDecision: DuplicateDecision? = null,
)

data class AddWebsitePipelineOutput(
    val websiteId: Long?,
    val metadataPreview: MetadataPreview,
    val duplicateCheck: DuplicateCheckResult?,
    val requiresDuplicateDecision: Boolean,
    val warnings: List<String>,
)

data class HealthCheckPipelineOutput(
    val checkedCount: Int,
    val okCount: Int,
    val failedCount: Int,
) {
    val cautionCount: Int
        get() = checkedCount - okCount - failedCount
}

/** A new capture that replaces or merges into [saved] keeps its personal values wherever the form was left empty. */
internal fun AddWebsitePipelineInput.keepPersonalFieldsOf(saved: WebsiteListItem): AddWebsitePipelineInput = copy(
    customIconUri = customIconUri ?: saved.customIconUri,
    emojiIcon = emojiIcon ?: saved.emojiIcon,
    tileSizeDp = tileSizeDp ?: saved.tileSizeDp,
    isPinned = isPinned || saved.isPinned,
    tagNames = saved.tagNames + tagNames,
    note = note ?: saved.note,
    reasonSaved = reasonSaved ?: saved.reasonSaved,
    priority = priority.takeIf { it != WebsitePriority.NORMAL } ?: saved.priority,
    followUpStatus = followUpStatus.takeIf { it != FollowUpStatus.NONE } ?: saved.followUpStatus,
    revisitAt = revisitAt ?: saved.revisitAt,
    sourceLabel = sourceLabel ?: saved.sourceLabel,
    customLabel = customLabel ?: saved.customLabel,
)
