package com.linknest.core.model

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable

@Immutable
data class UserPreferences(
    val layoutMode: LayoutMode = LayoutMode.LIST,
    val tileSizeDp: Int = DEFAULT_TILE_SIZE_DP,
    val tileDensityMode: TileDensityMode = TileDensityMode.ADAPTIVE,
    val backgroundHealthChecksEnabled: Boolean = true,
    val backupFolderUri: String? = null,
) {
    companion object {
        const val DEFAULT_TILE_SIZE_DP = 112
    }

    val adaptiveGridMinSizeDp: Int
        get() = when (tileDensityMode) {
            TileDensityMode.COMPACT -> 132
            TileDensityMode.COMFORTABLE -> 180
            TileDensityMode.ADAPTIVE -> 160
        }
}

@Immutable
data class SelectableCategory(
    val id: Long,
    val name: String,
    val colorHex: String,
    val iconType: IconType,
    val iconValue: String?,
)

data class CategorySuggestion(
    val categoryId: Long,
    val categoryName: String,
    /** True when earlier saves from this domain chose the category; false for a keyword guess. */
    val fromHistory: Boolean,
    val score: Int,
)

@Immutable
data class TagModel(
    val id: Long,
    val name: String,
    val usageCount: Int = 0,
)

@Immutable
data class WebsiteListItem(
    val id: Long,
    val categoryId: Long,
    val title: String,
    val domain: String,
    val normalizedUrl: String,
    val finalUrl: String?,
    val canonicalUrl: String?,
    val ogImageUrl: String?,
    val faviconUrl: String?,
    val chosenIconSource: IconSource,
    val customIconUri: String?,
    val emojiIcon: String?,
    val tileSizeDp: Int?,
    val cachedIconUri: String?,
    val isPinned: Boolean,
    val openCount: Int,
    val lastOpenedAt: Long?,
    val lastCheckedAt: Long?,
    val healthStatus: HealthStatus,
    val note: String? = null,
    val reasonSaved: String? = null,
    val priority: WebsitePriority = WebsitePriority.NORMAL,
    val followUpStatus: FollowUpStatus = FollowUpStatus.NONE,
    val revisitAt: Long? = null,
    val sourceLabel: String? = null,
    val customLabel: String? = null,
    val sortOrder: Int,
    val tagNames: List<String> = emptyList(),
) {
    val preferredIconUrl: String?
        get() = when (chosenIconSource) {
            IconSource.EMOJI -> null
            IconSource.CUSTOM -> customIconUri.localImageOrNull() ?: cachedIconUri.localImageOrNull()
            else -> cachedIconUri.localImageOrNull()
        }

    /** Saved without anything that helps to find it again: no tag, note, reason or pin. */
    val isUnsorted: Boolean
        get() = tagNames.isEmpty() && note.isNullOrBlank() && reasonSaved.isNullOrBlank() && !isPinned
}

@Immutable
data class DashboardCategory(
    val id: Long,
    val name: String,
    val colorHex: String,
    val iconType: IconType,
    val iconValue: String?,
    val isCollapsed: Boolean,
    val websites: List<WebsiteListItem>,
) {
    val websiteCount: Int
        get() = websites.size
}

@Stable
data class DashboardModel(
    val categories: List<DashboardCategory> = emptyList(),
    val pinned: List<WebsiteListItem> = emptyList(),
    val layoutMode: LayoutMode = LayoutMode.LIST,
    val adaptiveGridMinSizeDp: Int = 160,
)

@Immutable
data class MetadataPreview(
    val title: String,
    val normalizedUrl: String,
    val canonicalUrl: String?,
    val finalUrl: String? = null,
    val domain: String,
    val ogImageUrl: String?,
    val faviconUrl: String?,
    val chosenIconSource: IconSource,
)

data class RecentQuery(
    val id: Long,
    val query: String,
    val useCount: Int,
    val lastUsedAt: Long,
)

data class WidgetLink(
    val websiteId: Long,
    val title: String,
    val normalizedUrl: String,
)

data class CategoryWidgetSnapshot(
    val categoryId: Long?,
    val categoryName: String,
    val links: List<WidgetLink>,
)

data class CategoryDraft(
    val name: String,
    val colorHex: String,
    val iconType: IconType = IconType.EMOJI,
    val iconValue: String? = null,
)

data class DuplicateMatch(
    val websiteId: Long,
    val type: DuplicateMatchType,
    val title: String,
    val normalizedUrl: String,
    val categoryId: Long,
    val categoryName: String,
)

data class DuplicateCheckResult(
    val hasDuplicates: Boolean,
    val matches: List<DuplicateMatch>,
) {
    val primaryMatch: DuplicateMatch?
        get() = matches.minByOrNull { it.type }
}

data class SavedFilterSpec(
    val query: String = "",
    val categoryIds: List<Long> = emptyList(),
    val tagNames: List<String> = emptyList(),
    val healthStatuses: List<HealthStatus> = emptyList(),
    val pinnedOnly: Boolean = false,
    val recentOnly: Boolean = false,
    val followUpStatuses: List<FollowUpStatus> = emptyList(),
    val priorities: List<WebsitePriority> = emptyList(),
    val duplicatesOnly: Boolean = false,
    val includeNeedsAttention: Boolean = false,
    val unsortedOnly: Boolean = false,
)

data class SavedFilter(
    val id: Long,
    val name: String,
    val spec: SavedFilterSpec,
    val createdAt: Long,
    val updatedAt: Long,
)

@Immutable
data class LibraryHealth(
    val websiteCount: Int = 0,
    /** Links a health check can reach but has not checked yet; links to devices and other apps never count. */
    val uncheckedCount: Int = 0,
    val lastCheckedAt: Long? = null,
    val brokenCount: Int = 0,
    val needsAttentionCount: Int = 0,
    val duplicateCount: Int = 0,
    val unsortedCount: Int = 0,
    /** Broken links first, then other problems, then good ones, newest check first. */
    val checkedLinks: List<WebsiteListItem> = emptyList(),
    val databaseBytes: Long = 0L,
    val iconBytes: Long = 0L,
)

// Remote URLs never reach the image loader; imported file paths are discarded during restore.
private fun String?.localImageOrNull(): String? = this?.takeIf { it.startsWith("file:") || it.startsWith("content:") }
