package com.linknest.feature.dashboard

import android.content.res.Resources
import com.linknest.core.data.usecase.matchesAll
import com.linknest.core.data.usecase.queryTerms
import com.linknest.core.designsystem.labelResource
import com.linknest.core.model.DashboardModel
import com.linknest.core.model.FollowUpStatus
import com.linknest.core.model.WebsiteListItem
import com.linknest.core.model.WebsitePriority

internal fun WebsiteListItem.dashboardMetadataSummary(resources: Resources): String? {
    if (reasonSaved.isNullOrBlank() && note.isNullOrBlank() && sourceLabel.isNullOrBlank() &&
        customLabel.isNullOrBlank() && priority == WebsitePriority.NORMAL && followUpStatus == FollowUpStatus.NONE
    ) return null

    val segments = buildSet {
        reasonSaved?.trim()?.takeIf(String::isNotEmpty)?.let(::add)
        note?.trim()?.takeIf(String::isNotEmpty)?.let(::add)
        if (size < 2) sourceLabel?.trim()?.takeIf(String::isNotEmpty)?.let { add(resources.getString(R.string.dashboard_source, it)) }
        if (size < 2) customLabel?.trim()?.takeIf(String::isNotEmpty)?.let { add(resources.getString(R.string.dashboard_label, it)) }
        if (size < 2 && priority != WebsitePriority.NORMAL) {
            add(resources.getString(R.string.dashboard_priority, resources.getString(priority.labelResource)))
        }
        if (size < 2 && followUpStatus != FollowUpStatus.NONE) {
            add(resources.getString(followUpStatus.labelResource))
        }
    }.iterator()
    val first = segments.next()
    return if (segments.hasNext()) resources.getString(R.string.dashboard_metadata_pair, first, segments.next()) else first
}

/** Search results: only links that match, always expanded, and no Pinned row repeating them. */
internal fun DashboardModel.filteredBy(query: String): DashboardModel {
    val terms = queryTerms(query)
    return copy(
        categories = categories.mapNotNull { category ->
            val matches = category.websites.filter { it.matchesAll(terms, category.name) }
            if (matches.isEmpty()) null else category.copy(websites = matches, isCollapsed = false)
        },
        pinned = emptyList(),
    )
}
