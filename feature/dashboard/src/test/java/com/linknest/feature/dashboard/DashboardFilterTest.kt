package com.linknest.feature.dashboard

import com.linknest.core.model.DashboardCategory
import com.linknest.core.model.DashboardModel
import com.linknest.core.model.HealthStatus
import com.linknest.core.model.IconSource
import com.linknest.core.model.IconType
import com.linknest.core.model.WebsiteListItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardFilterTest {
    @Test fun searchOpensCollapsedCategoriesAndIgnoresDefaultLabels() {
        val work = category(1, "Work", link(10, "OneNote"), link(11, "GitHub", pinned = true))
        val library = DashboardModel(categories = listOf(work, category(2, "Later")), pinned = listOf(work.websites[1]))

        // Every link has the default priority "Normal" and follow-up "None"; "one" must not match those.
        val result = library.filteredBy("one")

        assertEquals(listOf(1L to listOf(10L)), result.categories.map { it.id to it.websites.map(WebsiteListItem::id) })
        assertFalse(result.categories.single().isCollapsed)
        assertTrue(result.pinned.isEmpty())
        assertTrue(library.filteredBy("nothing like this").categories.isEmpty())
    }

    private fun category(id: Long, name: String, vararg websites: WebsiteListItem) = DashboardCategory(
        id = id, name = name, colorHex = "#7C4DFF", iconType = IconType.AUTO, iconValue = null,
        isCollapsed = true, websites = websites.toList(),
    )

    private fun link(id: Long, title: String, pinned: Boolean = false) = WebsiteListItem(
        id = id, categoryId = 1, title = title, domain = "$id.example", normalizedUrl = "https://$id.example/",
        finalUrl = null, canonicalUrl = null, ogImageUrl = null, faviconUrl = null,
        chosenIconSource = IconSource.GENERATED, customIconUri = null, emojiIcon = null, tileSizeDp = null,
        cachedIconUri = null, isPinned = pinned, openCount = 0, lastOpenedAt = null, lastCheckedAt = null,
        healthStatus = HealthStatus.UNKNOWN, sortOrder = 0,
    )
}
