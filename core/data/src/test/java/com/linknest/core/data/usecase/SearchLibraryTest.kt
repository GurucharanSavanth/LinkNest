package com.linknest.core.data.usecase

import com.linknest.core.data.repository.decodeSpec
import com.linknest.core.data.repository.encodeSpec
import com.linknest.core.model.DashboardCategory
import com.linknest.core.model.FollowUpStatus
import com.linknest.core.model.HealthStatus
import com.linknest.core.model.IconSource
import com.linknest.core.model.IconType
import com.linknest.core.model.SavedFilterSpec
import com.linknest.core.model.WebsiteListItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchLibraryTest {
    @Test fun noCriteria_isNotASearch() {
        assertNull(searchLibrary(listOf(category("Work", link(1))), SavedFilterSpec(query = "  "), NOW))
    }

    @Test fun everyTermMustMatch_inAnyFieldOrTheCategoryName() {
        val work = category("Work", link(1, title = "Compose guide", note = "for Android"), link(2, title = "Compose music"))
        assertEquals(listOf(1L), search("android  COMPOSE", work))
        assertEquals(listOf(1L, 2L), search("work compose", work))
        assertEquals(emptyList<Long>(), search("compose 100%", work))
    }

    @Test fun filterAndText_applyTogether() {
        val work = category("Work", link(1, title = "Compose", pinned = true), link(2, title = "Compose"))
        assertEquals(listOf(1L), ids(SavedFilterSpec(query = "work", pinnedOnly = true), work))
        assertEquals(emptyList<Long>(), ids(SavedFilterSpec(query = "music", pinnedOnly = true), work))
    }

    @Test fun accentsAreIgnored_onBothSides() {
        val places = category("Places", link(1, title = "Café Zürich"), link(2, title = "Cafe Paris"))
        assertEquals(listOf(1L), search("cafe zurich", places))
        assertEquals(listOf(1L, 2L), search("CAFÉ", places))
    }

    @Test fun order_isTitlePrefixThenPinnedThenMostOpened() {
        val work = category(
            "Work",
            link(1, title = "About kotlin", openCount = 9),
            link(2, title = "Kotlin docs", openCount = 1),
            link(3, title = "Kotlin forum", openCount = 5),
            link(4, title = "Using kotlin", pinned = true),
        )
        assertEquals(listOf(3L, 2L, 4L, 1L), search("kotlin", work))
    }

    @Test fun recent_listsTheLastOpenedFirstAcrossCategories() {
        val first = category("A", link(1, lastOpenedAt = 10), link(2))
        val second = category("B", link(3, lastOpenedAt = 30), link(4, lastOpenedAt = 20))
        assertEquals(listOf(3L, 4L, 1L), ids(SavedFilterSpec(recentOnly = true), first, second))
    }

    @Test fun needsAttention_includesProblemsOpenFollowUpsAndDueRevisits() {
        val work = category(
            "Work",
            link(1, revisitAt = NOW),
            link(2, revisitAt = NOW + 1),
            link(3, followUp = FollowUpStatus.REVIEW),
            link(4, followUp = FollowUpStatus.DONE),
            link(5, health = HealthStatus.BLOCKED),
            link(6, health = HealthStatus.OK),
        )
        assertEquals(listOf(1L, 3L, 5L), ids(SavedFilterSpec(includeNeedsAttention = true), work))
    }

    @Test fun duplicates_shareAnAddressOrATitleButNotAPlaceholder() {
        val items = listOf(
            link(1, url = "https://a.example/x"),
            link(2, url = "https://short.example/1", finalUrl = "https://a.example/x"),
            link(3, title = "Login", url = "https://site.example/1", domain = "site.example"),
            link(4, title = "login", url = "https://site.example/2", domain = "site.example"),
            link(5, title = "offline.example", url = "https://offline.example/1", domain = "offline.example"),
            link(6, title = "offline.example", url = "https://offline.example/2", domain = "offline.example"),
        )
        assertEquals(setOf(1L, 2L, 3L, 4L), duplicateIds(items))
        assertEquals(setOf(1L, 2L, 3L, 4L), ids(SavedFilterSpec(duplicatesOnly = true), category("A", *items.toTypedArray())).toSet())
    }

    @Test fun unsorted_hasNoTagNoteReasonOrPin() {
        val work = category(
            "Work",
            link(1),
            link(2).copy(tagNames = listOf("Docs")),
            link(3, note = "why"),
            link(4).copy(reasonSaved = "later"),
            link(5, pinned = true),
            link(6, note = " "),
        )
        assertEquals(listOf(1L, 6L), ids(SavedFilterSpec(unsortedOnly = true), work))
    }

    @Test fun libraryHealth_countsExactlyWhatTheMatchingSearchLists() {
        val work = category(
            "Work",
            link(1, health = HealthStatus.DEAD).copy(lastCheckedAt = 30),
            link(2, health = HealthStatus.OK, pinned = true).copy(lastCheckedAt = 50),
            link(3, health = HealthStatus.BLOCKED).copy(lastCheckedAt = 40),
            link(4, note = "due", revisitAt = NOW),
        )
        val play = category(
            "Play",
            link(5, url = "https://a.example/x", health = HealthStatus.TIMEOUT).copy(lastCheckedAt = 20),
            link(6, url = "https://short.example/1", finalUrl = "https://a.example/x"),
        )
        val health = libraryHealth(work.websites + play.websites, NOW)

        assertEquals(6, health.websiteCount)
        assertEquals(50L, health.lastCheckedAt)
        assertEquals(ids(SavedFilterSpec(healthStatuses = HealthStatus.entries.filter { it.isBroken }), work, play).size, health.brokenCount)
        assertEquals(ids(SavedFilterSpec(includeNeedsAttention = true), work, play).size, health.needsAttentionCount)
        assertEquals(ids(SavedFilterSpec(duplicatesOnly = true), work, play).size, health.duplicateCount)
        assertEquals(ids(SavedFilterSpec(unsortedOnly = true), work, play).size, health.unsortedCount)
        assertEquals(listOf(2, 4, 2, 4), listOf(health.brokenCount, health.needsAttentionCount, health.duplicateCount, health.unsortedCount))
        assertEquals(listOf(1L, 5L, 3L, 2L), health.checkedLinks.map { it.id })
    }

    @Test fun savedCriteria_surviveTheirStoredForm() {
        val spec = SavedFilterSpec(
            query = "kotlin", categoryIds = listOf(3), tagNames = listOf("Docs"), healthStatuses = listOf(HealthStatus.DEAD),
            pinnedOnly = true, followUpStatuses = listOf(FollowUpStatus.WAITING), includeNeedsAttention = true,
            unsortedOnly = true,
        )
        assertEquals(spec, decodeSpec(encodeSpec(spec)))
    }

    @Test fun criteriaSavedBeforeUnsortedExisted_stillLoad() {
        assertEquals(
            SavedFilterSpec(query = "kotlin", duplicatesOnly = true),
            decodeSpec("""{"query":"kotlin","pinnedOnly":false,"duplicatesOnly":true,"includeNeedsAttention":false}"""),
        )
    }

    private fun search(query: String, vararg categories: DashboardCategory) = ids(SavedFilterSpec(query = query), *categories)

    private fun ids(spec: SavedFilterSpec, vararg categories: DashboardCategory): List<Long> =
        searchLibrary(categories.toList(), spec, NOW).orEmpty().map { it.id }

    private fun category(name: String, vararg links: WebsiteListItem) = DashboardCategory(
        id = name.hashCode().toLong(), name = name, colorHex = "#112233", iconType = IconType.AUTO, iconValue = null,
        isCollapsed = false, websites = links.toList(),
    )

    private fun link(
        id: Long,
        title: String = "Link $id",
        domain: String = "example.com",
        url: String = "https://$domain/$id",
        finalUrl: String? = null,
        note: String? = null,
        pinned: Boolean = false,
        openCount: Int = 0,
        lastOpenedAt: Long? = null,
        health: HealthStatus = HealthStatus.UNKNOWN,
        followUp: FollowUpStatus = FollowUpStatus.NONE,
        revisitAt: Long? = null,
    ) = WebsiteListItem(
        id = id, categoryId = 1, title = title, domain = domain, normalizedUrl = url, finalUrl = finalUrl,
        canonicalUrl = null, ogImageUrl = null, faviconUrl = null, chosenIconSource = IconSource.GENERATED,
        customIconUri = null, emojiIcon = null, tileSizeDp = null, cachedIconUri = null, isPinned = pinned,
        openCount = openCount, lastOpenedAt = lastOpenedAt, lastCheckedAt = null, healthStatus = health, note = note,
        followUpStatus = followUp, revisitAt = revisitAt, sortOrder = 0,
    )

    private companion object {
        const val NOW = 1_000L
    }
}
