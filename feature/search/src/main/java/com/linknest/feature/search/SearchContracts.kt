package com.linknest.feature.search

import com.linknest.core.model.HealthStatus
import com.linknest.core.model.SavedFilterSpec

/** Values of the "collection" route argument used by shortcuts, widgets and the Library health screen. */
enum class SearchSmartCollection(
    val routeValue: String,
    val spec: SavedFilterSpec,
) {
    PINNED(routeValue = "pinned", spec = SavedFilterSpec(pinnedOnly = true)),
    RECENT(routeValue = "recent", spec = SavedFilterSpec(recentOnly = true)),
    DUPLICATES(routeValue = "duplicates", spec = SavedFilterSpec(duplicatesOnly = true)),
    NEEDS_ATTENTION(routeValue = "needs_attention", spec = SavedFilterSpec(includeNeedsAttention = true)),
    BROKEN(routeValue = "broken", spec = SavedFilterSpec(healthStatuses = HealthStatus.entries.filter { it.isBroken })),
    UNSORTED(routeValue = "unsorted", spec = SavedFilterSpec(unsortedOnly = true)), ;

    companion object {
        fun fromRouteValue(value: String?): SearchSmartCollection? =
            entries.firstOrNull { it.routeValue.equals(value, ignoreCase = true) }
    }
}
